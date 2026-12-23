package dev.shulhi.rex

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TerminalActionsDrawerTest {
    @get:Rule val ui = createComposeRule()

    @Test fun actionsScrollWhileHeaderStaysVisible() {
        val open = mutableStateOf(true)
        val paneControls = mutableStateOf(false)
        val manageSession = mutableStateOf(false)
        val events = mutableListOf<String>()
        ui.setContent {
            RexTheme(true, ThemeCatalog.defaults[0]) {
                if (manageSession.value) TerminalActionGroupDrawer(
                    "Manage session", "Close manage session",
                    actions = listOf(
                        TerminalDrawerAction("New session", ChromeIcon.ADD, opensDrawer = true) {},
                        TerminalDrawerAction("Rename session", ChromeIcon.EDIT) {},
                        TerminalDrawerAction("Refresh sessions", ChromeIcon.REFRESH) {},
                        TerminalDrawerAction("Close session", ChromeIcon.CLOSE, destructive = true) {},
                    ),
                    onDismiss = { manageSession.value = false }, onRunAction = {}, hazeState = null,
                ) else if (paneControls.value) TerminalActionGroupDrawer(
                    "Manage panes", "Close manage panes",
                    actions = listOf(TerminalDrawerAction("Split right", ChromeIcon.SPLIT_RIGHT) {}),
                    onDismiss = { paneControls.value = false },
                    onRunAction = { open.value = false },
                    hazeState = null,
                ) else if (open.value) TerminalActionsDrawer(
                    title = "nvim",
                    subtitle = "Work · Shipyard",
                    status = "Viewing terminal",
                    dimensions = 74 to 45,
                    controlled = false,
                    ownership = {},
                    quickActions = listOf(
                        TerminalDrawerAction("Paste", ChromeIcon.PASTE, enabled = false) {},
                        TerminalDrawerAction("Image", ChromeIcon.IMAGE, enabled = false) {},
                        TerminalDrawerAction("Attach file", ChromeIcon.FILE, enabled = false) {},
                        TerminalDrawerAction("Copy viewport", ChromeIcon.COPY) {},
                        TerminalDrawerAction("Light theme", ChromeIcon.SUN) {},
                    ),
                    actions = listOf(
                        TerminalDrawerAction("Settings", ChromeIcon.SETTINGS, opensDrawer = true) {},
                        TerminalDrawerAction("Port forwarding", ChromeIcon.PORT_FORWARD, opensDrawer = true) {},
                        TerminalDrawerAction("Remote hosts", ChromeIcon.SERVER, opensDrawer = true) {},
                    ),
                    onManageSession = { manageSession.value = true },
                    onManagePanes = { paneControls.value = true },
                    onClosePane = { events += "close pane" },
                    onDismiss = { open.value = false; events += "dismiss" },
                )
            }
        }

        ui.onNodeWithText("nvim").assertIsDisplayed()
        val status = ui.onNodeWithText("Viewing terminal").assertIsDisplayed().fetchSemanticsNode().layoutInfo.coordinates
        val dimensions = ui.onNodeWithText("74 × 45").assertIsDisplayed().fetchSemanticsNode().layoutInfo.coordinates
        assertEquals(status.positionInRoot().y + status[FirstBaseline],
            dimensions.positionInRoot().y + dimensions[FirstBaseline], 1f)
        assertTrue(status.positionInRoot().x + status.size.width <= dimensions.positionInRoot().x)
        ui.onNodeWithText("Paste").assertIsNotEnabled()
        ui.onNodeWithText("Attach file").assertIsDisplayed().assertIsNotEnabled()
        val theme = ui.onNodeWithText("Light theme").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val copy = ui.onNodeWithText("Copy viewport").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(theme.left >= copy.right)
        ui.onNodeWithText("Close pane").performScrollTo().assertIsDisplayed()
        ui.onNodeWithContentDescription("Close terminal menu").assertIsDisplayed()
        val rows=listOf("Settings","Port forwarding","Remote hosts","Manage session","Manage panes","Close pane")
        for(label in rows) ui.onNodeWithText(label).assertExists()
        for((upper,lower) in rows.zipWithNext()) {
            val first=ui.onNodeWithText(upper).fetchSemanticsNode().layoutInfo.coordinates.positionInRoot().y
            val second=ui.onNodeWithText(lower).fetchSemanticsNode().layoutInfo.coordinates.positionInRoot().y
            assertTrue("$upper should precede $lower",first<second)
        }
        ui.onNodeWithText("Rename session").assertDoesNotExist()
        ui.onNodeWithText("Manage session").performScrollTo().performClick()
        for(label in listOf("New session", "Rename session", "Refresh sessions", "Close session")) {
            ui.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
        ui.onNodeWithContentDescription("Close manage session").performClick()
        ui.onNodeWithText("Manage panes").performScrollTo().performClick()
        ui.onNodeWithText("Split right").assertIsDisplayed()
        ui.onNodeWithContentDescription("Close manage panes").performClick()
        ui.onNodeWithText("Close pane").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Close pane").performClick()
        ui.runOnIdle { assertEquals(listOf("dismiss", "close pane"), events) }
    }
}
