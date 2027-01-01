package com.akshat.dotfiles

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException

data class Scan(val entries: List<Choice>, val missed: Int, val truncated: Boolean,
                val empty: Set<Place>, val unavailable: Set<Place> = emptySet(),
                val downloads: Set<Place> = emptySet())

enum class Category(val title: String) {
    ALL("All"), IMAGE("Images"), VIDEO("Video"), AUDIO("Audio"), DOCUMENT("Documents"),
    DOWNLOADS("Downloads"), APPS("Apps"), OTHER("Other"), ARCHIVE("Archives"), INSTALLER("Installers"), LARGE("Over 100 MB"), EMPTY("Empty folders"), DUPLICATE("Duplicates")
}

private val internal = setOf("generateaudio", "generateglyph", "generateringtones", "generatenotification",
        "generatenotifications", "cache", "caches", "thumbnails", "android/data", "android/obb",
        "whatsapp voice notes", "system", "temp", "tmp")

fun Choice.personal(): Boolean {
    val path = parent.id.lowercase()
    val name = doc.name.lowercase()
    return (!excluded || revealHidden) && !name.startsWith("gen_nothing_") && !name.startsWith("dot-transfer-") &&
        !(name.startsWith("ptt-") && name.endsWith(".opus")) &&
        parent.name.lowercase() !in internal && path.split('/').none { it in internal || (!revealHidden && it.startsWith(".")) } &&
        (revealHidden || !doc.hidden) && !name.endsWith(".nomedia")
}

private val archives = setOf("zip","7z","rar","tar","gz","bz2","xz")

fun Document.category(): Category = when {
    directory -> Category.ALL
    name.substringAfterLast('.', "").lowercase() in archives -> Category.ARCHIVE
    name.endsWith(".apk", true) || type == "application/vnd.android.package-archive" -> Category.INSTALLER
    type.startsWith("image/") -> Category.IMAGE
    type.startsWith("audio/") -> Category.AUDIO
    type.startsWith("video/") -> Category.VIDEO
    type.startsWith("text/") || type.contains("pdf") || type.contains("document") ||
        type.contains("sheet") || type.contains("presentation") -> Category.DOCUMENT
    else -> Category.ALL
}

suspend fun indexFolders(
    roots: List<Place>, hidden: Boolean, limit: Int = Int.MAX_VALUE,
    status: (Int) -> Unit, list: suspend (Place) -> List<Document>,
): Scan {
    val queue = ArrayDeque(roots)
    val visited = mutableSetOf<Pair<String, String>>()
    val excluded = mutableSetOf<Place>()
    val unavailable = mutableSetOf<Place>()
    val downloads = mutableSetOf<Place>()
    val found = ArrayList<Choice>()
    val empty = mutableSetOf<Place>()
    var missed = 0
    while (queue.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val parent = queue.removeFirst()
        if (!visited.add(parent.tree to parent.id)) continue
        val children = try { list(parent) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { unavailable.add(parent); missed++; continue }
        if (parent.name.equals("Download", true) || parent.name.equals("Downloads", true)) downloads.add(parent)
        if (children.isEmpty()) empty.add(parent)
        val suppress = parent in excluded || children.any { it.name.equals(".nomedia", true) }
        for (doc in children) {
            if (!hidden && doc.hidden) continue
            if (found.size >= limit) return Scan(found, missed, true, empty, unavailable, downloads)
            val child = Choice(parent, doc, suppress, hidden)
            if (suppress && doc.directory) excluded.add(child.item)
            found.add(child)
            if (doc.directory) {
                if (parent in downloads) downloads.add(child.item)
                queue.add(child.item)
            }
        }
        if (found.size == children.size || found.size % 100 < children.size) status(found.size)
    }
    return Scan(found, missed, false, empty, unavailable, downloads)
}

fun Scan.isDownload(entry: Choice) = !entry.doc.directory && entry.parent in downloads && entry.personal()

operator fun Usage.plus(other: Usage) =
    Usage(count + other.count, bytes + other.bytes, unknown + other.unknown)

fun Document.usage() = Usage(1, size ?: 0, if (size == null) 1 else 0)

// Reverse breadth-first order ensures each child total is ready before its parent.
fun Scan.folderUsage(): Map<Place, Usage> {
    val totals = mutableMapOf<Place, Usage>()
    unavailable.forEach { totals[it] = Usage(unknown = 1) }
    for (entry in entries.asReversed()) {
        val amount = if (entry.doc.directory) totals.getOrPut(entry.item) { Usage() } else entry.doc.usage()
        totals[entry.parent] = (totals[entry.parent] ?: Usage()) + amount
    }
    return totals
}

fun Scan.categoryUsage(): Map<Category, Usage> {
    val groups = mutableMapOf<Category, Usage>()
    fun add(category: Category, amount: Usage) {
        groups[category] = (groups[category] ?: Usage()) + amount
    }
    for (entry in entries) {
        if (entry.doc.directory || !entry.personal()) continue
        val amount = entry.doc.usage()
        add(entry.doc.category(), amount)
        if (entry.parent in downloads) add(Category.DOWNLOADS, amount)
    }
    return groups
}
