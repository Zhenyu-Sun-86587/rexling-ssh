package dev.shulhi.rex

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PreferenceDrawerNavigationTest {
    @get:Rule val ui=createEmptyComposeRule()

    @Test fun backReturnsFromEachSettingsPageToItsParent() {
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithContentDescription("Terminal menu").performClick()
            ui.onNodeWithText("Settings").performScrollTo().performClick()
            ui.onNodeWithTag("Full settings page").assertIsDisplayed()
            ui.onNodeWithContentDescription("Drawer handle").assertDoesNotExist()
            ui.onNodeWithText("Settings").assertIsDisplayed()

            ui.onNodeWithText("Appearance").performScrollTo().performClick()
            ui.onNodeWithTag("Full settings page").assertIsDisplayed()
            ui.onNodeWithContentDescription("Close appearance").assertDoesNotExist()
            ui.onNodeWithText("Terminal font size").performScrollTo().assertIsDisplayed()
            ui.onNodeWithContentDescription("Increase font size").assertIsDisplayed()
            ui.onNodeWithText("App zoom").performScrollTo().assertIsDisplayed()
            ui.onNodeWithContentDescription("Increase app zoom").assertIsDisplayed()
            ui.onNodeWithText("Appearance").assertIsDisplayed()
            ui.onNodeWithText("Light theme").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Back to appearance").performClick()
            ui.onNodeWithText("Appearance").assertIsDisplayed()
            ui.onNodeWithContentDescription("Back").performClick()
            ui.onNodeWithContentDescription("Back to terminal").assertIsDisplayed()

            ui.onNodeWithText("Connections").performScrollTo().performClick()
            ui.onNodeWithText("Remote hosts").performScrollTo().performClick()
            ui.onNodeWithText("Remote hosts").assertIsDisplayed()
            ui.onNodeWithContentDescription("Back").performClick()
            ui.onNodeWithText("Manage port forwards").performScrollTo().performClick()
            ui.onNodeWithText("Port forwarding").assertIsDisplayed()
            ui.onNodeWithContentDescription("Back").performClick()
            ui.onNodeWithContentDescription("Back").performClick()

            ui.onNodeWithText("About Rexling").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Back").performClick()
            ui.onNodeWithContentDescription("Back to terminal").assertIsDisplayed()
            ui.onNodeWithText("About Rexling").assertIsDisplayed()

            ui.onNodeWithContentDescription("Back to terminal").performClick()
            ui.onNodeWithContentDescription("Close terminal menu").assertDoesNotExist()
            ui.onNodeWithContentDescription("Terminal menu").assertIsDisplayed()
        }
    }

    @Test fun wideSettingsKeepsNavigationVisibleWhileChangingSectionsAndOpeningSubpages() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario->
            var canBeWide=false
            scenario.onActivity {activity->
                val config=activity.resources.configuration
                canBeWide=maxOf(config.screenHeightDp,config.screenWidthDp)>=760
                if(canBeWide) activity.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            assumeTrue("This device can show the wide Settings layout",canBeWide)
            ui.waitUntil(8_000) {
                var wide=false
                scenario.onActivity {wide=it.resources.configuration.screenWidthDp>=760}
                wide
            }
            ui.onNodeWithContentDescription("Terminal menu").performClick()
            ui.onNodeWithText("Settings").performScrollTo().performClick()

            val navigation=ui.onNodeWithTag("Settings navigation").assertIsDisplayed()
            val detail=ui.onNodeWithTag("Settings detail").assertIsDisplayed()
            assertTrue(navigation.fetchSemanticsNode().boundsInRoot.right<detail.fetchSemanticsNode().boundsInRoot.left)
            val inNavigation=hasAnyAncestor(hasTestTag("Settings navigation"))
            ui.onNode(hasText("Appearance") and inNavigation).assertIsSelected()
            ui.onNodeWithText("Light theme").assertIsDisplayed()

            val keyboard=ui.onNode(hasText("Keyboard & shortcuts") and inNavigation)
            keyboard.performScrollTo().performClick().assertIsSelected()
            ui.onNodeWithText("Keyboard toolbar").performScrollTo().performClick()
            navigation.assertIsDisplayed()
            keyboard.assertIsSelected()
            ui.onNodeWithContentDescription("Back").performClick()
            ui.onNodeWithText("Keyboard toolbar").assertIsDisplayed()

            ui.onNodeWithContentDescription("Back to terminal").performClick()
            navigation.assertDoesNotExist()
            ui.onNodeWithContentDescription("Terminal menu").assertIsDisplayed()
        }
    }

}
