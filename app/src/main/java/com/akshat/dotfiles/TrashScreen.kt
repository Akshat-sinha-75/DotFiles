package com.akshat.dotfiles

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun Confirm(title: String, detail: String, action: String, close: () -> Unit, perform: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Text(detail) },
        dismissButton = { TextButton(close) { Text("Cancel") } },
        confirmButton = {
            Button({ close(); perform() }, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)) {
                Text(action)
            }
        })
}

@Composable
fun HomeButton(home: () -> Unit) {
    IconButton(home) { Icon(Icons.Default.Home, "Home", Modifier.size(20.dp), tint = LocalHighlight.current) }
}

@Composable
fun TrashIsland(ops: Operations, open: () -> Unit) {
    val entries by ops.vault.entries.collectAsState()
    val context = LocalContext.current
    Surface(onClick = open, modifier = Modifier.fillMaxWidth(), color = Panel, shape = CircleShape,
        border = BorderStroke(1.dp, Outline)) {
        Row(Modifier.padding(horizontal = 18.dp).heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.action_trash), null, tint = LocalHighlight.current)
            Text("Trash", Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleMedium)
            Text(if (entries.isEmpty()) "Empty" else "${entries.size}  /  ${Formatter.formatFileSize(context, entries.sumOf { it.digest.count })}",
                style = MaterialTheme.typography.bodySmall, color = Muted)
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
        }
    }
}

