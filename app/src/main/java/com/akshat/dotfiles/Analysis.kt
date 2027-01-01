package com.akshat.dotfiles

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
fun Page(key: Any, content: @Composable () -> Unit) {
    val motion = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { motion.animateTo(1f, tween(200)) }
    Column(Modifier.fillMaxSize().graphicsLayer {
        alpha = motion.value
        translationY = (1 - motion.value) * 14.dp.toPx()
    }) { content() }
}

fun Choice.bucket(): Category = if (personal()) doc.category().takeUnless { it == Category.ALL }
    ?: Category.OTHER else Category.OTHER

data class Usage(val count: Int = 0, val bytes: Long = 0, val unknown: Int = 0)

fun summarize(entries: List<Choice>) = entries.asSequence().filterNot { it.doc.directory }
    .groupingBy { it.bucket() }.fold(Usage()) { old, item ->
        Usage(old.count + 1, old.bytes + (item.doc.size ?: 0), old.unknown + if (item.doc.size == null) 1 else 0)
    }

@Composable
fun Analysis(model: BrowserModel, back: () -> Unit, open: (Category) -> Unit) {
    BackHandler(onBack = back)
    val scan by model.scan.collectAsState()
    val context = LocalContext.current
    var stats by remember { mutableStateOf<Map<Category, Usage>?>(null) }
    LaunchedEffect(scan) {
        val current = scan
        stats = current?.let { withContext(Dispatchers.Default) { summarize(it.entries) } }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                Text("Storage analysis", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                HomeButton(back)
            }
            DotDivider()
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val groups = stats
                if (groups == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else {
                    val total = groups.values.sumOf { it.bytes }
                    val unknown = groups.values.sumOf { it.unknown }
                    Text(Formatter.formatFileSize(context, total), Modifier.padding(top = 16.dp),
                        style = MaterialTheme.typography.displayLarge)
                    Text("${groups.values.sumOf { it.count }} indexed files across shared storage", color = Muted)
                    if (unknown > 0 || scan?.missed != 0)
                        Text("$unknown unknown sizes / ${scan?.missed} unavailable folders", color = Muted)
                    listOf(Category.IMAGE, Category.VIDEO, Category.AUDIO, Category.DOCUMENT, Category.OTHER)
                        .sortedByDescending { groups[it]?.bytes ?: 0 }.forEach { group ->
                        key(group) {
                            val usage = groups[group] ?: Usage()
                            val target = usage.bytes.toFloat() / total.coerceAtLeast(1)
                            val share by animateFloatAsState(target, label = "Storage share")
                            Surface(onClick = { open(group) }, color = Panel, shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.padding(16.dp)) {
                                    Row {
                                        Text("${group.title}  (${usage.count})", Modifier.weight(1f))
                                        Text(Formatter.formatFileSize(context, usage.bytes))
                                    }
                                    LinearProgressIndicator(progress = { share }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                                        color = LocalHighlight.current, trackColor = Outline)
                                }
                            }
                        }
                    }
                    Text("Other includes generated files and uncategorized formats. Android and private app storage are excluded.",
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                    Section("REVIEW FILES")
                    listOf(Category.LARGE, Category.DUPLICATE, Category.EMPTY).forEach { group ->
                        OutlinedButton({ open(group) }, Modifier.fillMaxWidth()) { Text(group.title) }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}
