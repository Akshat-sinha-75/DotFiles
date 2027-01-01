package com.akshat.dotfiles

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.*

class TransferTest {
    @Test fun conflictsPreserveNames() {
        assertEquals("photo (2).jpg", freeName("photo.jpg", setOf("PHOTO.JPG", "photo (1).jpg")))
        assertEquals(".env (1)", freeName(".env", setOf(".env")))
        assertEquals("notes", freeName("notes", emptySet()))
    }

    @Test fun unsafeNames() {
        listOf("", "..", "a/b", "a\\b", "x.", " ", "x\u0000", "旅".repeat(90)).forEach {
            assertFalse(safeName(it))
        }
        assertTrue(safeName(".config"))
    }

    @Test fun streamRoundTrip() = runBlocking {
        for (source in listOf(ByteArray(0), ByteArray(450000) { it.toByte() })) {
            val target = ByteArrayOutputStream()
            val result = verifiedTransfer({ source.inputStream() }, { target },
                { target.toByteArray().inputStream() }, null) { _, _ -> }
            assertEquals(source.size.toLong(), result.count)
            assertArrayEquals(source, target.toByteArray())
        }
    }

    @Test fun failuresAreNeverSuccess() = runBlocking {
        val source = "abc".toByteArray()
        for (fault in listOf("short", "mismatch", "full", "close", "lost")) {
            val failure = runCatching {
                verifiedTransfer({ source.inputStream() }, {
                    object : ByteArrayOutputStream() {
                        override fun write(b: ByteArray, off: Int, len: Int) {
                            if (fault == "full") throw IOException()
                            super.write(b, off, len)
                        }
                        override fun close() { if (fault == "close") throw IOException() }
                    }
                }, {
                    if (fault == "lost") throw SecurityException()
                    (if (fault == "mismatch") "xyz" else "abc").byteInputStream()
                }, if (fault == "short") 5 else 3) { _, _ -> }
            }
            assertTrue(fault, failure.isFailure)
            assertEquals("abc", String(source))
        }
    }

    @Test fun cancelClosesStreams() = runBlocking {
        var closed = false
        val output = object : ByteArrayOutputStream() {
            override fun close() { closed = true }
        }
        val job = launch {
            verifiedTransfer({ ByteArray(512000).inputStream() }, { output },
                { error("Must not verify") }, null) { _, _ -> cancel() }
        }
        job.join()
        assertTrue(job.isCancelled && closed && output.size() < 512000)
    }
}
