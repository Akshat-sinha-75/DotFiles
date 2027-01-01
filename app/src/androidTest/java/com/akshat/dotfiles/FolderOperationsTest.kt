package com.akshat.dotfiles

import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class FolderOperationsTest {
    @Test fun mixedBatchRoundTrip() = runBlocking {
        val test = InstrumentationRegistry.getInstrumentation()
        val context = test.targetContext
        val automation = test.uiAutomation
        fun shell(command: String) {
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes() }
        }
        org.junit.Assume.assumeTrue(Build.HARDWARE in setOf("ranchu", "goldfish"))
        val modern = Build.VERSION.SDK_INT >= 30
        if (modern) shell("appops set --uid " + context.packageName + " MANAGE_EXTERNAL_STORAGE allow")
        else {
            shell("pm grant " + context.packageName + " android.permission.READ_EXTERNAL_STORAGE")
            shell("pm grant " + context.packageName + " android.permission.WRITE_EXTERNAL_STORAGE")
        }
        val storage = TreeStorage(context)
        val volume = storage.device.roots().first()
        val base = File(volume.id, "Download/DotRoundTrip-" + UUID.randomUUID())
        check(base.mkdir())
        val parent = Place(volume.tree, base.path, base.name)
        val ops = Operations(context, storage, this) {}
        suspend fun idle() {
            withTimeout(30000) {
                do { delay(35) } while (ops.progress.value != null)
            }
        }
        suspend fun transfer(target: Place) {
            ops.plan(target)
            idle()
            val plan = ops.proposal.value ?: error(ops.outcome.value.toString())
            ops.confirm(plan, false)
            idle()
            assertTrue(ops.outcome.value.toString(), ops.outcome.value?.message?.contains("verified") == true)
            ops.acknowledge()
        }
        fun folder(name: String): Place {
            val file = File(base, name)
            check(file.mkdir())
            return Place(volume.tree, file.path, name)
        }
        fun verify(root: File) {
            assertEquals("one", File(root,"A/nested/.hidden").readText())
            assertTrue(File(root, "B/empty").isDirectory)
            assertEquals("two", File(root,"note.txt").readText())
        }
        try {
            idle()
            File(base, "A/nested").mkdirs()
            File(base, "A/nested/.hidden").writeText("one")
            File(base, "B/empty").mkdirs()
            File(base, "note.txt").writeText("two")
            val batch = storage.children(parent).map { Choice(parent, it) }
            assertEquals(3, batch.size)
            ops.compress(batch, "backup")
            idle()
            assertTrue(ops.outcome.value.toString(), ops.outcome.value?.message?.contains("Verified") == true)
            ZipFile(File(base, "backup.zip")).use { zip ->
                assertNotNull(zip.getEntry("A/nested/.hidden"))
                assertNotNull(zip.getEntry("B/empty/"))
                assertNotNull(zip.getEntry("note.txt"))
            }
            ops.acknowledge()
            ops.select(batch)
            ops.plan(Place(volume.tree, File(base,"A/nested").path, "nested"))
            idle()
            assertNull(ops.proposal.value)
            ops.acknowledge()
            val copies = folder("Copies")
            transfer(copies)
            verify(File(copies.id))
            verify(base)
            val moved = folder("Moved")
            ops.select(batch, true)
            transfer(moved)
            verify(File(moved.id))
            assertTrue(batch.none { File(it.doc.id).exists() })
            assertEquals(3, ops.vault.entries.value.size)
            val recovered = folder("Recovered")
            ops.vault.entries.value.filter { it.parent == parent }.forEach {
                ops.restore(it)
                transfer(recovered)
            }
            verify(File(recovered.id))
            ops.trash(storage.children(copies).map { Choice(copies, it) })
            idle()
            assertTrue(ops.outcome.value.toString(), storage.children(copies).isEmpty())
            assertEquals(3, ops.vault.entries.value.size)
            val batchInTrash = ops.vault.entries.value.filter { it.parent == copies }
            val keep = batchInTrash.single { it.name == "note.txt" }
            ops.deleteSelected(batchInTrash.filter { it.key != keep.key })
            idle()
            ops.vault.load()
            assertEquals(listOf(keep), ops.vault.entries.value)
            assertEquals("two", ops.vault.open(keep).bufferedReader().use { it.readText() })
            ops.acknowledge()
            ops.emptyTrash(listOf(keep))
            idle()
            assertEquals("Trash emptied.", ops.outcome.value?.message)
            ops.vault.load()
            verify(File(recovered.id))
            assertTrue(ops.vault.entries.value.isEmpty())
            ops.acknowledge()

            // Exercise real MediaStore visibility, not just filesystem existence.
            val album = folder("Album")
            val picture = File(album.id, "restored.png")
            val nested = File(base, "Nested/Photos/inside.png")
            check(nested.parentFile!!.mkdirs())
            for (image in listOf(picture, nested)) {
                context.resources.openRawResource(R.drawable.dot_art).use { stream ->
                    image.outputStream().use { stream.copyTo(it) }
                }
            }
            @Suppress("DEPRECATION")
            suspend fun indexed(file: File, expected: Boolean) {
                val images = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                repeat(100) {
                    val present = context.contentResolver.query(images, arrayOf("_id"), "_data = ?",
                        arrayOf(file.path), null)?.use { it.moveToFirst() } == true
                    if (present == expected) return
                    delay(100)
                }
                fail("MediaStore visibility for ${file.name} should be $expected")
            }
            val scan = indexFolders(listOf(parent), false, status = {}, list = storage::children)
            ops.syncGallery(scan)
            idle()
            indexed(picture, true)
            indexed(nested, true)
            ops.acknowledge()
            val chosen = storage.children(parent).filter { it.name == "Nested" }
                .map { Choice(parent, it) } + storage.children(album).map { Choice(album, it) }
            val conflict = File(base, "conflict.txt")
            conflict.writeText("original")
            ops.trash(chosen + Choice(parent, storage.children(parent).single { it.name == conflict.name }))
            idle()
            assertEquals(3, ops.vault.entries.value.size)
            indexed(picture, false)
            indexed(nested, false)
            check(File(album.id).delete())
            conflict.writeText("new")
            ops.acknowledge()
            ops.restoreOriginal(ops.vault.entries.value.filter { it.parent == parent || it.parent == album })
            idle()
            assertTrue(ops.outcome.value.toString(), ops.vault.entries.value.isEmpty())
            assertEquals("new", conflict.readText())
            assertEquals("original", File(base, "conflict (1).txt").readText())
            assertTrue(picture.isFile && nested.isFile)
            indexed(picture, true)
            indexed(nested, true)
            picture.delete()
            nested.delete()
            ops.gallery.changed(listOf(picture.path, nested.path))
            ops.acknowledge()

            val hidden = File(base, ".Hidden/.Nested")
            check(hidden.mkdirs())
            File(hidden, ".note.txt").writeText("secret")
            val visible = indexFolders(listOf(parent), true, status = {}, list = storage::children)
            val secret = visible.entries.single { it.doc.name == ".note.txt" }
            assertEquals(Category.DOCUMENT, secret.bucket())
            assertEquals(".note.txt", storage.children(secret.parent).single().name)
            assertFalse(indexFolders(listOf(parent), false, status = {}, list = storage::children)
                .entries.any { it.doc.name == ".note.txt" })

            val dup = folder("Duplicates")
            val originals = listOf("first.txt", "second.txt", "third.txt").map {
                File(dup.id, it).apply { writeText("equal bytes") }
            }
            File(dup.id, "different.txt").writeText("other bytes")
            suspend fun report() = findDuplicates(storage.children(dup).map { Choice(dup, it) }, {}) {
                File(it.doc.id).inputStream().use { stream -> digestStream(stream) }
            }
            val group = report().groups.single()
            assertEquals(3, group.files.size)
            val keeper = group.files.single { it.doc.name == "second.txt" }
            val plan = group.plan(keeper, storage.editable())
            originals[1].writeText("new content")
            ops.cleanDuplicates(listOf(plan))
            idle()
            assertTrue(originals.all { it.exists() })
            assertTrue(ops.vault.entries.value.isEmpty())
            ops.acknowledge()
            originals[1].writeText("equal bytes")
            val refreshed = report().groups.single()
            ops.cleanDuplicates(listOf(refreshed.plan(refreshed.files.single { it.doc.name == "second.txt" }, storage.editable())))
            idle()
            assertFalse(originals[0].exists())
            assertEquals("equal bytes", originals[1].readText())
            assertFalse(originals[2].exists())
            assertEquals("other bytes", File(dup.id, "different.txt").readText())
            assertEquals(2, ops.vault.entries.value.count { it.parent == dup })
            ops.acknowledge()
            ops.restoreOriginal(ops.vault.entries.value.filter { it.parent == dup })
            idle()
            assertTrue(originals.all { it.readText() == "equal bytes" })
        } finally {
            base.deleteRecursively()
            // Gradle uninstalls the emulator test APK. Revoking access here kills instrumentation.
        }
    }
}
