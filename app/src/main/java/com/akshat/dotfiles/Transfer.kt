package com.akshat.dotfiles

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

fun safeName(name: String): Boolean = name.isNotBlank() && name == name.trim() &&
    name != "." && name != ".." && !name.endsWith('.') && name.toByteArray().size <= 255 &&
    name.none { it.isISOControl() || it in "/\\:*?\"<>|" }

fun freeName(requested: String, used: Set<String>): String {
    val lower = used.mapTo(hashSetOf()) { it.lowercase() }
    if (requested.lowercase() !in lower) return requested
    val dot = requested.lastIndexOf('.').takeIf { it > 0 } ?: requested.length
    val suffix = requested.substring(dot)
    val base = requested.take(dot)
    var n = 1
    while (true) {
        val candidate = "$base (${n++})$suffix"
        if (candidate.lowercase() !in lower) return candidate
    }
}

data class Fingerprint(val count: Long, val hash: String)

suspend fun digestStream(
    source: InputStream,
    output: OutputStream? = null,
    limit: Long = Long.MAX_VALUE,
    progress: (Long) -> Unit = {},
): Fingerprint {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(128 * 1024)
    var total = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val n = source.read(buffer)
        if (n < 0) break
        if (n > limit - total) throw IOException("Size limit exceeded")
        output?.write(buffer, 0, n)
        digest.update(buffer, 0, n)
        total += n
        progress(total)
    }
    return Fingerprint(total, digest.digest().joinToString("") { "%02x".format(it) })
}

suspend fun verifiedTransfer(
    source: () -> InputStream,
    destination: () -> OutputStream,
    reopen: () -> InputStream,
    expectedSize: Long?,
    progress: (Long, Boolean) -> Unit,
): Fingerprint {
    val written = source().use { input ->
        destination().use { output ->
            digestStream(input, output, expectedSize ?: Long.MAX_VALUE) { progress(it, false) }
        }
    }
    if (expectedSize != null && written.count != expectedSize) throw IOException("Source changed")
    val checked = reopen().use { input ->
        digestStream(input, limit = written.count) { progress(it, true) }
    }
    if (checked != written) throw IOException("Verification failed")
    return checked
}
