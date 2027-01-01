package com.akshat.dotfiles

import android.content.Context
import android.provider.DocumentsContract as SAF
import android.provider.DocumentsContract.Document as Flags
import android.util.AtomicFile
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

data class Choice(val parent: Place, val doc: Document, val excluded: Boolean = false, val revealHidden: Boolean = false) {
    val item get() = Place(parent.tree, doc.id, doc.name)
}

data class Progress(val label: String, val bytes: Long = 0, val total: Long? = null)
data class Outcome(val message: String, val destination: Place? = null)
data class Proposal(val files: List<Choice>, val folder: Place, val names: List<String>) {
    val conflicts get() = files.indices.any { files[it].doc.name != names[it] }
}

fun Document.supports(flag: Int) = flags and flag != 0
class OperationFailure(message: String) : IOException(message)

class Operations(
    context: Context,
    val storage: TreeStorage,
    private val scope: CoroutineScope,
    private val refresh: () -> Unit,
) {
    val gallery = GallerySync(context.applicationContext)
    val vault = Vault(context)

    fun syncGallery(scan: Scan) = run("Updating Gallery", invalidate = false) {
        val (found, total) = gallery.repair(scan) { progress.value = Progress("Indexed $it media files") }
        outcome.value = Outcome("Android indexed $found of $total media files. Gallery may take a moment to update.")
    }
    private val library = LibraryStore(context)
    val moving = MutableStateFlow(false)
    val restoring = MutableStateFlow<SavedFile?>(null)
    private val journal = AtomicFile(context.filesDir.resolve("active-operation.json"))
    val progress = MutableStateFlow<Progress?>(null)
    val outcome = MutableStateFlow<Outcome?>(null)
    val clipboard = MutableStateFlow(emptyList<Choice>())
    val proposal = MutableStateFlow<Proposal?>(null)
    private var work: Job? = null

    init {
        run("Checking transfers", invalidate = false) {
            vault.load()
            vault.expireOnLaunch()
            if (journal.baseFile.exists()) {
                val record = JSONObject(String(journal.readFully()))
                val parent = places(record.getString("destination")).single()
                val name = record.getString("name")
                val actual = runCatching { storage.children(parent).find {
                    it.id == record.optString("created") || it.name == name
                } }.getOrNull()
                outcome.value = Outcome("Interrupted transfer. Inspect " +
                    (actual?.name ?: name) + " before retrying. No file was automatically removed.", parent)
            }
        }
    }

    private fun record(data: JSONObject) {
        val stream = journal.startWrite()
        try {
            stream.write(data.toString().toByteArray())
            journal.finishWrite(stream)
        } catch (e: Exception) {
            journal.failWrite(stream)
            throw e
        }
    }

    fun acknowledge() {
        outcome.value = null
        if (work?.isActive != true) journal.delete()
    }

    fun cancel() { work?.cancel() }

    fun run(label: String, invalidate: Boolean = true, task: suspend () -> Unit) {
        if (work?.isCompleted == false) return
        progress.value = Progress(label)
        work = scope.launch {
            try { withContext(Dispatchers.IO) { task() } }
            catch (_: CancellationException) { outcome.value = Outcome(if (label == "Emptying Trash" || label == "Deleting selected items") "Stopped. Removed items cannot be recovered." else "Stopped. Check the destination before retrying.") }
            catch (e: OperationFailure) { outcome.value = Outcome(e.message ?: "Operation stopped") }
            catch (_: SecurityException) { outcome.value = Outcome("Access changed. Reconnect the folder and retry.") }
            catch (_: Exception) { outcome.value = Outcome("Couldn’t finish. Check free space, folder access and the destination.") }
            finally {
                progress.value = null
                if (invalidate) refresh()
            }
        }
    }

    suspend fun writable(folder: Place) {
        if (folder.tree !in storage.editable() || !storage.stat(folder).supports(Flags.FLAG_DIR_SUPPORTS_CREATE))
            throw OperationFailure("Choose an editable local folder.")
    }

    suspend fun create(parent: Place, type: String, name: String): Place {
        if (!safeName(name)) throw OperationFailure("Choose a shorter, valid name.")
        writable(parent)
        val before = storage.children(parent)
        if (before.any { it.name.equals(name, true) }) throw OperationFailure("That name is already taken.")
        if (parent.local) return storage.device.create(parent, name, type)
        val uri = SAF.createDocument(storage.resolver, parent.uri, type, name) ?: throw IOException()
        val created = Place(parent.tree, SAF.getDocumentId(uri), name)
        if (before.any { it.id == created.id }) throw OperationFailure("Provider did not create a new item.")
        return created.copy(name = storage.stat(created).name)
    }

    fun newFolder(parent: Place, name: String) = run("Creating folder") {
        val created = create(parent, Flags.MIME_TYPE_DIR, name)
        outcome.value = Outcome("Created ${created.name}", created)
    }

    fun select(files: List<Choice>, move: Boolean = false) {
        restoring.value = null
        moving.value = move
        clipboard.value = files
    }

    fun restore(saved: SavedFile) {
        val doc = Document(saved.key, saved.name, if (saved.folder) Flags.MIME_TYPE_DIR else "application/octet-stream", saved.digest.count)
        select(listOf(Choice(saved.parent, doc)))
        restoring.value = saved
    }

    private suspend fun stash(choice: Choice, required: Fingerprint? = null, beforeDelete: suspend () -> Unit = {}) {
        if (choice.doc.directory) vault.stashFolder(this, choice, required)
        else {
            vault.stash(this, choice, required, beforeDelete)
            if (choice.item.local) gallery.changed(listOf(choice.item.id))
        }
        fun inside(p: Place) = p.uri == choice.item.uri ||
            (choice.doc.directory && p.local && p.id.startsWith(choice.doc.id + "/"))
        library.update { lib -> lib.copy(recent = lib.recent.filterNot(::inside), pins = lib.pins.filterNot(::inside)) }
    }

    fun cleanDuplicates(plans: List<DuplicatePlan>) = run("Checking duplicates") {
        var removed = 0
        var skipped = 0
        val protected = plans.mapTo(hashSetOf()) { it.keep.item.uri }
        for (plan in plans) {
            suspend fun verifyKeeper() {
                if (storage.stat(plan.keep.item) != plan.keep.doc ||
                    storage.resolver.openInputStream(plan.keep.item.uri)?.use { digestStream(it) } != plan.digest)
                    throw OperationFailure("Kept copy changed.")
            }
            for (extra in plan.extras) {
                currentCoroutineContext().ensureActive()
                if (extra.doc.directory || extra.item.uri in protected) { skipped++; continue }
                try {
                    verifyKeeper()
                    stash(extra, plan.digest) { verifyKeeper() }
                    removed++
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { skipped++ }
            }
        }
        outcome.value = Outcome((if (removed == 1) "1 extra copy moved to Trash." else "$removed extra copies moved to Trash.") +
            if (skipped > 0) " $skipped skipped. Check files, access and available space." else "")
    }

    fun trash(files: List<Choice>) = run("Moving to Trash") {
        val roots = topLevel(files)
        for (choice in roots) stash(choice)
        outcome.value = Outcome("${roots.size} moved to Trash")
    }

    fun emptyTrash(confirmed: List<SavedFile>) = run("Emptying Trash", invalidate = false) {
        vault.purgeBatch(confirmed)
        val remaining = vault.entries.value.size
        outcome.value = Outcome(if (remaining == 0) "Trash emptied." else
            "$remaining item(s) remain in Trash. Check them before retrying.")
    }

    fun deleteSelected(confirmed: List<SavedFile>) = run("Deleting selected items", invalidate = false) {
        val keys = confirmed.mapTo(hashSetOf()) { it.key }
        vault.purgeBatch(confirmed)
        val remaining = vault.entries.value.count { it.key in keys }
        outcome.value = Outcome(if (remaining == 0) "Deleted ${keys.size} selected item(s) permanently."
            else "$remaining selected item(s) could not be deleted. Check Trash before retrying.")
    }

    fun purge(saved: SavedFile) = run("Removing recovery copy") {
        vault.purge(saved)
        outcome.value = Outcome("Removed from Trash")
    }

    fun plan(parent: Place) = run("Checking destination") {
        val files = if (restoring.value != null) clipboard.value else topLevel(clipboard.value)
        writable(parent)
        val used = storage.children(parent).mapTo(hashSetOf()) { it.name }
        val names = files.map { choice ->
            if (choice.doc.directory) {
                if (!parent.local) throw OperationFailure("Choose a device folder for this transfer.")
                if (restoring.value == null) checkDestination(sourceFolder(choice), storage.device.resolve(parent, true))
            }
            if (restoring.value == null && choice.parent.uri.authority == parent.uri.authority &&
                choice.parent.id == parent.id)
                throw OperationFailure("Choose a different destination folder.")
            freeName(choice.doc.name, used).also { used.add(it) }
        }
        proposal.value = Proposal(files, parent, names)
    }

    fun confirm(plan: Proposal, skip: Boolean) = run("Preparing copy") {
        proposal.value = null
        var copied = 0
        for ((index, choice) in plan.files.withIndex()) {
            currentCoroutineContext().ensureActive()
            val name = plan.names[index]
            if (skip && name != choice.doc.name) continue
            val saved = restoring.value
            val verified = copyItem(choice, plan.folder, name, saved)
            clipboard.value = clipboard.value - choice
            if (saved != null) vault.purge(saved)
            else if (moving.value) stash(choice, verified)
            copied++
        }
        select(emptyList())
        outcome.value = Outcome("$copied verified · ${plan.files.size - copied} skipped", plan.folder)
    }

    private suspend fun copyItem(choice: Choice, destination: Place, name: String, saved: SavedFile?): Fingerprint {
        return if (choice.doc.directory) {
            if (!safeName(name) || !destination.local) throw OperationFailure("Invalid folder destination.")
            val source = if (saved != null) vault.folder(saved) else sourceFolder(choice)
            val folder = storage.device.resolve(destination, true)
            val target = java.io.File(folder, name)
            storage.device.resolve(Place(destination.tree, target.path, name), true)
            record(JSONObject().put("destination", listOf(destination).encoded()).put("name", name))
            val result = copyTree(source, target) { progress.value = Progress("Copying $it") }
            if (saved != null && saved.digest != result.digest)
                throw OperationFailure("Recovery verification failed. Trash copy kept.")
            gallery.tree(target, result)
            journal.delete()
            result.digest
        } else copy(choice, destination, name, saved)
    }

    private suspend fun ensureOriginalFolder(parent: Place) {
        if (parent.local) {
            val directory = storage.device.resolve(parent, true)
            if (!directory.exists()) java.nio.file.Files.createDirectories(directory.toPath())
        }
        writable(parent)
    }

    fun restoreOriginal(items: List<SavedFile>) = run("Restoring to original locations") {
        var restored = 0
        var renamed = 0
        val failed = mutableListOf<String>()
        val batch = items.distinctBy { it.key }.sortedBy { it.parent.id.length }
        for (saved in batch) {
            currentCoroutineContext().ensureActive()
            try {
                if (saved !in vault.entries.value) throw IOException()
                val parent = saved.parent
                ensureOriginalFolder(parent)
                val used = storage.children(parent).mapTo(hashSetOf()) { it.name }
                val name = freeName(saved.name, used)
                val choice = Choice(parent, Document(saved.key, saved.name,
                    if (saved.folder) Flags.MIME_TYPE_DIR else "application/octet-stream", saved.digest.count))
                copyItem(choice, parent, name, saved)
                vault.purge(saved)
                restored++
                if (name != saved.name) renamed++
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed.add(saved.name) }
        }
        val message = buildString {
            append("Restored $restored of ${batch.size} to original locations.")
            if (renamed > 0) append(" Kept both copies for $renamed name conflicts.")
            if (failed.isNotEmpty()) append(" Check the destination and Trash for ${failed.take(3).joinToString()}. You can also restore elsewhere.")
        }
        outcome.value = Outcome(message, if (restored > 0) batch.map { it.parent }.distinct().singleOrNull() else null)
    }

    suspend fun renameItem(item: Place, name: String): Place {
        if (!safeName(name)) throw OperationFailure("Invalid name")
        if (item.tree !in storage.editable() || !storage.stat(item).supports(Flags.FLAG_SUPPORTS_RENAME))
            throw OperationFailure("Rename is unavailable here.")
        if (item.local) return storage.device.rename(item, name)
        val next = SAF.renameDocument(storage.resolver, item.uri, name) ?: throw IOException()
        val renamed = item.copy(id = SAF.getDocumentId(next), name = name)
        return renamed.copy(name = storage.stat(renamed).name)
    }

    private suspend fun copy(choice: Choice, parent: Place, name: String, saved: SavedFile?): Fingerprint {
        val source = choice.item
        val doc = if (saved == null) storage.stat(source) else choice.doc
        if (doc.directory || doc != choice.doc || !safeName(name))
            throw OperationFailure("Source changed or the name is invalid. Refresh and select again.")
        val id = UUID.randomUUID().toString()
        val log = JSONObject().put("operation", id).put("source", listOf(source).encoded())
            .put("destination", listOf(parent).encoded()).put("name", name)
            .put("bytes", doc.size).put("modified", doc.modified).put("step", "create")
        record(log)
        val temp = create(parent, "application/octet-stream", "dot-transfer-$id.part")
        if (!temp.name.contains(id) || temp.uri == source.uri)
            throw OperationFailure("Unexpected provider response. Inspect the destination.")
        var publishing = false
        try {
            record(log.put("created", temp.id).put("step", "stream"))
            val target = storage.stat(temp)
            if (!target.supports(Flags.FLAG_SUPPORTS_RENAME) || !target.supports(Flags.FLAG_SUPPORTS_WRITE))
                throw OperationFailure("This provider doesn’t support verified copies.")
            val resolver = storage.resolver
            val print = verifiedTransfer(
                { if (saved != null) vault.open(saved) else resolver.openInputStream(source.uri) ?: throw FileNotFoundException() },
                { resolver.openOutputStream(temp.uri, "w") ?: throw IOException() },
                { resolver.openInputStream(temp.uri) ?: throw FileNotFoundException() },
                doc.size,
            ) { bytes, checking ->
                if (bytes <= 131072 || bytes == doc.size || bytes - (progress.value?.bytes ?: 0) >= 1048576)
                    progress.value = Progress(if (checking) "Verifying $name" else "Copying $name", bytes, doc.size)
            }
            if ((saved == null && storage.stat(source) != doc) || (saved != null && saved.digest != print))
                throw OperationFailure("Source changed. Copy stopped.")
            if (storage.children(parent).any { it.name.equals(name, true) })
                throw OperationFailure("A file with that name just appeared. Choose the destination again.")
            record(log.put("step", "publish").put("digest", print.hash))
            currentCoroutineContext().ensureActive()
            publishing = true
            val published = renameItem(temp, name)
            if (published.name != name || resolver.openInputStream(published.uri)?.use { digestStream(it) } != print)
                throw OperationFailure("Couldn’t verify the final file. Inspect the destination.")
            journal.delete()
            if (published.local) gallery.changed(listOf(published.id))
            return print
        } finally {
            if (!publishing) withContext(NonCancellable) {
                runCatching {
                    if (storage.stat(temp).name == temp.name && temp.name.contains(id) &&
                        storage.delete(temp)) journal.delete()
                }
            }
        }
    }
}
