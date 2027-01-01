package com.akshat.dotfiles

import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class ArchiveTest {
    private fun zip(vararg names: String) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            for (name in names) {
                zip.putNextEntry(ZipEntry(name))
                zip.write("test".toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray().inputStream()

    @Test fun rejectTraversal() {
        listOf("../outside", "/root", "bad\\evil", "a/./b", "C:/x", "a//b", "a/".repeat(17)).forEach {
            assertTrue(it, runCatching { archivePath(it) }.isFailure)
        }
    }

    @Test fun verifyAndLimitInflation() = runBlocking {
        val list = inspectZip(zip("x/a.txt", "x/b.txt"))
        assertEquals(2, list.size)
        assertEquals(list[0].print, list[1].print)
        assertTrue(runCatching { inspectZip(zip("a", "b"), 7) }.isFailure)
        assertTrue(runCatching { inspectZip(zip("A", "a")) }.isFailure)
        assertTrue(runCatching { inspectZip(zip("x", "x/a")) }.isFailure)
        assertTrue(runCatching { inspectZip("bad".byteInputStream()) }.isFailure)
    }
}
