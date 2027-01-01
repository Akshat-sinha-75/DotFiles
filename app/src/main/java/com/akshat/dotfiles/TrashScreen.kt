package com.akshat.dotfiles

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
fun TrashScreen(ops: Operations, close: () -> Unit) {
    val expiry by ops.vault.expiry.collectAsState()
    var confirmExpiry by remember { mutableStateOf(false) }
    if (confirmExpiry) Confirm("Expire after 30 days?",
        "When Dot Files starts, Trash copies older than 30 days will be permanently deleted. This includes existing copies.",
        "Enable expiry", { confirmExpiry = false }) { ops.vault.setExpiry(true) }
    val entries by ops.vault.entries.collectAsState()
    val context = LocalContext.current
    var selected by remember { mutableStateOf<SavedFile?>(null) }
    BackHandler(onBack = close)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(Modifier.safeDrawingPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                IconButton(close) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                Text("TRASH", style = MaterialTheme.typography.displayLarge)
                Text("Recovery copies use internal storage. Clearing app data or uninstalling Dot Files removes them permanently.",
                    color = Muted)
                TextButton({
                    if (expiry) ops.vault.setExpiry(false) else confirmExpiry = true
                }) { Text(if (expiry) "Disable 30-day expiry" else "Set 30-day expiry") }
                if (entries.isEmpty()) Section("TRASH IS EMPTY")
            }
            items(entries, key = { it.key }) { saved ->
                Surface(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(if (saved.folder) "Folder / ${saved.name}" else saved.name, style = MaterialTheme.typography.titleMedium)
                        Text(saved.parent.name + " · " + Formatter.formatFileSize(context, saved.digest.count),
                            style = MaterialTheme.typography.bodySmall)
                        Text(DateFormat.getDateTimeInstance().format(Date(saved.time)), color = Muted)
                        Row {
                            TextButton({ ops.restore(saved); close() }) { Text("Restore to…") }
                            TextButton({ selected = saved }) { Text("Delete forever") }
                        }
                    }
                }
            }
        }
    }
    selected?.let { saved ->
        Confirm("Delete forever?", "This permanently removes the Trash copy of ${saved.name}.",
            "Delete forever", { selected = null }) { ops.purge(saved) }
    }
}
