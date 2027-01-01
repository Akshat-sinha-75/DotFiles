package com.akshat.dotfiles

import android.content.Context
import android.media.MediaScannerConnection
import android.webkit.MimeTypeMap
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*

class GallerySync(private val context: Context) {
    private fun media(path: String): Boolean {
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(File(path).extension.lowercase())
        return mime?.substringBefore('/') in setOf("image", "video", "audio")
    }

    // MediaStore owns gallery visibility. Only publish final shared paths, never vault blobs.
    fun changed(paths: List<String>) {
        val files = paths.filter(::media)
        if (files.isEmpty()) return
        runCatching { MediaScannerConnection.scanFile(context, files.toTypedArray(), null, null) }
    }

    fun tree(root: File, snapshot: FolderCopy) {
        changed(snapshot.entries.mapNotNull { (path, digest) ->
            if (digest == null) null else File(root, path).path
        })
    }

    suspend fun repair(scan: Scan, progress: (Int) -> Unit): Pair<Int, Int> {
        val paths = scan.entries.filter { it.parent.local && !it.doc.directory && !it.excluded &&
            !it.doc.hidden && !it.doc.id.contains("/.") && media(it.doc.id) }.map { it.doc.id }
        var indexed = 0
        for (batch in paths.chunked(100)) {
            currentCoroutineContext().ensureActive()
            val done = CompletableDeferred<Unit>()
            val pending = AtomicInteger(batch.size)
            val found = AtomicInteger()
            MediaScannerConnection.scanFile(context, batch.toTypedArray(), null) { _, uri ->
                if (uri != null) found.incrementAndGet()
                if (pending.decrementAndGet() == 0) done.complete(Unit)
            }
            if (withTimeoutOrNull(30000) { done.await() } == null)
                throw OperationFailure("Android is still indexing media. Check Gallery again shortly.")
            indexed += found.get()
            progress(indexed)
        }
        return indexed to paths.size
    }
}
