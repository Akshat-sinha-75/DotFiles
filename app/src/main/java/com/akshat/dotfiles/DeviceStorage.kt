package com.akshat.dotfiles

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.MatrixCursor
import android.net.Uri
import android.os.*
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document as Flags
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.*
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

const val DEVICE_AUTHORITY = "com.akshat.dotfiles.storage"
val Place.local get() = tree.startsWith("content://$DEVICE_AUTHORITY/")

fun deviceAccess(context: Context, write: Boolean = false): Boolean =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else context.checkSelfPermission(if (write) Manifest.permission.WRITE_EXTERNAL_STORAGE
        else Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

@Suppress("DEPRECATION")
fun deviceRoots(context: Context): List<Place> {
    if (!deviceAccess(context)) return emptyList()
    val manager = context.getSystemService(StorageManager::class.java)
    val paths = if (Build.VERSION.SDK_INT >= 30) {
        manager.storageVolumes.mapNotNull { volume ->
            volume.directory?.let { it to if (volume.isPrimary) "Internal storage" else volume.getDescription(context) }
        }
    } else {
        val primary = Environment.getExternalStorageDirectory()
        listOf(primary to "Internal storage") + context.getExternalFilesDirs(null).mapNotNull { directory ->
            val root = directory?.parentFile?.parentFile?.parentFile?.parentFile ?: return@mapNotNull null
            root to (manager.getStorageVolume(root)?.getDescription(context) ?: root.name)
        }
    }
    return paths.distinctBy { it.first.absolutePath }.mapNotNull { (file, name) ->
        if (!file.isDirectory || !file.canRead()) return@mapNotNull null
        val path = file.canonicalPath
        Place(DocumentsContract.buildTreeDocumentUri(DEVICE_AUTHORITY, path).toString(), path, name)
    }
}

fun allowedRelative(relative: String): Boolean {
    val parts = relative.split('/')
    if (parts.any { it == ".." || it == "." || it.isEmpty() }) return false
    return !(parts.first().equals("Android", true) && parts.getOrNull(1)?.lowercase() in
        setOf("data", "obb", "sandbox"))
}

class DeviceStorage(private val context: Context) {
    fun roots() = deviceRoots(context)

    fun resolve(item: Place, write: Boolean = false, mounted: List<Place>? = null): File {
        if (!deviceAccess(context, write)) throw SecurityException()
        val root = (mounted ?: roots()).firstOrNull { it.tree == item.tree } ?: throw SecurityException()
        if (item.id == root.id) return File(root.id)
        if (!item.id.startsWith(root.id + "/") || !allowedRelative(item.id.substring(root.id.length + 1)))
            throw SecurityException()
        val file = File(item.id)
        if (file.canonicalPath != item.id) throw SecurityException()
        return file
    }

    private fun describe(file: File, writable: Boolean): Document {
        val attrs = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        if (!attrs.isDirectory && !attrs.isRegularFile) throw FileNotFoundException()
        val mime = if (attrs.isDirectory) Flags.MIME_TYPE_DIR else
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
        val flags = if (!writable) 0 else Flags.FLAG_SUPPORTS_RENAME or
            (if (attrs.isDirectory) Flags.FLAG_DIR_SUPPORTS_CREATE else Flags.FLAG_SUPPORTS_DELETE or Flags.FLAG_SUPPORTS_WRITE)
        return Document(file.path, file.name, mime, if (attrs.isDirectory) null else attrs.size(),
            attrs.lastModifiedTime().toMillis(), flags)
    }

    fun stat(item: Place) = describe(resolve(item), deviceAccess(context, true))

    suspend fun children(parent: Place, mounted: List<Place>? = null): List<Document> {
        val directory = resolve(parent, mounted = mounted)
        val files = directory.listFiles() ?: throw IOException()
        val writable = deviceAccess(context, true) && directory.canWrite()
        val android = directory.name.equals("Android", true) && directory.parent == DocumentsContract.getTreeDocumentId(Uri.parse(parent.tree))
        return files.mapNotNull { file ->
            currentCoroutineContext().ensureActive()
            if (android && !allowedRelative("Android/" + file.name)) null
            else try { describe(file, writable) } catch (_: IOException) { null } catch (_: SecurityException) { null }
        }
    }

    fun create(parent: Place, name: String, type: String): Place {
        require(safeName(name))
        val target = File(resolve(parent, true), name)
        val item = Place(parent.tree, target.path, name)
        resolve(item, true)
        if (type == Flags.MIME_TYPE_DIR) Files.createDirectory(target.toPath())
        else Files.createFile(target.toPath())
        return item
    }

    fun rename(item: Place, name: String): Place {
        require(safeName(name) && !item.root)
        val file = resolve(item, true)
        val next = Place(item.tree, File(file.parentFile, name).path, name)
        Files.move(file.toPath(), resolve(next, true).toPath())
        return next
    }

    fun delete(item: Place): Boolean {
        val file = resolve(item, true)
        require(!item.root && file.isFile)
        return file.delete()
    }
}

/** Non-exported. External viewers receive a temporary read grant for one document. */
class LocalDocumentProvider : ContentProvider() {
    override fun onCreate() = true

    private fun file(uri: Uri, write: Boolean = false): File {
        val tree = DocumentsContract.buildTreeDocumentUri(DEVICE_AUTHORITY, DocumentsContract.getTreeDocumentId(uri))
        val item = Place(tree.toString(), DocumentsContract.getDocumentId(uri), "")
        val file = DeviceStorage(requireNotNull(context)).resolve(item, write)
        if (!file.isFile) throw FileNotFoundException()
        return file
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val write = mode != "r"
        if (write && (Binder.getCallingUid() != Process.myUid() || mode != "w")) throw SecurityException()
        return ParcelFileDescriptor.open(file(uri, write), if (write)
            ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE
            else ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(uri.lastPathSegment?.substringAfterLast('.')?.lowercase()) ?: "application/octet-stream"

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): MatrixCursor {
        val file = file(uri)
        val fields = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(fields).apply {
            addRow(fields.map { when (it) {
                OpenableColumns.DISPLAY_NAME -> file.name
                OpenableColumns.SIZE -> file.length()
                Flags.COLUMN_MIME_TYPE -> getType(uri)
                else -> null
            } })
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
