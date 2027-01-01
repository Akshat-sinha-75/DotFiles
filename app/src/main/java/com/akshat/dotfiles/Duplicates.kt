package com.akshat.dotfiles

import android.provider.DocumentsContract.Document.FLAG_SUPPORTS_DELETE
import android.text.format.Formatter
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

data class DuplicateGroup(val digest: Fingerprint, val files: List<Choice>)
data class DuplicatePlan(val digest: Fingerprint, val keep: Choice, val extras: List<Choice>)
data class DuplicateReport(val groups: List<DuplicateGroup>, val missed: Int) {
    val bytes = groups.sumOf { it.digest.count * (it.files.size - 1) }
    val extras = groups.sumOf { it.files.size - 1 }
}

suspend fun findDuplicates(entries: List<Choice>, tick: (Int) -> Unit,
                           hash: suspend (Choice) -> Fingerprint?): DuplicateReport {
    val candidates = entries.filter { !it.doc.directory && (it.doc.size ?: 0L) > 0L }
        .distinctBy { it.parent.tree.substringBefore("/tree/") to it.doc.id }.groupBy { it.doc.size }
    val groups = mutableListOf<DuplicateGroup>()
    var done = 0
    var missed = 0
    for (batch in candidates.values) {
        if (batch.size < 2) continue
        val same = mutableMapOf<Fingerprint, MutableList<Choice>>()
        for (file in batch) {
            currentCoroutineContext().ensureActive()
            try {
                val digest = hash(file)
                if (digest == null || digest.count != file.doc.size) missed++
                else same.getOrPut(digest) { mutableListOf() }.add(file)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { missed++ }
            tick(++done)
        }
        same.forEach { (digest, files) ->
            if (files.size > 1) groups.add(DuplicateGroup(digest, files.sortedWith(
                compareBy<Choice> { it.doc.modified?.takeIf { t -> t > 0 } ?: Long.MAX_VALUE }
                    .thenBy { it.doc.id })))
        }
    }
    return DuplicateReport(groups.sortedByDescending { it.digest.count * (it.files.size - 1) }, missed)
}

fun DuplicateGroup.plan(keeper: Choice?, editable: Set<String>): DuplicatePlan {
    val keep = keeper?.takeIf { it in files } ?: files.first()
    return DuplicatePlan(digest, keep, files.filter {
        it != keep && it.parent.tree in editable && it.doc.supports(FLAG_SUPPORTS_DELETE)
    })
}

@Composable
fun DuplicateReview(model: BrowserModel, report: DuplicateReport, query: String, open: (Place) -> Unit,
                    send: (Place, Boolean) -> Unit) {
    val context = LocalContext.current
    val editable by model.editable.collectAsState()
    val keepers = remember(report) { mutableStateMapOf<Fingerprint, Choice>() }
    val skipped = remember(report) { mutableStateMapOf<Fingerprint, Boolean>() }
    val groups = remember(report, query) { report.groups.filter { group ->
        group.files.any { it.doc.name.contains(query.trim(), true) }
    } }
    val plans = remember(groups, editable, keepers.toMap(), skipped.toMap()) {
        groups.filter { skipped[it.digest] != true }.map { it.plan(keepers[it.digest], editable) }
    }
    val count = plans.sumOf { it.extras.size }
    val bytes = plans.sumOf { it.extras.size * it.digest.count }
    var pending by remember(report, query) { mutableStateOf<List<DuplicatePlan>?>(null) }
    Column(Modifier.fillMaxSize()) {
        Text("Groups: ${groups.size}  /  Unreadable: ${report.missed}", style = MaterialTheme.typography.bodySmall, color = Muted)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(if (groups.isEmpty()) "No matching duplicate files." else
                    "Choose one copy to keep in each group. The oldest dated copy is selected by default. Uncheck a group to skip it.",
                    Modifier.padding(vertical = 10.dp))
            }
            groups.forEach { group ->
                val plan = group.plan(keepers[group.digest], editable)
                val enabled = skipped[group.digest] != true
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(enabled, { skipped[group.digest] = !it })
                        Text("${group.files.size} copies / ${Formatter.formatFileSize(context, group.digest.count)} each",
                            style = MaterialTheme.typography.titleMedium)
                    }
                }
                val removable = plan.extras.toSet()
                items(group.files) { file ->
                    val keep = plan.keep == file
                    Surface(color = if (keep) SelectionPanel else Panel, shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(keep, { keepers[group.digest] = file }, enabled = enabled)
                                Thumbnail(file, Modifier.size(42.dp))
                                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                    Text(file.doc.name)
                                    Text(if (!enabled) "Skipped" else if (keep) "Keep" else if (file in removable) "Move to Trash" else "Read only",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Text(if (file.parent.local) file.parent.id else file.parent.name,
                                color = Muted, style = MaterialTheme.typography.bodySmall)
                            Row {
                                TextButton({ send(file.item, false) }) { Text("Open") }
                                TextButton({ open(file.parent) }) { Text("Folder") }
                            }
                        }
                    }
                }
            }
        }
        if (groups.isNotEmpty()) Button({ pending = plans }, Modifier.fillMaxWidth().padding(vertical = 8.dp), enabled = count > 0) {
            Text("Remove duplicates ($count)  /  ${Formatter.formatFileSize(context, bytes)}")
        }
    }
    pending?.let { batch ->
        Confirm("Remove duplicate copies?",
            "Move ${batch.sumOf { it.extras.size }} extra copies to Trash? The marked copies stay in place. Empty Trash later to free storage.",
            "Move to Trash", { pending = null }) { model.operations.cleanDuplicates(batch) }
    }
}
