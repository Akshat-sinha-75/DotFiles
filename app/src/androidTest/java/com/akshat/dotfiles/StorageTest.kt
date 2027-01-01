package com.akshat.dotfiles

import android.content.Intent
import android.net.Uri
import org.junit.Assert.*
import org.junit.Test

class StorageTest {
    private val tree = "content://local.test/tree/folder%2Fone"
    private val entry = Place(tree, "opaque :?/%", "旅行 · \"notes\".pdf")

    @Test fun multipleShareGrantsReadOnlyForEveryStream() {
        val a = Choice(entry, Document("a", "A.jpg", "image/jpeg"))
        val b = Choice(entry, Document("b", "B.png", "image/png"))
        val intent = shareIntent(listOf(a,b))
        assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        assertEquals("image/*", intent.type)
        assertEquals(2, intent.clipData!!.itemCount)
        assertEquals(b.item.uri, intent.clipData!!.getItemAt(1).uri)
        assertEquals("*/*", shareIntent(listOf(a, Choice(entry, Document("c","C.pdf","application/pdf")))).type)
        assertEquals(Intent.ACTION_SEND, shareIntent(listOf(a)).action)
    }

    @Test fun rendersBoundedPdfThumbnail() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val file = java.io.File.createTempFile("thumb", ".pdf", context.cacheDir)
        try {
            val pdf = android.graphics.pdf.PdfDocument()
            try {
                val page = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(400,800,1).create())
                page.canvas.drawColor(android.graphics.Color.RED)
                pdf.finishPage(page)
                file.outputStream().use { pdf.writeTo(it) }
            } finally { pdf.close() }
            val image = firstPage(context.contentResolver, Uri.fromFile(file))!!
            assertEquals(128, image.width)
            assertEquals(256, image.height)
            assertEquals(android.graphics.Color.RED, image.getPixel(64,128))
        } finally { file.delete() }
    }

    @Test fun identityAndNamesRoundTrip() {
        assertEquals(listOf(entry), places(listOf(entry).encoded()))
        assertEquals(entry.id, entry.uri.lastPathSegment)
        assertEquals(emptyList<Place>(), places(null))
    }

    @Suppress("DEPRECATION")
    @Test fun viewAndShareGrantReadOnlyForOneDocument() {
        for (share in listOf(false, true)) {
            val intent = documentIntent(entry.uri, "application/pdf", share)
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
            assertEquals(1, intent.clipData!!.itemCount)
            assertEquals(entry.uri, intent.clipData!!.getItemAt(0).uri)
            assertEquals("application/pdf", intent.type)
            if (share) {
                assertEquals(Intent.ACTION_SEND, intent.action)
                assertEquals(entry.uri, intent.extras?.get(Intent.EXTRA_STREAM))
            } else {
                assertEquals(Intent.ACTION_VIEW, intent.action)
                assertEquals(entry.uri, intent.data)
            }
        }
        assertEquals("*/*", documentIntent(Uri.EMPTY, "", false).type)
    }

    @Test fun historyRespectsPrivacyAndStableIds() {
        val empty = Library(roots = listOf(Place(tree, "folder/one", "Root")))
        assertTrue(empty.copy(history = false).record(entry).recent.isEmpty())
        val renamed = entry.copy(name = "Updated.pdf")
        assertEquals(listOf(renamed), empty.record(entry).record(renamed).recent)
        assertTrue(empty.record(entry).remove(tree).recent.isEmpty())
    }
}
