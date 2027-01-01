package com.akshat.dotfiles

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class UsageTest {
    private val root = Place("tree", "/storage/Download", "Download")

    @Test fun contentGroupsSkipEmptyFilesAndReportOnlyExtraBytes() = runBlocking {
        val items = listOf("a","b","c","d","e").mapIndexed { i, name ->
            Choice(root, Document(name,name,"image/jpeg", if (i == 4) 0 else 10, (5-i).toLong()))
        }
        val result = findDuplicates(items, {}) {
            Fingerprint(10, if (it.doc.name == "c") "different" else "same")
        }
        assertEquals(2, result.extras)
        assertEquals(20L, result.bytes)
        assertEquals("d", result.groups.single().files.first().doc.name)
    }

    @Test fun generatedFilesStayInOther() {
        val files = listOf("gen_nothing_1_1.csv", "gen_nothing_noti_2_1.ogg", "PTT-20261231-WA0054.opus")
            .map { Choice(root, Document(it, it, "audio/ogg", 7)) }
        val photo = Choice(root, Document("photo", "holiday.jpg", "image/jpeg", 15))
        val report = Choice(root, Document("report", "report.csv", "text/csv"))
        val usage = summarize(files + photo + report + Choice(root, Document("dir", "Folder", "vnd.android.document/directory")))
        assertEquals(Usage(3, 21), usage[Category.OTHER])
        assertEquals(Usage(1, 15), usage[Category.IMAGE])
        assertEquals(Usage(1, 0, 1), usage[Category.DOCUMENT])
        assertEquals(3, usage.size)
    }

    @Test fun ignoresMediaMarkersRecursivelyWithoutLosingFiles() = runBlocking {
        val result = indexFolders(listOf(root), false, status = {}) {
            if (it == root) listOf(Document("marker", ".nomedia", "text/plain"),
                Document("dir", "nested", "vnd.android.document/directory"))
            else listOf(Document("photo", "avatar.jpg", "image/jpeg", 20))
        }
        assertEquals(2, result.entries.size)
        assertEquals(Category.OTHER, result.entries.last().bucket())
    }
}
