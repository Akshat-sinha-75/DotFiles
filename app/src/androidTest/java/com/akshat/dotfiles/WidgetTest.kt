package com.akshat.dotfiles

import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class WidgetTest {
    @Test fun storageWidgetInflatesAndDisplaysSpace() {
        val test = InstrumentationRegistry.getInstrumentation()
        val context = test.targetContext
        test.runOnMainSync {
            val widget = StorageWidget().render(context).apply(context, FrameLayout(context))
            assertEquals(16, widget.findViewById<TextView>(R.id.widget_dots).text.length)
            assertTrue(widget.findViewById<TextView>(R.id.widget_space).text.endsWith("available"))
        }
    }
}
