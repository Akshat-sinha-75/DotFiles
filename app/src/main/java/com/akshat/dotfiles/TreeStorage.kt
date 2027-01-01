package com.akshat.dotfiles

import android.content.ClipData
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.CancellationSignal
import android.provider.DocumentsContract as Contract
import android.provider.DocumentsContract.Document as Columns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class Place(val tree: String, val id: String, val name: String) {
    val uri: Uri get() = Contract.buildDocumentUriUsingTree(Uri.parse(tree), id)
    val root get() = Contract.getTreeDocumentId(Uri.parse(tree)) == id
}

fun documentIntent(uri: Uri, type: String, share: Boolean): Intent =
    Intent(if (share) Intent.ACTION_SEND else Intent.ACTION_VIEW).apply {
        val mime = type.takeIf { '/' in it } ?: "*/*"
        if (share) {
            setType(mime)
            putExtra(Intent.EXTRA_STREAM, uri)
        } else setDataAndType(uri, mime)
        clipData = ClipData.newRawUri("Document", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

class TreeStorage(private val context: android.content.Context) {
    val resolver: ContentResolver = context.contentResolver
    val device = DeviceStorage(context)
    private val fields = arrayOf(Columns.COLUMN_DOCUMENT_ID, Columns.COLUMN_DISPLAY_NAME,
        Columns.COLUMN_MIME_TYPE, Columns.COLUMN_SIZE, Columns.COLUMN_LAST_MODIFIED, Columns.COLUMN_FLAGS)

    fun granted(): Set<String> = resolver.persistedUriPermissions
        .filter { it.isReadPermission }.mapTo(mutableSetOf()) { it.uri.toString() } + device.roots().map { it.tree }

    fun editable(): Set<String> = resolver.persistedUriPermissions.filter {
        it.isReadPermission && it.isWritePermission && trusted(it.uri)
    }.mapTo(mutableSetOf()) { it.uri.toString() } + if (deviceAccess(context, true)) device.roots().map { it.tree } else emptyList()

    fun trusted(uri: Uri) = uri.authority in setOf(
        "com.android.externalstorage.documents", "com.android.providers.downloads.documents"
    )

    fun retain(uri: Uri, edit: Boolean) {
        val write = if (edit && trusted(uri)) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or write)
    }

    fun release(uri: Uri) {
        // Older pickers may offer both modes even though we only persist read access.
        resolver.releasePersistableUriPermission(uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    suspend fun stat(place: Place): Document =
        if (place.local) withContext(Dispatchers.IO) { device.stat(place) }
        else query(place.uri).firstOrNull { it.id == place.id } ?: throw FileNotFoundException()

    suspend fun children(place: Place): List<Document> {
        if (place.local) return withContext(Dispatchers.IO) { device.children(place) }
        if (place.tree !in withContext(Dispatchers.IO) { granted() }) throw SecurityException()
        return query(Contract.buildChildDocumentsUriUsingTree(Uri.parse(place.tree), place.id))
    }

    fun delete(place: Place): Boolean = if (place.local) device.delete(place)
        else Contract.deleteDocument(resolver, place.uri)

    private suspend fun query(uri: Uri): List<Document> = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            try {
                val result = resolver.query(uri, fields, null, null, null, signal)?.use { cursor ->
                    val columns = fields.map { cursor.getColumnIndex(it) }
                    fun text(i: Int) = columns[i].takeIf { it >= 0 }?.let(cursor::getString)
                    fun number(i: Int) = columns[i].takeIf { it >= 0 && !cursor.isNull(it) }
                        ?.let(cursor::getLong)?.takeIf { it >= 0 }
                    val rows = linkedMapOf<String, Document>()
                    while (cursor.moveToNext()) {
                        signal.throwIfCanceled()
                        val id = text(0) ?: continue
                        val mime = text(2) ?: "application/octet-stream"
                        rows[id] = Document(id, text(1) ?: "Unnamed", mime,
                            if (mime == Columns.MIME_TYPE_DIR) null else number(3),
                            number(4)?.takeIf { it > 0 }, number(5)?.toInt() ?: 0)
                    }
                    if (cursor.extras.getBoolean(Contract.EXTRA_LOADING) ||
                        cursor.extras.containsKey(Contract.EXTRA_ERROR)) throw IOException()
                    rows.values.toList()
                } ?: throw IOException()
                continuation.resume(result)
            } catch (e: Exception) {
                continuation.resumeWithException(e)
            }
        }
    }
}
