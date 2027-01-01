package com.akshat.dotfiles

import org.junit.Assert.*
import org.junit.Test

class DirectoryTest {
    private fun visibleDocuments(rows: List<Document>, query: String, hidden: Boolean, order: Order, desc: Boolean) =
        filterDocuments(sortedDocuments(rows, hidden, order, desc), query)

    private val a = Document("a", "Alpha.TXT", "text/plain", 14, 300)
    private val b = Document("b", "Bravo.jpg", "image/jpeg", 3, 400)
    private val missing = Document("m", "Absent", "application/octet-stream")
    private val folder = Document("dir", "Zulu", "vnd.android.document/directory")
    private val hidden = a.copy(id = "h", name = ".config")
    private val rows = listOf(b, hidden, missing, a, folder)
    private fun names(order: Order, descending: Boolean = false) =
        visibleDocuments(rows, "", false, order, descending).map { it.id }

    @Test fun namesKeepFoldersFirstInBothDirections() {
        assertEquals(listOf("dir", "m", "a", "b"), names(Order.NAME))
        assertEquals(listOf("dir", "b", "a", "m"), names(Order.NAME, true))
    }

    @Test fun unknownMetadataAlwaysLast() {
        assertEquals(listOf("dir", "b", "a", "m"), names(Order.SIZE))
        assertEquals(listOf("dir", "a", "b", "m"), names(Order.SIZE, true))
        assertEquals(listOf("dir", "b", "a", "m"), names(Order.DATE, true))
        assertEquals(listOf("dir", "a", "b", "m"), names(Order.DATE))
    }

    @Test fun mimeGroupsAndDuplicateNames() {
        assertEquals(listOf("dir", "m", "b", "a"), names(Order.TYPE))
        val dup = a.copy(id = "z")
        assertEquals(listOf(a, dup), visibleDocuments(listOf(dup, a), "", false, Order.NAME, false))
    }

    @Test fun filterRespectsScopeAndHiddenSetting() {
        assertEquals(listOf(a), visibleDocuments(rows, "  tXt ", false, Order.NAME, false))
        assertTrue(visibleDocuments(rows, ".config", false, Order.NAME, false).isEmpty())
        assertEquals(listOf(hidden), visibleDocuments(rows, ".config", true, Order.NAME, false))
        assertTrue(visibleDocuments(rows, "nothing", true, Order.NAME, false).isEmpty())
    }

    @Test fun tenThousandDocuments() {
        val files = (1..10000).map { a.copy(id = "$it", name = "Photo $it.jpg") }
        assertEquals("10000", visibleDocuments(files, "10000", false, Order.NAME, false).single().id)
    }

    @Test fun historyMovesReopenedEntriesToFrontAndLimitsSize() {
        val result = recentFirst((1..16).toList(), 6) { it.toString() }
        assertEquals(6, result.first())
        assertEquals(12, result.distinct().size)
        assertEquals(12, result.size)
    }

    @Test fun removalForgetsOnlyTheSelectedTree() {
        val root = Place("one", "A", "Sample")
        val other = root.copy(tree = "two")
        val lib = Library(roots = listOf(root, other), pins = listOf(root), recent = listOf(root, other))
        assertEquals(Library(roots = listOf(other), recent = listOf(other)), lib.remove("one"))
        assertEquals(lib, lib.record(other.copy(tree = "removed")))
    }
}
