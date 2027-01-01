package com.akshat.dotfiles

import android.content.Context
import android.provider.DocumentsContract
import android.util.AtomicFile
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

data class SavedFile(val key: String, val parent: Place, val name: String,
                     val digest: Fingerprint, val time: Long, val folder: Boolean = false)

class Vault(context: Context) {
    private val settings = context.getSharedPreferences("trash_settings", Context.MODE_PRIVATE)
    val expiry = MutableStateFlow(settings.getBoolean("expire", false))
    fun setExpiry(enabled: Boolean) {
        settings.edit().putBoolean("expire", enabled).apply()
        expiry.value = enabled
    }

    fun expireOnLaunch() {
        if (!expiry.value) return
        val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        for (saved in entries.value) {
            if (saved.time in 1 until cutoff && (if (saved.folder) blob(saved.key).isDirectory else blob(saved.key).length() == saved.digest.count))
                purge(saved)
        }
    }

    private val directory = File(context.noBackupFilesDir, "trash")
    val entries = MutableStateFlow<List<SavedFile>>(emptyList())

    private fun blob(key: String) = File(directory, "$key.bin")
    private fun metadata(key: String) = AtomicFile(File(directory, "$key.json"))

    fun load() {
        entries.value = directory.listFiles().orEmpty().filter { it.extension == "json" }.mapNotNull {
            runCatching {
                val json = JSONObject(String(it.readBytes()))
                SavedFile(it.nameWithoutExtension, places(json.getString("parent")).single(),
                    json.getString("name"), Fingerprint(json.getLong("bytes"), json.getString("digest")),
                    json.getLong("time"), json.optBoolean("folder"))
            }.getOrNull()
        }.sortedByDescending { it.time }
    }

    fun previewUri(saved: SavedFile) = android.net.Uri.fromFile(blob(saved.key))

    fun open(saved: SavedFile) = blob(saved.key).inputStream()

    suspend fun stash(ops: Operations, choice: Choice, required: Fingerprint? = null, beforeDelete: suspend () -> Unit = {}) {
        val storage = ops.storage
        val source = choice.item
        val doc = choice.doc
        if (doc.directory || source.tree !in storage.editable() ||
            !doc.supports(DocumentsContract.Document.FLAG_SUPPORTS_DELETE) || storage.stat(source) != doc)
            throw OperationFailure("Can’t safely remove ${doc.name}. The source was kept.")
        directory.mkdirs()
        if (doc.size != null && android.os.StatFs(directory.path).availableBytes <= doc.size)
            throw OperationFailure("Not enough internal space. The original was kept.")
        val key = UUID.randomUUID().toString()
        val file = blob(key)
        val resolver = storage.resolver
        fun input() = resolver.openInputStream(source.uri) ?: throw IOException()
        var recorded = false
        try {
            val digest = verifiedTransfer(::input, { file.outputStream() }, { file.inputStream() }, doc.size) { bytes, _ ->
                ops.progress.value = Progress("Securing ${doc.name}", bytes, doc.size)
            }
            if (required != null && digest != required) throw OperationFailure("File changed. Both copies kept.")
            java.io.RandomAccessFile(file, "rw").use { it.fd.sync() }
            saveRecord(key, choice, digest)
            recorded = true
            if (input().use { digestStream(it) } != digest || storage.stat(source) != doc)
                throw OperationFailure("Source changed. The original and recovery copy were kept.")
            currentCoroutineContext().ensureActive()
            beforeDelete()
            currentCoroutineContext().ensureActive()
            if (!storage.delete(source))
                throw OperationFailure("Trash copy saved. Couldn’t remove the original.")
        } finally {
            if (!recorded) file.delete()
        }
    }

    private fun saveRecord(key: String, choice: Choice, digest: Fingerprint) {
            val record = JSONObject().put("folder", choice.doc.directory).put("parent", listOf(choice.parent).encoded()).put("name", choice.doc.name)
                .put("bytes", digest.count).put("digest", digest.hash).put("time", System.currentTimeMillis())
            val meta = metadata(key)
            val stream = meta.startWrite()
            try {
                stream.write(record.toString().toByteArray())
                meta.finishWrite(stream)
            } catch (e: Exception) {
                meta.failWrite(stream)
                throw e
            }
            if (String(meta.readFully()) != record.toString()) throw IOException()
            val saved = SavedFile(key, choice.parent, choice.doc.name, digest, record.getLong("time"), choice.doc.directory)
            entries.value = listOf(saved) + entries.value
    }

    suspend fun stashFolder(ops: Operations, choice: Choice, required: Fingerprint?) {
        val source = ops.sourceFolder(choice, true)
        directory.mkdirs()
        val key = UUID.randomUUID().toString()
        val target = blob(key).canonicalFile
        var saved = false
        try {
            val backup = copyTree(source, target) { ops.progress.value = Progress("Securing $it") }
            if (required != null && required != backup.digest) throw OperationFailure("Folder changed. Original kept.")
            saveRecord(key, choice, backup.digest)
            saved = true
            try { removeVerifiedTree(source, backup) } finally { ops.gallery.tree(source, backup) }
        } finally {
            if (!saved) target.deleteRecursively()
        }
    }

    fun folder(saved: SavedFile): File {
        require(saved.folder && saved in entries.value)
        return blob(saved.key).canonicalFile
    }

    fun purge(saved: SavedFile) {
        require(saved in entries.value)
        removeCopy(saved)
        load()
    }

    suspend fun purgeBatch(confirmed: List<SavedFile>) {
        val current = entries.value.toHashSet()
        try {
            for (saved in confirmed) {
                currentCoroutineContext().ensureActive()
                if (!current.remove(saved)) continue
                try { removeCopy(saved) }
                catch (_: IOException) { continue }
                catch (_: SecurityException) { continue }
            }
        } finally {
            load()
        }
    }

    private fun removeCopy(saved: SavedFile) {
        val file = blob(saved.key)
        if (file.exists() && !(if (saved.folder) file.deleteRecursively() else file.delete())) throw IOException()
        metadata(saved.key).delete()
    }
}
