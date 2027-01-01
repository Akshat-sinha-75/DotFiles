package com.akshat.dotfiles

import android.text.format.Formatter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date

@Composable
fun PinButton(place: Place, lib: Library, model: BrowserModel) {
    val pinned = lib.pins.any { it.uri == place.uri }
    IconButton({ model.pin(place) }, Modifier.semantics { selected = pinned }) {
        Icon(Icons.Default.Star, if (pinned) "Unpin folder" else "Pin folder",
            tint = if (pinned) LocalHighlight.current else Color.Gray)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RealFolder(path: List<Place>, lib: Library, model: BrowserModel, revision: Int,
               navigate: (List<Place>) -> Unit, pick: () -> Unit, send: (Place, Boolean) -> Unit,
               read: suspend (Place) -> Contents = model::read,
               scroll: androidx.compose.foundation.lazy.grid.LazyGridState = rememberLazyGridState()) {
    val place = path.last()
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var preview by remember { mutableStateOf<Choice?>(null) }
    var info by remember { mutableStateOf<Document?>(null) }
    val ops = model.operations
    val editable by model.editable.collectAsState()
    preview?.let { file ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { preview = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            LocalViewer(file, ops, place.tree in editable) { preview = null }
        }
    }
    var loading by remember { mutableStateOf(true) }
    var contents by remember { mutableStateOf<Contents>(Contents.Loading) }
    LaunchedEffect(revision, lib.hidden, place) {
        loading = true
        contents = read(place)
        loading = false
    }
    val compact = LocalConfiguration.current.fontScale >= 1.8f || LocalConfiguration.current.screenHeightDp < 480
    val typing = compact && WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val crumbs = rememberScrollState()
    LaunchedEffect(crumbs.maxValue) { crumbs.scrollTo(crumbs.maxValue) }
    if (!compact && path.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(crumbs), verticalAlignment = Alignment.CenterVertically) {
        path.dropLast(1).forEachIndexed { index, parent ->
            if (index > 0) Text(" / ", color = Muted)
            TextButton({ navigate(path.take(index + 1)) }) { Text(parent.name) }
        }
    }
    val scope = rememberCoroutineScope()
    fun search(value: String) {
        query = value
        if (scroll.firstVisibleItemIndex > 0) scope.launch { scroll.scrollToItem(0) }
    }
    SearchHeader(query, ::search, "Find in this folder") {
        if (compact) Spacer(Modifier.weight(1f)) else {
            Text(place.name, Modifier.weight(1f).semantics { heading() },
                maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineMedium)
            if (!place.local || !place.root) PinButton(place, lib, model)
        }
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    when (val result = contents) {
        Contents.Loading -> Unit
        is Contents.Problem -> Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(result.message, color = Muted)
            Button(if (result.denied && place.local) ({ navigate(emptyList()) }) else if (result.denied) pick else model::refresh) { Text(if (result.denied && place.local) "Return home" else if (result.denied) "Reconnect" else "Retry") }
        }
        is Contents.Ready -> {
            // A keystroke only filters the already sorted snapshot.
            var sorted by remember { mutableStateOf<List<Document>?>(null) }
            LaunchedEffect(result, lib.hidden, lib.order, lib.descending) {
                sorted = withContext(Dispatchers.Default) {
                    sortedDocuments(result.rows, lib.hidden, lib.order, lib.descending)
                }
            }
            val rows = sorted ?: return
            var filtered by remember { mutableStateOf<List<Document>?>(null) }
            LaunchedEffect(rows, query) {
                val term = query
                filtered = if (term.isBlank()) rows else withContext(Dispatchers.Default) {
                    filterDocuments(rows, term)
                }
            }
            val visible = filtered ?: return
            if (!lib.hidden && remember(result) { result.rows.any { it.hidden } }) {
                TextButton({ model.update { it.copy(hidden = true) } }) { Text("Show hidden files") }
            }
            if (visible.isEmpty()) {
                Text(when {
                    result.rows.isEmpty() -> "This folder is empty"
                    query.isNotBlank() -> "No matches in this folder"
                    else -> "Only hidden files here. Show them in Options."
                }, color = Muted)
            } else {
                val direction = if (lib.descending) "\u2193" else "\u2191"
                val count = if (visible.size == 1) "1 item" else "${visible.size} items"
                val choices = remember(visible, place) { visible.map { Choice(place, it) } }
                FileCollection(choices, lib, model, scroll,
                    if (typing) null else "$count  /  ${lib.order.label} $direction",
                    open = { f ->
                        if (!f.doc.directory) send(f.item, false)
                        else if (path.none { it.id == f.doc.id }) navigate(path + f.item)
                    }, info = { info = it })
            }
        }
    }

    info?.let { doc ->
        val child = Place(place.tree, doc.id, doc.name)
        AlertDialog(onDismissRequest = { info = null }, title = { Text("Details") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(doc.name, style = MaterialTheme.typography.titleMedium)
                    Section("SIZE")
                    if (doc.directory) {
                        val usage = model.folderSizes.collectAsState().value[child]
                        Text(usage?.label(context) ?: if (model.scan.collectAsState().value == null) "Calculating..." else "Unavailable")
                        if (usage != null) Text("${usage.count} indexed files including subfolders" +
                            if (lib.hidden) "" else " (hidden items excluded)", style = MaterialTheme.typography.bodySmall, color = Muted)
                    } else {
                        Text(doc.size?.let { android.text.format.Formatter.formatFileSize(context, it) } ?: "Unknown")
                    }
                    if (!doc.directory && doc.viewer() != null) {
                        TextButton({ info = null; preview = Choice(place, doc) }) { Text("Preview") }
                    }
                    Section("LOCATION")
                    Text(path.joinToString(" / ") { it.name })
                    Section("TYPE")
                    Text(if (doc.directory) "Folder" else doc.type)
                    Section("MODIFIED")
                    Text(doc.modified?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: "Unknown")
                }
            },
            confirmButton = { TextButton({ info = null }) { Text("Done") } },
            dismissButton = {
                if (!doc.directory) TextButton({ info = null; send(child, true) }) { Text("Share") }
            })
    }
}
