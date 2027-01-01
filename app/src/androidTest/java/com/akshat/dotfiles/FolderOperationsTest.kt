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
            ops.vault.entries.value.filter { it.parent == copies }.forEach { ops.vault.purge(it) }
            assertTrue(ops.vault.entries.value.isEmpty())
        } finally {
            base.deleteRecursively()
            // Gradle uninstalls the emulator test APK. Revoking access here kills instrumentation.
        }
    }
}
