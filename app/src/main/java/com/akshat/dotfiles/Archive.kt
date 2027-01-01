package com.akshat.dotfiles

import java.io.*
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.*

private const val MAX_BYTES = 256L * 1024 * 1024
private const val MAX_ENTRIES = 1000

fun archivePath(raw: String): List<String> {
    val parts = raw.removeSuffix("/").split('/')
    if (parts.size > 16 || raw.length > 1024 || parts.any { !safeName(it) })
        throw OperationFailure("Unsafe or unsupported ZIP path.")
    return parts
}

data class ArchiveItem(val path: String, val print: Fingerprint?)

suspend fun inspectZip(
    stream: InputStream,
    limit: Long = MAX_BYTES,
    visit: suspend (List<String>, Boolean, ZipInputStream, Long) -> Fingerprint? = { _, dir, input, remaining ->
        if (dir) null else digestStream(input, limit = remaining)
    },
): List<ArchiveItem> {
    val entries = mutableListOf<ArchiveItem>()
    val seen = hashSetOf<String>()
    val folderNames = hashSetOf<String>()
    var bytes = 0L
    ZipInputStream(stream.buffered()).use { input ->
        while (true) {
            currentCoroutineContext().ensureActive()
            val entry = input.nextEntry ?: break
            val parts = archivePath(entry.name)
            val key = parts.joinToString("/").lowercase()
            if (!seen.add(key) || entries.size >= MAX_ENTRIES || entry.size > limit - bytes ||
                (!entry.isDirectory && key in folderNames)) throw OperationFailure("ZIP exceeds limits or has conflicting paths.")
            for (n in 1 until parts.size) {
                val prefix = parts.take(n).joinToString("/").lowercase()
                if (prefix in seen && prefix !in folderNames) throw OperationFailure("Conflicting ZIP paths.")
                folderNames.add(prefix)
            }
            if (entry.isDirectory) {
                if (input.read() != -1) throw OperationFailure("Invalid directory entry.")
                folderNames.add(key)
            }
            if (folderNames.size > MAX_ENTRIES) throw OperationFailure("Too many ZIP folders.")
            val print = visit(parts, entry.isDirectory, input, limit - bytes)
            bytes += print?.count ?: 0L
            if (bytes > limit) throw OperationFailure("Unpacked data exceeds the limit.")
            entries.add(ArchiveItem(entry.name, print))
        }
    }
    if (entries.isEmpty()) throw OperationFailure("Empty or unsupported ZIP.")
    return entries
}

fun Operations.extract(file: Choice, contents: List<ArchiveItem>) = run("Extracting ZIP") {
    val base = file.doc.name.substringBeforeLast('.').ifBlank { "Archive" }
    val names = storage.children(file.parent).mapTo(hashSetOf()) { it.name }
    val root = create(file.parent, "vnd.android.document/directory", freeName(base, names))
    val folders = mutableMapOf("" to root)
    val resolver = storage.resolver
    val source = resolver.openInputStream(file.item.uri) ?: throw IOException()
    val result = inspectZip(source) { parts, directory, input, remaining ->
        var parent = root
        val directories = if (directory) parts else parts.dropLast(1)
        for (i in directories.indices) {
            val key = directories.take(i + 1).joinToString("/")
            parent = folders.getOrPut(key) {
                create(parent, "vnd.android.document/directory", directories[i])
            }
        }
        if (directory) null else {
            val name = parts.last()
            progress.value = Progress("Extracting $name")
            val dest = create(parent, "application/octet-stream", name)
            val print = resolver.openOutputStream(dest.uri, "w")?.use { digestStream(input, it, remaining) }
                ?: throw IOException()
            if (resolver.openInputStream(dest.uri)?.use { digestStream(it, limit = print.count) } != print)
                throw OperationFailure("Extraction failed. Inspect ${root.name}.")
            print
        }
    }
    if (result != contents) throw OperationFailure("Archive changed. Inspect ${root.name}.")
    outcome.value = Outcome("Extracted to ${root.name}", root)
}

fun Operations.compress(files: List<Choice>, name: String) = run("Creating ZIP") {
    val roots = topLevel(files)
    if (roots.isEmpty()) throw OperationFailure("Select at least one item.")
    val parent = roots.first().parent
    val paths = linkedMapOf<String, Place?>()
    val used = hashSetOf<String>()
    var total = 0L
    for (choice in roots) {
        val base = freeName(choice.doc.name, used)
        used.add(base)
        if (choice.doc.directory) {
            val root = sourceFolder(choice)
            for (entry in treeSnapshot(root)) {
                val path = if (entry.relative.isEmpty()) base else "$base/${entry.relative}"
                if (entry.directory) paths["$path/"] = null else {
                    val file = java.io.File(root, entry.relative)
                    paths[path] = Place(choice.parent.tree, file.path, file.name)
                    total += entry.size
                }
            }
        } else {
            paths[base] = choice.item
            total += choice.doc.size ?: 0
        }
    }
    if (paths.size > MAX_ENTRIES || total > MAX_BYTES)
        throw OperationFailure("ZIP limit is 1,000 entries and 256 MiB.")
    paths.keys.forEach { archivePath(it) }
    if (paths.keys.map { it.lowercase() }.distinct().size != paths.size)
        throw OperationFailure("Conflicting archive names.")
    val final = if (name.endsWith(".zip", true)) name else "$name.zip"
    if (!safeName(final) || storage.children(parent).any { it.name.equals(final, true) })
        throw OperationFailure("Choose an unused archive name.")
    val resolver = storage.resolver
    val target = create(parent, "application/zip", final)
    val expected = mutableListOf<ArchiveItem>()
    var bytes = 0L
    ZipOutputStream(resolver.openOutputStream(target.uri, "w") ?: throw IOException()).use { zip ->
        for ((title, item) in paths) {
            archivePath(title)
            progress.value = Progress("Compressing $title")
            zip.putNextEntry(ZipEntry(title))
            val print = if (item == null) null else resolver.openInputStream(item.uri)?.use {
                digestStream(it, zip, MAX_BYTES - bytes)
            } ?: throw IOException()
            bytes += print?.count ?: 0
            zip.closeEntry()
            expected.add(ArchiveItem(title, print))
        }
    }
    if (inspectZip(resolver.openInputStream(target.uri) ?: throw IOException()) != expected)
        throw OperationFailure("Couldn’t verify ZIP. Inspect ${target.name}.")
    outcome.value = Outcome("Verified ${target.name}", parent)
}
