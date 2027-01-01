package com.akshat.dotfiles

import android.text.format.Formatter
import android.os.StatFs
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
fun Page(key: Any, content: @Composable () -> Unit) {
    val motion = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { motion.animateTo(1f, tween(200)) }
    Column(Modifier.fillMaxSize().graphicsLayer {
        alpha = motion.value
        translationY = (1 - motion.value) * 14.dp.toPx()
    }) { content() }
}

fun Choice.bucket(): Category = if (personal()) doc.category().takeUnless { it == Category.ALL }
    ?: Category.OTHER else Category.OTHER

data class Usage(val count: Int = 0, val bytes: Long = 0, val unknown: Int = 0)

fun summarize(entries: List<Choice>) = entries.asSequence().filterNot { it.doc.directory }
    .groupingBy { it.bucket() }.fold(Usage()) { old, item ->
        Usage(old.count + 1, old.bytes + (item.doc.size ?: 0), old.unknown + if (item.doc.size == null) 1 else 0)
    }

private fun fileCount(n: Int) = if (n == 1) "1 file" else "$n files"

internal data class Breakdown(val files: Long, val apps: AppSpace?, val trash: Long, val other: Long, val separate: Boolean)

internal fun breakdown(used: Long, indexed: Long, media: Long, apps: AppSpace?, trash: Long): Breakdown {
    // Media and our recovery vault have their own rows. Android includes both in data.
    val adjusted = apps?.copy(data = (apps.data - media - trash).coerceAtLeast(0))
    val rest = used - indexed - trash - (adjusted?.total ?: 0)
    return Breakdown(indexed, adjusted, trash, rest.coerceAtLeast(0), rest < 0)
}

internal fun physicalCapacity(context: android.content.Context, partition: Long) = runCatching {
    context.getSystemService(android.app.usage.StorageStatsManager::class.java)!!
        .getTotalBytes(android.os.storage.StorageManager.UUID_DEFAULT).coerceAtLeast(partition)
}.getOrDefault(partition)

private data class Disk(val name: String, val capacity: Long, val available: Long,
                        val internalDisk: Boolean, val usage: Breakdown, val system: Long, val types: Map<Category, Usage>)
private data class Overview(val disks: List<Disk>, val large: Usage,
                            val downloads: Usage, val largest: List<Pair<Place, Usage>>, val candidates: Int)

private fun overview(scan: Scan, roots: List<Place>, context: android.content.Context, trash: Long): Overview {
    val fallback = context.filesDir.path
    val primary = android.os.Environment.getExternalStorageDirectory().canonicalPath
    val disks = roots.map { it.name to it.id }.ifEmpty { listOf("Internal storage" to fallback) }.mapNotNull { (name, path) ->
        runCatching {
            val internal = path == fallback || path == primary
            val disk = StatFs(if (internal) fallback else path)
            val root = roots.find { it.id == path }
            val files = scan.entries.filter { !it.doc.directory && it.parent.tree == root?.tree }
            val indexed = files.sumOf { it.doc.size ?: 0L }
            val media = files.filter { it.doc.id.startsWith("$path/Android/media/", true) }.sumOf { it.doc.size ?: 0L }
            val apps = if (internal) measureApps(context) else null
            val free = disk.availableBytes
            val capacity = if (internal) physicalCapacity(context, disk.totalBytes) else disk.totalBytes
            Disk(name, capacity, free, internal,
                breakdown(disk.totalBytes - free, indexed, media, apps, if (internal) trash else 0L),
                capacity - disk.totalBytes, summarize(files))
        }.getOrNull()
    }
    val totals = scan.folderUsage()
    val top = scan.entries.asSequence().filter { it.doc.directory && it.parent in roots }
        .map { it.item to (totals[it.item] ?: Usage()) }.filter { it.second.bytes > 0 }
        .sortedByDescending { it.second.bytes }.take(5).toList()
    val files = scan.entries.filterNot { it.doc.directory }
    val candidates = files.mapNotNull { it.doc.size?.takeIf { n -> n > 0 } }.groupingBy { it }.eachCount()
        .values.filter { it > 1 }.sum()
    fun usage(matches: (Choice) -> Boolean) = files.filter(matches).fold(Usage()) { sum, f -> sum + f.doc.usage() }
    return Overview(disks, usage { (it.doc.size ?: 0) > 100_000_000 },
        usage(scan::isDownload), top, candidates)
}

