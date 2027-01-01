package com.akshat.dotfiles

import org.junit.Assert.*
import org.junit.Test

class BreakdownTest {
    @Test fun excludesCacheAndAppMediaFromDoubleCounting() {
        val apps = appSpace(100, 400, 75)
        assertEquals(AppSpace(100, 325, 75), apps)
        val totals = breakdown(1000, 450, 150, apps, 50)
        assertEquals(Breakdown(450, AppSpace(100, 125, 75), 50, 200, false), totals)
    }

    @Test fun noPermissionKeepsMediaInFiles() {
        assertEquals(Breakdown(450, null, 50, 500, false), breakdown(1000, 450, 150, null, 50))
    }

    @Test fun inconsistentStatsNeverGiveNegativeSpace() {
        val apps = appSpace(100, 10, 15)
        assertEquals(AppSpace(100, 0, 10), apps)
        assertEquals(Breakdown(25, apps, 0, 0, true), breakdown(120, 25, 0, apps, 0))
    }
}
