package dev.shulhi.rex

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PreferenceDrawerNavigationTest {
    @get:Rule val ui=createEmptyComposeRule()

    @Test fun closingThemePagesAndOtherPreferencesReturnsToTheParentDrawer() {
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithContentDescription("Terminal menu").performClick()
            ui.onNodeWithContentDescription("Preferences").performClick()

            ui.onNodeWithText("Appearance").performScrollTo().performClick()
            ui.onNodeWithText("Light theme").performClick()
            ui.onNodeWithContentDescription("Close appearance").performClick()
            ui.onNodeWithText("Appearance").assertIsDisplayed()
            ui.onNodeWithContentDescription("Close appearance").performClick()
            ui.onNodeWithContentDescription("Close preferences").assertIsDisplayed()

            ui.onNodeWithText("About Rexling").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Close about").assertIsDisplayed()
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            ui.waitUntil(5_000) {ui.onNodeWithContentDescription("Close preferences").isDisplayed()}
            ui.onNodeWithText("About Rexling").assertIsDisplayed()

            ui.onNodeWithContentDescription("Close preferences").performClick()
            ui.onNodeWithContentDescription("Close terminal menu").assertDoesNotExist()
            ui.onNodeWithContentDescription("Terminal menu").assertIsDisplayed()
            ui.onNodeWithContentDescription("Terminal menu").performClick()
            ui.onNodeWithContentDescription("Preferences").performClick()
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            ui.waitUntil(5_000) {ui.onNodeWithContentDescription("Terminal menu").isDisplayed()}
            ui.onNodeWithContentDescription("Close terminal menu").assertDoesNotExist()
        }
    }
}
