package com.akshat.dotfiles

import org.junit.Assert.*
import org.junit.Test

class DevicePathTest {
    @Test fun privateAndTraversalPathsAreRejected() {
        for (name in listOf("/data", "Download/../data", "Android/data", "ANDROID/OBB/pkg", "./a", "a//b")) {
            assertFalse(name, allowedRelative(name))
        }
        assertTrue(allowedRelative("Android/media/app/photo.png"))
        assertTrue(allowedRelative("Download/data/one.txt"))
    }

    @Test fun mediaAndDocumentCategories() {
        fun category(mime: String) = Document("id", "file", mime).category()
        assertEquals(Category.IMAGE, category("image/png"))
        assertEquals(Category.DOCUMENT, category("application/pdf"))
        assertEquals(Category.AUDIO, category("audio/wav"))
        assertEquals(Category.VIDEO, category("video/mp4"))
    }
}
