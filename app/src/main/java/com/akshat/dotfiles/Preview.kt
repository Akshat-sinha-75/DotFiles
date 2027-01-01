package com.akshat.dotfiles

import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import kotlinx.coroutines.*
import java.io.IOException

enum class Viewer { IMAGE, TEXT, AUDIO, ZIP }

fun Document.viewer(): Viewer? = when {
    type.startsWith("image/") -> Viewer.IMAGE
    type.startsWith("audio/") -> Viewer.AUDIO
    name.endsWith(".zip", true) -> Viewer.ZIP
    type.startsWith("text/") || name.substringAfterLast('.').lowercase() in
        setOf("json", "xml", "kt", "java", "txt", "md", "log", "sh", "conf", "yaml", "csv") -> Viewer.TEXT
    else -> null
}

@Composable
fun LocalViewer(file: Choice, ops: Operations, writable: Boolean, back: () -> Unit) {
    BackHandler(onBack = back)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                Text(file.doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DotDivider()
            when (file.doc.viewer()) {
                Viewer.IMAGE -> {
                    var zoom by remember { mutableFloatStateOf(1f) }
                    var offset by remember { mutableStateOf(Offset.Zero) }
                    val state = rememberTransformableState { scale, pan, _ ->
                        zoom = (zoom * scale).coerceIn(1f, 6f)
                        offset = if (zoom > 1f) offset + pan else Offset.Zero
                    }
                    TextButton({ zoom = 1f; offset = Offset.Zero }) { Text("Reset zoom") }
                    SubcomposeAsyncImage(file.item.uri, file.doc.name,
                        modifier = Modifier.fillMaxSize().transformable(state).graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offset.x
                            translationY = offset.y
                        },
                        error = { Text("Image unavailable") })
                }
                Viewer.AUDIO -> AudioPreview(file)
                else -> StreamPreview(file, ops, writable, back)
            }
        }
    }
}

@Composable
private fun StreamPreview(file: Choice, ops: Operations, writable: Boolean, back: () -> Unit) {
    var lines by remember { mutableStateOf<List<String>?>(null) }
    var archive by remember { mutableStateOf<List<ArchiveItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(file) {
        try {
            withContext(Dispatchers.IO) {
                val stream = ops.storage.resolver.openInputStream(file.item.uri) ?: throw IOException()
                if (file.doc.viewer() == Viewer.ZIP) {
                    val items = inspectZip(stream)
                    archive = items
                    lines = items.map { it.path }
                } else {
                    val out = java.io.ByteArrayOutputStream()
                    stream.use { digestStream(it, out, 2L * 1024 * 1024) }
                    lines = out.toString("UTF-8").chunked(1200)
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = if (e is OperationFailure) e.message else
            "Cannot preview. Text limit is 2 MB. ZIP limit is 1,000 entries and 256 MB unpacked." }
    }
    if (error != null) Text(error.orEmpty())
    else if (lines == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    else {
        if (archive != null && writable) Button({ confirm = true }) { Text("Extract to new folder") }
        if (lines.isNullOrEmpty()) Text("Empty file", color = Muted)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(lines.orEmpty()) { line ->
                SelectionContainer { Text(line, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    if (confirm) Confirm("Extract ZIP?", "Create a new folder here. If interrupted, partially extracted files may remain.",
        "Extract", { confirm = false }) { archive?.let { ops.extract(file, it) }; back() }
}

@Composable
private fun AudioPreview(file: Choice) {
    val context = LocalContext.current
    val player = remember { MediaPlayer() }
    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var position by remember { mutableFloatStateOf(0f) }
    DisposableEffect(player) {
        player.setOnPreparedListener { ready = true }
        player.setOnCompletionListener { playing = false; position = 0f }
        player.setOnErrorListener { _, _, _ -> failed = true; playing = false; true }
        onDispose { player.release() }
    }
    LaunchedEffect(player) {
        try {
            withContext(Dispatchers.IO) {
                player.setDataSource(context, file.item.uri)
            }
            player.prepareAsync()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(player) {
        onPauseOrDispose {
            if (playing) runCatching { player.pause() }
            playing = false
        }
    }
    LaunchedEffect(playing) {
        while (playing) {
            position = player.currentPosition.toFloat() / player.duration.coerceAtLeast(1)
            delay(250)
        }
    }
    when {
        failed -> Text("Audio unavailable")
        !ready -> LinearProgressIndicator()
        else -> {
            Slider(position, { position = it; player.seekTo((it * player.duration).toInt()) })
            Button({
                if (playing) player.pause() else player.start()
                playing = !playing
            }) { Text(if (playing) "Pause" else "Play") }
        }
    }
}