@Composable
private fun SavedThumbnail(saved: SavedFile, vault: Vault, large: Boolean) {
    val side = if (large) 80.dp else 46.dp
    if (saved.folder) {
        Box(Modifier.size(side).background(LocalHighlight.current.copy(alpha = .1f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_folder), null, Modifier.size(side * .6f), tint = LocalHighlight.current)
        }
    } else {
        val mime = android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(saved.name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
        DocumentThumbnail(Document(saved.key, saved.name, mime, saved.digest.count, saved.time),
            vault.previewUri(saved), Modifier.size(side))
    }
}

@Composable
internal fun EmptyTrashButton(entries: List<SavedFile>, empty: (List<SavedFile>) -> Unit) {
    if (entries.isEmpty()) return
    var pending by remember { mutableStateOf<List<SavedFile>?>(null) }
    val context = LocalContext.current
    val size = remember(entries, context) { Formatter.formatFileSize(context, entries.sumOf { it.digest.count }) }
    OutlinedButton({ pending = entries.toList() }, Modifier.fillMaxWidth(),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
        Icon(painterResource(R.drawable.action_trash), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Empty Trash")
        Spacer(Modifier.width(12.dp))
        Text(size, style = MaterialTheme.typography.bodySmall)
    }
    pending?.let { batch ->
        val count = if (batch.size == 1) "1 item" else "${batch.size} items"
        val total = Formatter.formatFileSize(context, batch.sumOf { it.digest.count })
        Confirm("Empty Trash?", "Permanently delete $count ($total), including all folder contents? This cannot be undone.",
            "Delete forever", { pending = null }) { empty(batch) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrashScreen(model: BrowserModel, home: () -> Unit, close: () -> Unit) {
    val ops = model.operations
    val expiry by ops.vault.expiry.collectAsState()
    var confirmExpiry by remember { mutableStateOf(false) }
    if (confirmExpiry) Confirm("Expire after 30 days?",
        "At startup, permanently delete recovery copies older than 30 days, including existing copies.",
        "Enable expiry", { confirmExpiry = false }) { ops.vault.setExpiry(true) }
    val entries by ops.vault.entries.collectAsState()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("trash_settings", 0) }
    var details by rememberSaveable { mutableStateOf(prefs.getBoolean("details", false)) }
    var purge by remember { mutableStateOf<SavedFile?>(null) }
    var selected by rememberSaveable { mutableStateOf(listOf<String>()) }
    val targets = remember(entries, selected) {
        val keys = selected.toSet()
        entries.filter { it.key in keys }
    }
    val active = targets.isNotEmpty()
    fun toggle(item: SavedFile) {
        selected = if (item.key in selected) selected - item.key else selected + item.key
    }
    BackHandler { if (active) selected = emptyList() else close() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(close) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                Text("Trash", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                HomeButton(home)
                var options by remember { mutableStateOf(false) }
                Box {
                    IconButton({ options = true }) { Icon(Icons.Default.MoreVert, "Trash settings") }
                    DropdownMenu(options, { options = false }) {
                        DropdownMenuItem(text = { Text(if (expiry) "Disable 30-day expiry" else "Set 30-day expiry") },
                            onClick = {
                                options = false
                                if (expiry) ops.vault.setExpiry(false) else confirmExpiry = true
                            })
                    }
                }
            }
            DotDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                listOf("List", "Detailed").forEachIndexed { index, name ->
                    FilterChip(selected = details == (index == 1), onClick = {
                        details = index == 1
                        prefs.edit().putBoolean("details", details).apply()
                    }, label = { Text(name) }, modifier = Modifier.padding(end = 8.dp))
                }
                Spacer(Modifier.weight(1f))
                if (entries.isNotEmpty()) TextButton({ selected = if (targets.size == entries.size)
                    emptyList() else entries.map { it.key } }) {
                    Text(if (targets.size == entries.size) "Deselect" else "Select all")
                }
            }
            if (!active) EmptyTrashButton(entries) {
                selected = emptyList()
                ops.emptyTrash(it)
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)) {
                item {
                    Text(if (expiry) "Recovery copies expire after 30 days." else "Kept until you delete them or clear app data.",
                        color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                if (entries.isEmpty()) item { Section("TRASH IS EMPTY") }
                items(entries, key = { it.key }) { saved ->
                    val checked = saved.key in selected
                    var menu by remember { mutableStateOf(false) }
                    Surface(shape = RoundedCornerShape(20.dp), color = if (checked) SelectionPanel else Panel,
                        border = BorderStroke(1.dp, if (checked) LocalHighlight.current else Outline)) {
                        Column(Modifier.fillMaxWidth().combinedClickable(onClick = { toggle(saved) },
                            onLongClick = { toggle(saved) }).padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SavedThumbnail(saved, ops.vault, details)
                                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                    Text(saved.name, maxLines = if (details) 4 else 2, overflow = TextOverflow.Ellipsis)
                                    Text(Formatter.formatFileSize(context, saved.digest.count),
                                        style = MaterialTheme.typography.bodySmall, color = Muted)
                                }
                                if (active) Checkbox(checked, { toggle(saved) })
                                else {
                                    IconButton({ ops.restoreOriginal(listOf(saved)) }) {
                                        Icon(Icons.Default.Refresh, "Restore ${saved.name}", tint = LocalHighlight.current)
                                    }
                                    Box {
                                        IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Options for ${saved.name}") }
                                        DropdownMenu(menu, { menu = false }) {
                                            DropdownMenuItem(text = { Text("Restore") }, onClick = {
                                                menu = false; ops.restoreOriginal(listOf(saved))
                                            })
                                            DropdownMenuItem(text = { Text("Restore elsewhere") },
                                                onClick = { menu = false; ops.restore(saved); close() })
                                            DropdownMenuItem(text = { Text("Delete forever") },
                                                onClick = { menu = false; purge = saved })
                                        }
                                    }
                                }
                            }
                            if (details) {
                                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Outline)
                                Text(if (saved.parent.local) saved.parent.id else saved.parent.name,
                                    style = MaterialTheme.typography.bodySmall)
                                Text("Deleted " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                    .format(Date(saved.time)), color = Muted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            if (active) TrashSelectionBar(targets,
                clear = { selected = emptyList() },
                restore = { ops.restoreOriginal(it); selected = emptyList() },
                delete = { ops.deleteSelected(it); selected = emptyList() })
        }
    }
    purge?.let { item ->
        Confirm("Delete forever?", "Permanently remove the recovery copy of ${item.name}?",
            "Delete forever", { purge = null }) { ops.purge(item) }
    }
}

@Composable
internal fun TrashSelectionBar(targets: List<SavedFile>, clear: () -> Unit,
                               restore: (List<SavedFile>) -> Unit, delete: (List<SavedFile>) -> Unit) {
    var pending by remember { mutableStateOf<List<SavedFile>?>(null) }
    Surface(shape = RoundedCornerShape(28.dp), color = Panel, border = BorderStroke(1.dp, Outline),
        modifier = Modifier.padding(bottom = 8.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(clear) { Icon(Icons.Default.Close, "Clear selection") }
                Text("${targets.size} selected", Modifier.weight(1f))
                Text(Formatter.formatFileSize(LocalContext.current, targets.sumOf { it.digest.count }),
                    Modifier.padding(end = 12.dp), color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider(color = Outline)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ restore(targets) }, Modifier.weight(1f)) { Text("Restore") }
                TextButton({ pending = targets.toList() }, Modifier.weight(1.35f),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(painterResource(R.drawable.action_trash), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete forever")
                }
            }
        }
    }
    pending?.let { batch ->
        val count = if (batch.size == 1) "1 selected item" else "${batch.size} selected items"
        val size = Formatter.formatFileSize(LocalContext.current, batch.sumOf { it.digest.count })
        Confirm("Delete $count?", "Permanently remove $count ($size) from Trash, including any folder contents? This cannot be undone.",
            "Delete", { pending = null }) { delete(batch) }
    }
}
