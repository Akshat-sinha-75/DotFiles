package com.akshat.dotfiles

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class BrowserTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun waitForHome() {
        ui.waitUntil(10000) {
            ui.onAllNodes(hasText("Allow storage access") or hasText("Internal storage")).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("FILES").assertIsDisplayed()
        ui.onNodeWithText("Sample files").assertDoesNotExist()
        ui.onNodeWithText("Add folder").assertDoesNotExist()
    }

    @Test fun homeTrashAndLayouts() {
        waitForHome()
        ui.onNodeWithText("Trash").performScrollTo().performClick()
        ui.onNodeWithText("Detailed").performClick().assertIsSelected()
        ui.onNodeWithText("List").performClick().assertIsSelected()
        ui.onNodeWithContentDescription("Home").performClick()
        ui.onNodeWithText("Trash").assertExists()
    }

    @Test fun firstLaunchUsesDeviceAccess() { waitForHome() }

    @Test fun homeSurvivesRecreation() {
        waitForHome()
        ui.activityRule.scenario.recreate()
        waitForHome()
    }

    @Test fun optionalFolderAccessInMenu() {
        waitForHome()
        ui.onNodeWithContentDescription("Options").performClick()
        ui.onNodeWithText("Connect a folder").assertExists()
    }
}
