package com.akshat.dotfiles

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun NameDialog(title: String, initial: String, close: () -> Unit, submit: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = close, title = { Text(title) },
        text = {
            OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") },
                isError = name.isNotEmpty() && !safeName(name))
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
        confirmButton = {
            Button({ close(); submit(name) }, enabled = safeName(name) && name != initial) { Text("Save") }
        })
}

@Composable
fun TransferUi(model: BrowserModel, folder: Place?, navigate: (List<Place>) -> Unit, add: () -> Unit, showPending: Boolean = true) {
    val ops = model.operations
    val moving by ops.moving.collectAsState()
    val restoring by ops.restoring.collectAsState()
    val verb = if (restoring != null) "Restore" else if (moving) "Move" else "Copy"
    val pending by ops.clipboard.collectAsState()
    val busy by ops.progress.collectAsState()
    val proposal by ops.proposal.collectAsState()
    val result by ops.outcome.collectAsState()
    val editable by model.editable.collectAsState()
    if (showPending && pending.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${pending.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton({ ops.select(emptyList()) }) { Text("Cancel") }
            if (folder != null && folder.tree in editable)
                Button({ ops.plan(folder) }) { Text("$verb here") }
            else if (folder != null) TextButton({ navigate(emptyList()) }) { Text("Locations") }
            else if (editable.isEmpty()) TextButton(add) { Text("Add editable folder") }
        }
        if (folder == null) Text("Choose a destination folder", color = Muted)
    }
    busy?.let { state ->
        var show by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(150)
            show = true
        }
        if (!show) return
        AlertDialog(onDismissRequest = {}, title = { Text(state.label, maxLines = 2) },
            text = {
                Column {
                    val total = state.total
                    if (total != null && total > 0) LinearProgressIndicator(
                        progress = { (state.bytes.toFloat() / total).coerceIn(0f, 1f) })
                    else LinearProgressIndicator()
                    if (state.bytes > 0) Text(android.text.format.Formatter.formatFileSize(androidx.compose.ui.platform.LocalContext.current, state.bytes), Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton(ops::cancel) { Text("Cancel") } })
        return
    }
    proposal?.let { plan ->
        AlertDialog(onDismissRequest = { ops.proposal.value = null },
            title = { Text("$verb to ${plan.folder.name}?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    plan.files.forEachIndexed { i, file ->
                        Text("${file.parent.name} / ${file.doc.name} → ${plan.names[i]}")
                    }
                    if (plan.files.any { it.doc.directory }) Text("Includes nested and hidden items. Interrupted copies can leave a partial destination.")
                    if (moving) Text("After verification the original is moved to Trash. Recovery copies take internal space and are lost on uninstall.")
                    if (plan.conflicts) Text("Existing files will stay unchanged.", color = Muted)
                    Text("Keep Dot Files open until verification finishes.", Modifier.padding(top = 12.dp))
                }
            },
            confirmButton = { Button({ ops.confirm(plan, false) }) { Text(if (plan.conflicts) "Keep both" else verb) } },
            dismissButton = {
                Row {
                    TextButton({ ops.proposal.value = null }) { Text("Cancel") }
                    if (plan.conflicts) TextButton({ ops.confirm(plan, true) }) { Text("Skip conflicts") }
                }
            })
    }
    result?.let { outcome ->
        AlertDialog(onDismissRequest = ops::acknowledge, text = { Text(outcome.message) },
            confirmButton = { TextButton(ops::acknowledge) { Text("Done") } },
            dismissButton = {
                outcome.destination?.let { dest ->
                    TextButton({ ops.acknowledge(); navigate(listOf(dest)) }) { Text("Show in folder") }
                }
            })
    }
}
