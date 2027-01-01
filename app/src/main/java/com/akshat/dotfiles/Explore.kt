package com.akshat.dotfiles

import android.os.StatFs
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
fun Capacity(open: () -> Unit, analyze: () -> Unit, revision: Int) {
    val context = LocalContext.current
    var space by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    LaunchedEffect(revision) {
        space = withContext(Dispatchers.IO) {
            runCatching {
                val stats = StatFs(context.filesDir.path)
                physicalCapacity(context, stats.totalBytes) to stats.availableBytes
            }.getOrNull()
        }
    }
    val (total, free) = space ?: return
    if (total <= 0) return
    Surface(shape = RoundedCornerShape(20.dp), color = Panel, border = BorderStroke(1.dp, Outline)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text("INTERNAL STORAGE", color = Muted, style = MaterialTheme.typography.bodySmall)
            val used = total - free
            val fraction = used.toFloat() / total
            Text("${Formatter.formatFileSize(context, used)} / ${Formatter.formatFileSize(context, total)}",
                style = MaterialTheme.typography.headlineMedium)
            val highlight = LocalHighlight.current
            val faint = Outline
            Canvas(Modifier.fillMaxWidth().height(30.dp)) {
                val cell = size.width / 24
                repeat(24) { index ->
                    val color = when {
                        index >= fraction * 24 -> faint
                        fraction > 0.85 && index >= 20 -> Accent
                        else -> highlight
                    }
                    drawCircle(color, cell * .31f, Offset((index + .5f) * cell, center.y))
                }
            }
            Text("${Formatter.formatFileSize(context, free)} available", color = Muted)
            Row {
                TextButton(onClick = open, modifier = Modifier.weight(1f)) { Text("Search all files") }
                TextButton(onClick = analyze, modifier = Modifier.weight(1f)) { Text("Analyze storage") }
            }
        }
    }
}

@Composable
fun Explore(model: BrowserModel, initial: Category, back: () -> Unit,
            open: (Place) -> Unit, send: (Place, Boolean) -> Unit, home: () -> Unit) {
    BackHandler(onBack = back)
    val lib by model.library.collectAsState()
    val scroll = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(initial) }
    var previousCategory by rememberSaveable { mutableStateOf(category) }
    var previousQuery by rememberSaveable { mutableStateOf(query) }
    LaunchedEffect(category, query) {
        if (previousCategory != category || previousQuery != query) {
            previousCategory = category
            previousQuery = query
            if (category != Category.APPS && category != Category.DUPLICATE) scroll.scrollToItem(0)
        }
    }
    val scan = model.scan.collectAsState().value
    val checked by model.scanCount.collectAsState()
    val storage = model.storage
    var done by remember { mutableIntStateOf(0) }
    val matches by model.duplicates.collectAsState()
    var results by remember { mutableStateOf<List<Choice>?>(null) }
    val busy = model.operations.progress.collectAsState().value != null
    LaunchedEffect(scan, category, busy, matches) {
        if (!busy && scan != null && category == Category.DUPLICATE && matches == null) {
            done = 0
            val report = withContext(Dispatchers.IO) {
                findDuplicates(scan.entries, { done = it }) { file ->
                    storage.resolver.openInputStream(file.item.uri)?.use { digestStream(it) }
                }
            }
            if (model.scan.value === scan) model.duplicates.value = report
        }
    }
    LaunchedEffect(scan, category, query, matches) {
        if (scan == null || category == Category.APPS || category == Category.DUPLICATE) return@LaunchedEffect
        val term = query.trim()
        val group = category
        results = withContext(Dispatchers.Default) {
            scan.entries.filter { entry ->
                entry.doc.name.contains(term, true) && when (group) {
                    Category.ALL -> true
                    Category.DOWNLOADS -> scan.isDownload(entry)
                    Category.EMPTY -> entry.doc.directory && entry.item in scan.empty
                    Category.LARGE -> (entry.doc.size ?: 0) > 100_000_000
                    else -> !entry.doc.directory && entry.bucket() == group
                }
            }.sortedByDescending { it.doc.size }
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
            SearchHeader(query, { query = it }, "Search all files") {
                IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                HomeButton(home)
                PulseDot()
                Spacer(Modifier.width(10.dp))
                Text("Explore", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (category != Category.APPS && category != Category.DUPLICATE) LayoutButton(lib, model)
                IconButton({
                    if (category == Category.DUPLICATE) model.duplicates.value = null
                    model.refresh()
                }) { Icon(Icons.Default.Refresh, "Rescan") }
            }
            val chips = rememberLazyListState(initialFirstVisibleItemIndex = initial.ordinal)
            LazyRow(state = chips, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(Category.entries) { group ->
                    FilterChip(category == group, { category = group }, label = { Text(group.title) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = LocalHighlight.current.copy(alpha = .22f),
                            selectedLabelColor = MaterialTheme.colorScheme.onBackground))
                }
            }
            if (category == Category.APPS) AppsList(model, query)
            else if (scan == null || category == Category.DUPLICATE && matches == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Checked ${if (scan == null) checked else done} items", color = Muted)
            } else if (category == Category.DUPLICATE) {
                matches?.let { DuplicateReview(model, it, query, open, send) }
            } else {
                val page = results ?: return@Column
                val missed = scan.missed
                Text("${page.size} results · $missed unavailable" + if (scan.truncated) " · Scan limit reached" else "",
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                FileCollection(page, lib, model, scroll, null, open = {
                    if (it.doc.directory) open(it.item) else send(it.item, false)
                }, folder = open)
            }
        }
    }
}
