package com.akshat.dotfiles

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val pdfCache = LruCache<String, Bitmap>(32)
private val renderSlots = Semaphore(2)

internal fun firstPage(resolver: ContentResolver, uri: Uri): Bitmap? =
    resolver.openFileDescriptor(uri, "r")?.use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            if (renderer.pageCount == 0) return null
            renderer.openPage(0).use { page ->
                val scale = 256f / maxOf(page.width, page.height)
                Bitmap.createBitmap((page.width * scale).toInt().coerceIn(1,256),
                    (page.height * scale).toInt().coerceIn(1,256), Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(android.graphics.Color.WHITE)
                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

@Composable
fun Thumbnail(file: Choice, modifier: Modifier) {
    DocumentThumbnail(file.doc, file.item.uri, modifier)
}

@Composable
fun DocumentThumbnail(doc: Document, uri: Uri, modifier: Modifier) {
    if (doc.directory) {
        Icon(painterResource(R.drawable.ic_folder), null, modifier.size(32.dp))
        return
    }
    val context = LocalContext.current
    val key = "$uri|${doc.modified}|${doc.size}"
    val ext = doc.name.substringAfterLast('.', "").lowercase()
    val video = doc.type.startsWith("video/") || ext in listOf("mp4","mkv","webm","mov")
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(Outline), contentAlignment = Alignment.Center) {
        var failed by remember(key) { mutableStateOf(false) }
        val image = doc.type.startsWith("image/") || video || ext in listOf("png","jpg","jpeg","webp","gif","heic","bmp")
        if (!image || failed) Text(ext.take(4).uppercase().ifBlank { "FILE" }, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        if (image) {
            val request = remember(key) {
                ImageRequest.Builder(context).data(uri).memoryCacheKey(key).size(420)
                    .apply { if (video) decoderFactory(VideoFrameDecoder.Factory()) }
                    .crossfade(140).build()
            }
            AsyncImage(request, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { failed = true })
        } else if (doc.type == "application/pdf" || ext == "pdf") {
            var bitmap by remember(key) { mutableStateOf(pdfCache.get(key)) }
            LaunchedEffect(key) {
                if (bitmap == null) bitmap = withContext(Dispatchers.IO) {
                    renderSlots.withPermit {
                        try { pdfCache.get(key) ?: firstPage(context.contentResolver, uri)?.also { pdfCache.put(key, it) } }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { null }
                    }
                }
            }
            bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().background(Outline), contentScale = ContentScale.Fit) }
        }
    }
}
