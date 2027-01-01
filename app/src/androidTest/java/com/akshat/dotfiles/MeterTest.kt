package com.akshat.dotfiles

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.Assert.assertEquals

class MeterTest {
    @Test fun launcherFollowsStorageInBothDirections() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        try {
            for (percent in listOf(0, 31, 100, 50, 5, 5)) {
                val dots = redDots(100, 100L - percent)
                assertEquals((percent + 2) / 5, dots)
                Meter.select(app, dots)
                val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)
                assertEquals(app.packageName + ".Meter" + dots, launch?.component?.className)
            }
        } finally { Meter.refresh(app) }
    }
}
