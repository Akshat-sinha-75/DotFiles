package com.akshat.dotfiles

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// Walk strictly: a missing, unreadable or linked child must never silently disappear.
data class Branch(val relative: String, val directory: Boolean, val size: Long, val modified: Long)

suspend fun treeSnapshot(root: File): List<Branch> {
    val queue = ArrayDeque<File>()
    queue.add(root)
    val result = mutableListOf<Branch>()
    while (queue.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val file = queue.removeFirst()
        val attrs = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        if (file.canonicalFile != file || (!attrs.isDirectory && !attrs.isRegularFile) ||
            (file == root && !attrs.isDirectory) || (file != root && !safeName(file.name)))
            throw OperationFailure("Cannot safely include ${file.name}. Originals kept.")
        result.add(Branch(file.relativeTo(root).path, attrs.isDirectory, if (attrs.isDirectory) 0 else attrs.size(),
            attrs.lastModifiedTime().toMillis()))
        if (attrs.isDirectory) {
            val children = file.listFiles() ?: throw OperationFailure("Cannot read ${file.name}. Originals kept.")
            queue.addAll(children.sortedBy { it.name })
        }
    }
    return result
}

fun topLevel(items: List<Choice>): List<Choice> {
    val folders = items.filter { it.parent.local && it.doc.directory }.mapTo(hashSetOf()) { it.doc.id }
    return items.distinctBy { it.item.uri }.filter { item ->
        !item.parent.local || folders.isEmpty() ||
            generateSequence(File(item.doc.id).parentFile) { it.parentFile }.none { it.path in folders }
    }
}

fun Operations.sourceFolder(choice: Choice, write: Boolean = false): File {
    if (!choice.item.local || choice.item.root)
        throw OperationFailure("Use Internal storage or a mounted drive for folder operations.")
    val file = storage.device.resolve(choice.item, write)
    if (file.parent == android.provider.DocumentsContract.getTreeDocumentId(android.net.Uri.parse(choice.item.tree))
        && file.name.equals("Android", true)) throw OperationFailure("Android contains protected app storage.")
    if (storage.device.stat(choice.item) != choice.doc) throw OperationFailure("Folder changed. Select it again.")
    return file
}

fun checkDestination(source: File, destination: File) {
    if (destination.toPath().startsWith(source.toPath()))
        throw OperationFailure("Choose a location outside the selected folder.")
}

private fun checked(root: File, relative: String): File {
    val child = if (relative.isEmpty()) root else File(root, relative)
    if (child.canonicalFile != child || !child.toPath().startsWith(root.toPath())) throw SecurityException()
    return child
}

private fun manifest(files: Map<String, Fingerprint?>): Fingerprint {
    val hash = MessageDigest.getInstance("SHA-256")
    var total = 0L
    files.toSortedMap().forEach { (path, print) ->
        hash.update(path.toByteArray())
        hash.update(0.toByte())
        hash.update((print?.hash ?: "folder").toByteArray())
        total += print?.count ?: 0
    }
    return Fingerprint(total, hash.digest().joinToString("") { "%02x".format(it) })
}

data class FolderCopy(val digest: Fingerprint, val entries: Map<String, Fingerprint?>)

suspend fun copyTree(source: File, target: File, status: (String) -> Unit): FolderCopy {
    checkDestination(source, target)
    val before = treeSnapshot(source)
    val prints = linkedMapOf<String, Fingerprint?>()
    for (entry in before) {
        currentCoroutineContext().ensureActive()
        val src = checked(source, entry.relative)
        val dst = checked(target, entry.relative)
        if (entry.directory) {
            Files.createDirectory(dst.toPath())
            prints[entry.relative] = null
        } else {
            status(src.name)
            prints[entry.relative] = verifiedTransfer({ src.inputStream() },
                { Files.newOutputStream(dst.toPath(), java.nio.file.StandardOpenOption.CREATE_NEW) },
                { dst.inputStream() }, entry.size) { _, _ -> }
            java.io.RandomAccessFile(dst, "rw").use { it.fd.sync() }
        }
    }
    if (treeSnapshot(source) != before) throw OperationFailure("Folder changed. Inspect the copy before retrying.")
    return FolderCopy(manifest(prints), prints)
}

// Never recursively delete a live source. Check each file, then remove only empty directories.
suspend fun removeVerifiedTree(root: File, backup: FolderCopy) {
    for ((relative, print) in backup.entries.entries.toList().asReversed()) {
        currentCoroutineContext().ensureActive()
        val file = checked(root, relative)
        if (Files.isDirectory(file.toPath(), LinkOption.NOFOLLOW_LINKS) != (print == null))
            throw OperationFailure("Item changed. Recovery copy saved.")
        if (print != null && file.inputStream().use { digestStream(it) } != print)
            throw OperationFailure("File changed. Recovery copy saved. Check the original folder.")
        currentCoroutineContext().ensureActive()
        Files.delete(file.toPath())
    }
}
