package com.akshat.dotfiles

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class IndexTest {
    private val root = Place("tree", "root", "Root")
    private val dir = Document("nested", "Inside", "vnd.android.document/directory")
    @Test fun totalsIncludeNestedDownloadsWithoutCountingFolders() = runBlocking {
        val download = dir.copy(name = "Download")
        val scan = indexFolders(listOf(root), false, status = {}) {
            when (it.id) {
                "root" -> listOf(download, Document("outside","outside.jpg","image/jpeg",90))
                "nested" -> listOf(dir.copy(id = "sub"), Document("pdf","a.pdf","application/pdf",100))
                else -> listOf(Document("jpg","photo.jpg","image/jpeg",500), Document("hidden",".hidden","image/jpeg",120))
            }
        }
        assertEquals(Usage(2,600), scan.folderUsage()[Choice(root, download).item])
        assertEquals(Usage(3,690), scan.folderUsage()[root])
        assertEquals(Usage(2,600), scan.categoryUsage()[Category.DOWNLOADS])
        assertEquals(Usage(2,590), scan.categoryUsage()[Category.IMAGE])
        assertEquals(2, scan.entries.count(scan::isDownload))
    }

    @Test fun missingFolderIsNotReportedAsEmpty() = runBlocking {
        val scan = indexFolders(listOf(root), false, status = {}) {
            if (it == root) listOf(dir, dir.copy(id = "empty"), Document("file","file.txt","text/plain", 25))
            else if (it.id == "empty") emptyList() else throw SecurityException()
        }
        val usage = scan.folderUsage()
        assertEquals(Usage(1,25,1), usage[root])
        assertEquals(Usage(), usage[Choice(root, dir.copy(id = "empty")).item])
    }

    @Test fun excludesHiddenAndStopsCycles() = runBlocking {
        val scan = indexFolders(listOf(root), false, status = {}) {
            if (it == root) listOf(dir, dir.copy(id = "dot", name = ".private"))
            else listOf(dir.copy(id = "root"))
        }
        assertEquals(2, scan.entries.size)
        assertFalse(scan.truncated)
    }

    @Test fun inaccessibleIsNotEmpty() = runBlocking {
        val scan = indexFolders(listOf(root), true, status = {}) {
            if (it == root) listOf(dir) else throw SecurityException()
        }
        assertEquals(1, scan.missed)
        assertTrue(scan.empty.isEmpty())
    }

    @Test fun limitsAndCategories() = runBlocking {
        val scan = indexFolders(listOf(root), true, 1, {}) { listOf(dir, dir.copy(id = "other")) }
        assertTrue(scan.truncated)
        assertEquals(Category.IMAGE, dir.copy(type = "image/jpeg").category())
        assertEquals(Category.DOCUMENT, dir.copy(type = "application/pdf").category())
    }
}
