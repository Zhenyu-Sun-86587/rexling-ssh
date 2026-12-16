package dev.shulhi.rex

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppZoomTest {
    @get:Rule val ui=createComposeRule()

    @Test fun appZoomFollowsWindowWidthAndLetsOtherProfilesBeEditedIndependently() {
        val levels=mutableStateMapOf<TabWidthClass,Int>()
        val width=mutableIntStateOf(555)
        val showPreferences=mutableStateOf(false)
        var unscaledRailWidth=0f
        ui.setContent {
            val systemConfiguration=LocalConfiguration.current
            val railWidth=with(LocalDensity.current) {tabRailWidth(TabRailStyle.ICONS).toPx()}
            SideEffect {unscaledRailWidth=railWidth}
            val windowWidth=width.intValue
            val configuration=remember(systemConfiguration,windowWidth) {
                Configuration(systemConfiguration).apply {screenWidthDp=windowWidth}
            }
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                WithAppZoom(levels) {
                    RexTheme(false,ThemeCatalog.defaults[1]) {
                        TerminalTabRail(listOf(WindowItem("tab","fish",listOf(BlockItem("pane","fish")))),
                            "tab",true,{}, {emptyList()}, {0},TabBarPosition.LEFT,TabRailStyle.ICONS,windowWidthDp=windowWidth) {}
                        if(showPreferences.value) PreferencesSheet({}, {}, {}, {}, {showPreferences.value=false},
                            tabWidth=currentTabWidth(),appZoomLevels=levels,onAppZoom={profile,percent->levels[profile]=percent})
                    }
                }
            }
        }
        val tabs=ui.onNodeWithContentDescription("Tabs")
        val originalWidth=tabs.fetchSemanticsNode().boundsInRoot.width
        assertEquals(unscaledRailWidth*1.05f,originalWidth,1f)

        ui.runOnIdle {showPreferences.value=true}
        val increase=ui.onNodeWithContentDescription("Increase app zoom")
        val originalButton=increase.fetchSemanticsNode().boundsInRoot.height
        repeat(4) {increase.performClick()}
        ui.onNodeWithText("120%").assertIsDisplayed()
        assertTrue(increase.fetchSemanticsNode().boundsInRoot.height>originalButton)
        ui.onNode(hasText("Wide") and hasAnyAncestor(hasTestTag("App zoom"))).performClick()
        ui.onNodeWithText("100%").assertIsDisplayed()
        repeat(2) {increase.performClick()}
        ui.onNodeWithText("110%").assertIsDisplayed()
        ui.onNodeWithContentDescription("Close preferences").performClick()
        assertEquals(originalWidth*1.2f,tabs.fetchSemanticsNode().boundsInRoot.width,2f)

        ui.runOnIdle {width.intValue=900}
        assertEquals(unscaledRailWidth*1.10f*1.10f,tabs.fetchSemanticsNode().boundsInRoot.width,2f)
        ui.runOnIdle {showPreferences.value=true}
        ui.onNodeWithText("This window uses Wide.").assertIsDisplayed()
        ui.onNodeWithText("110%").assertIsDisplayed()
        ui.onNodeWithText("Reset").performClick()
        ui.onNodeWithText("100%").assertIsDisplayed()
        ui.onNodeWithContentDescription("Close preferences").performClick()
        assertEquals(unscaledRailWidth*1.10f,tabs.fetchSemanticsNode().boundsInRoot.width,2f)

        ui.runOnIdle {width.intValue=350}
        assertEquals(originalWidth,tabs.fetchSemanticsNode().boundsInRoot.width,2f)
        ui.runOnIdle {width.intValue=555}
        assertEquals(originalWidth*1.2f,tabs.fetchSemanticsNode().boundsInRoot.width,2f)
    }
}