@Composable
private fun StorageRow(name: String, detail: String, value: String, dot: Color? = null, click: () -> Unit) {
    Surface(onClick = click, color = Panel, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) {
                Box(Modifier.size(10.dp).background(dot, androidx.compose.foundation.shape.CircleShape))
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f).padding(end = 6.dp)) {
                Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Text(value, style = MaterialTheme.typography.bodySmall)
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Muted)
        }
    }
}

@Composable
fun Analysis(model: BrowserModel, back: () -> Unit, trash: () -> Unit, browse: (Place) -> Unit, open: (Category) -> Unit) {
    BackHandler(onBack = back)
    val scan by model.scan.collectAsState()
    val volumes by model.volumes.collectAsState()
    val roots = volumes
    val entries by model.operations.vault.entries.collectAsState()
    val revision by model.revision.collectAsState()
    val matches by model.duplicates.collectAsState()
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatFileSize(context, bytes)
    var report by remember { mutableStateOf<Overview?>(null) }
    LaunchedEffect(scan, volumes, entries, revision) {
        val current = scan
        report = current?.let { withContext(Dispatchers.IO) {
            overview(it, volumes, context, entries.sumOf { entry -> entry.digest.count })
        } }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                Text("Storage analysis", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                HomeButton(back)
            }
            DotDivider()
            val data = report
            if (data == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                data.disks.forEach {
                    DiskCard(it, open, trash)
                }
                if (scan?.missed != 0 || scan?.truncated == true || data.disks.any { d -> d.types.values.any { it.unknown > 0 } }) {
                    Text("Some files or sizes are unavailable. Totals may be incomplete.", color = Muted)
                }
                Section("CLEAN UP")
                StorageRow("Duplicate files", matches?.let { if (it.extras == 1) "1 extra copy" else "${it.extras} extra copies" }
                    ?: "${data.candidates} files share a size", matches?.let { size(it.bytes) } ?: "Compare") {
                    open(Category.DUPLICATE)
                }
                StorageRow("Large files", "${data.large.count} over 100 MB", size(data.large.bytes)) { open(Category.LARGE) }
                StorageRow("Trash", if (entries.size == 1) "1 recovery copy" else "${entries.size} recovery copies", size(entries.sumOf { it.digest.count }), click = trash)
                StorageRow("Empty folders", "No files inside", "${scan?.empty?.size ?: 0}") { open(Category.EMPTY) }
                Text("Review before deleting. Only emptying Trash releases the space used by recovery copies.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
                if (data.largest.isNotEmpty()) Section("LARGEST TOP-LEVEL FOLDERS")
                data.largest.forEach { (place, usage) ->
                    StorageRow(place.name, "${fileCount(usage.count)}  /  ${roots.find { it.tree == place.tree }?.name.orEmpty()}",
                        usage.label(context)) { browse(place) }
                }
                Section("MORE TO REVIEW")
                StorageRow("Downloads", "${fileCount(data.downloads.count)}, included above", data.downloads.label(context)) { open(Category.DOWNLOADS) }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

private fun usageSettings(context: android.content.Context) {
    val intent = android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)
    try {
        context.startActivity(intent.setData(android.net.Uri.parse("package:${context.packageName}")))
    } catch (_: Exception) {
        try { context.startActivity(intent.setData(null)) }
        catch (_: Exception) {
            android.widget.Toast.makeText(context, "Usage access settings unavailable", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}


private data class Slice(val label: String, val amount: Long?, val color: Color,
                         val detail: String? = null, val action: (() -> Unit)? = null)

@Composable
private fun DiskCard(disk: Disk, open: (Category) -> Unit, trash: () -> Unit) {
    val context = LocalContext.current
    fun size(n: Long) = Formatter.formatFileSize(context, n)
    val used = disk.capacity - disk.available
    val percent = (100.0 * used / disk.capacity.coerceAtLeast(1) + .5).toInt()
    val usage = disk.usage
    val apps = usage.apps
    val slices = buildList {
        if (disk.internalDisk) {
            add(Slice("Apps", apps?.total, Color(0xFF20AD99), apps?.let {
                "Code ${size(it.code)}   Data ${size(it.data)}   Cache ${size(it.cache)}"
            } ?: "Tap to allow usage access") {
                if (apps == null) usageSettings(context) else open(Category.APPS)
            })
        }
        fun category(type: Category, color: Long, title: String = type.title) {
            val value = disk.types[type] ?: Usage()
            add(Slice(title, value.bytes, Color(color), if (value.unknown > 0) "Some sizes unknown" else null) { open(type) })
        }
        category(Category.IMAGE, 0xFFFA7865)
        category(Category.VIDEO, 0xFFAB81E6, "Videos")
        category(Category.AUDIO, 0xFF539CF1)
        category(Category.DOCUMENT, 0xFFE6AD4D)
        category(Category.INSTALLER, 0xFF8ABD52, "Installation files")
        category(Category.ARCHIVE, 0xFFDA78AB)
        category(Category.OTHER, 0xFF9B927E, "Other files")
        if (disk.internalDisk) {
            add(Slice("Trash", usage.trash, Color(0xFFBD6248), action = trash))
            add(Slice("System & reserved", disk.system.takeIf { it > 0 }, Color(0xFF5879AD), "Estimated partition space"))
        }
        if (!usage.separate) add(Slice(if (disk.internalDisk && apps == null) "Apps & unclassified" else "Unclassified",
            usage.other, Color(0xFF8995A4)))
    }.sortedByDescending { it.amount ?: Long.MAX_VALUE }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(480)) }
    Surface(color = Panel, shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, Outline)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(disk.name, style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$percent%", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    Text(" used", Modifier.weight(1f), color = Muted)
                    Text("${size(disk.available)} free", color = LocalHighlight.current)
                }
                Text("${size(used)} of ${size(disk.capacity)}", style = MaterialTheme.typography.bodySmall, color = Muted)
                Spacer(Modifier.height(12.dp))
                val track = Outline
                val tint = LocalHighlight.current
                Canvas(Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(10.dp))) {
                    drawRect(track)
                    val scale = size.width * progress.value / disk.capacity.coerceAtLeast(1)
                    var x = 0f
                    fun segment(n: Long, color: Color) {
                        val width = scale * n
                        drawRect(color, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Size(width, size.height))
                        x += width
                    }
                    if (usage.separate) segment(used, tint)
                    else slices.forEach { segment(it.amount ?: 0L, it.color) }
                }
                Spacer(Modifier.height(10.dp))
            }
            slices.forEach { slice ->
                val clickable = slice.action?.let { Modifier.clickable(onClick = it) } ?: Modifier
                Row(Modifier.fillMaxWidth().then(clickable).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.size(15.dp, 9.dp).background(slice.color, RoundedCornerShape(5.dp)))
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(slice.label)
                        slice.detail?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
                    }
                    Text(slice.amount?.let { size(it) } ?: if (slice.action != null) "Allow" else "Unknown",
                        fontWeight = FontWeight.SemiBold)
                    if (slice.action != null) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Muted)
                    else Spacer(Modifier.width(18.dp))
                }
            }
            HorizontalDivider(color = Outline)
            Text(when {
                usage.separate -> "Reported sizes overlap. The bar shows total disk usage only."
                apps != null -> "Apps exclude indexed Android/media files and Dot Files Trash. Unclassified includes inaccessible files and filesystem overhead."
                else -> "Unclassified includes storage outside the file index."
            }, Modifier.padding(horizontal = 16.dp).padding(top = 10.dp), color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}
