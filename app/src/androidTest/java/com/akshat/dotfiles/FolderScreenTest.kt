package com.akshat.dotfiles

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewmodel.compose.viewModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FolderScreenTest {
    @get:Rule val ui = createComposeRule()

    @Test fun selectionBlocksAnimatedBackgroundInBothThemes() {
        ui.setContent {
            for (light in listOf(false, true)) {
                CompositionLocalProvider(LocalLight provides light) {
                    DotFilesTheme {
                        assertEquals(1f, SelectionPanel.alpha, 0f)
                        assertNotEquals(Panel, SelectionPanel)
                    }
                }
            }
        }
        ui.waitForIdle()
    }

    private val root = Place("content://local.test/tree/root", "root", "Workspace")
    private val file = Document("file", "Brief.pdf", "application/pdf", 611568)
    private val child = Document("docs", "Documents", "vnd.android.document/directory")
    private val fixture = Contents.Ready(listOf(file, child, file.copy(id = "dot", name = ".draft")))
    private var selected: Place? = null
    private var sharing = false
    private var reconnect = false

    private fun show(read: suspend (Place) -> Contents = { fixture }) {
        ui.setContent {
            val model = viewModel<BrowserModel>()
            val revision by model.revision.collectAsState()
            DotFilesTheme {
                Column {
                    RealFolder(listOf(root), Library(), model, revision,
                        { selected = it.lastOrNull() }, { reconnect = true },
                        { place, share -> selected = place; sharing = share }, read)
                }
            }
        }
    }

    private fun await(label: String) {
        ui.waitUntil(8000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun dragSelectsTwoWithoutOpening() {
        show { Contents.Ready(listOf(file, file.copy(id = "second", name = "Second.pdf"))) }
        await("Second.pdf")
        val a = ui.onNodeWithText("Brief.pdf").fetchSemanticsNode().boundsInRoot.center
        val b = ui.onNodeWithText("Second.pdf").fetchSemanticsNode().boundsInRoot.center
        ui.onRoot().performTouchInput {
            down(a)
            advanceEventTime(800)
            moveTo(b)
            up()
        }
        await("2 selected")
        ui.onNodeWithContentDescription("Share").assertIsDisplayed()
        ui.onNodeWithContentDescription("Clear selection").performClick()
        ui.runOnIdle { assertNull(selected) }
    }

    @Test fun mixedDragAndSelectAll() {
        show()
        await("Brief.pdf")
        val a = ui.onNodeWithText("Documents").fetchSemanticsNode().boundsInRoot.center
        val b = ui.onNodeWithText("Brief.pdf").fetchSemanticsNode().boundsInRoot.center
        ui.onRoot().performTouchInput {
            down(a)
            advanceEventTime(800)
            moveTo(b)
            up()
        }
        await("2 selected")
        ui.onNodeWithContentDescription("Copy").assertIsDisplayed()
        ui.onNodeWithContentDescription("Share").assertDoesNotExist()
        ui.onNodeWithText("Documents").performClick()
        await("1 selected")
        ui.onNodeWithText("All shown").performClick()
        await("2 selected")
        ui.runOnIdle { assertNull(selected) }
    }

    @Test fun selectedDeletionRequiresConfirmationAndUsesSelectedKeys() {
        val targets = listOf("one", "two").map { SavedFile(it, root, "same.jpg", Fingerprint(123, "test"), 0L) }
        var removed = emptyList<SavedFile>()
        ui.setContent { DotFilesTheme {
            TrashSelectionBar(targets, clear = {}, restore = {}, delete = { removed = it })
        } }
        ui.onNodeWithText("Delete forever").performClick()
        ui.onNodeWithText("Delete 2 selected items?").assertExists()
        ui.onNodeWithText("Cancel").performClick()
        ui.runOnIdle { assertTrue(removed.isEmpty()) }
        ui.onNodeWithText("Delete forever").performClick()
        ui.onNodeWithText("Delete").performClick()
        ui.runOnIdle { assertEquals(targets, removed) }
    }

    @Test fun emptyTrashRequiresConfirmation() {
        val files = listOf(SavedFile("test", root, "demo", Fingerprint(123, "test"), 0L))
        var removed = emptyList<SavedFile>()
        ui.setContent { DotFilesTheme { EmptyTrashButton(files) { removed = it } } }
        ui.onNodeWithText("Empty Trash").performClick()
        ui.onNodeWithText("Cancel").performClick()
        ui.runOnIdle { assertTrue(removed.isEmpty()) }
        ui.onNodeWithText("Empty Trash").performClick()
        ui.onNodeWithText("Delete forever").performClick()
        ui.runOnIdle { assertEquals(files, removed) }
    }

    @Test fun hiddenAndSearch() {
        show()
        await("Brief.pdf")
        ui.onNodeWithText(".draft").assertDoesNotExist()
        ui.onNode(hasSetTextAction()).assertDoesNotExist()
        ui.onNodeWithContentDescription("Find in this folder").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("absent")
        await("No matches in this folder")
        ui.onNodeWithContentDescription("Clear search").performClick()
        await("Brief.pdf")
        ui.onNodeWithContentDescription("Close search").performClick()
        ui.onNode(hasSetTextAction()).assertDoesNotExist()
        ui.onNodeWithText("Documents").performClick()
        ui.runOnIdle { assertEquals("docs", selected?.id) }
    }

    @Test fun fileDetailsAndSingleFileShare() {
        show()
        await("Brief.pdf")
        ui.onNodeWithText("Brief.pdf").performClick()
        ui.runOnIdle { assertEquals("file", selected?.id); assertFalse(sharing) }
        ui.onNodeWithContentDescription("Info for Brief.pdf").performClick()
        val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        ui.onAllNodesWithText(android.text.format.Formatter.formatFileSize(ctx, 611568L)).assertCountEquals(2)
        listOf("Rename", "Copy to\u2026", "Move to\u2026", "Trash").forEach {
            ui.onNodeWithText(it).assertDoesNotExist()
        }
        ui.onNodeWithText("Share").performClick()
        ui.runOnIdle { assertTrue(sharing); assertEquals("file", selected?.id) }
    }

    @Test fun retryAndReconnectAreDistinct() {
        var attempts = 0
        show {
            if (++attempts == 1) Contents.Problem("Offline") else Contents.Problem("Lost grant", true)
        }
        await("Retry")
        ui.onNodeWithText("Retry").performClick()
        await("Reconnect")
        ui.onNodeWithText("Reconnect").performClick()
        ui.runOnIdle { assertTrue(reconnect) }
    }

    @Test fun emptyDirectory() {
        show { Contents.Ready(emptyList()) }
        await("This folder is empty")
        ui.onNodeWithText("Retry").assertDoesNotExist()
    }
}
