package dev.shulhi.rex

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SidebarWorkspaceTest {
    @get:Rule val ui=createComposeRule()

    @Test fun drawerCardsTheWorkspaceWithoutChangingTheTerminalLayout() {
        val expanded=mutableStateOf(false)
        var terminalSize=IntSize.Zero
        ui.setContent {
            RexTheme(false,ThemeCatalog.defaults[1]) {
                SidebarWorkspace(TabBarPosition.LEFT,expanded.value,{expanded.value=false},
                    drawer={Box(Modifier.fillMaxSize().testTag("Expanded rail"))}) {
                    Box(Modifier.fillMaxSize().testTag("Workspace").onSizeChanged {terminalSize=it})
                }
            }
        }
        val workspace=ui.onNodeWithTag("Workspace")
        val size=ui.runOnIdle {terminalSize}
        val full=workspace.fetchSemanticsNode().boundsInRoot
        ui.runOnIdle {expanded.value=true}

        val drawer=ui.onNodeWithTag("Expanded rail")
        val card=workspace.fetchSemanticsNode().boundsInRoot
        assertTrue(card.left>full.left)
        assertTrue(card.height<full.height)
        assertEquals(size,ui.runOnIdle {terminalSize})

        drawer.performTouchInput {click(center)}
        assertTrue(ui.runOnIdle {expanded.value})
        ui.onNodeWithContentDescription("Dismiss sidebar").performTouchInput {click(Offset(width*.95f,height*.5f))}
        drawer.assertDoesNotExist()
        assertEquals(full,workspace.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun sidebarGlassShowsLiveWorkspaceColorDuringAndAfterOpening() {
        val expanded=mutableStateOf(false)
        val color=mutableStateOf(Color.Green)
        ui.setContent {
            RexTheme(false,ThemeCatalog.defaults[1]) {
                Box(Modifier.fillMaxSize().testTag("Sidebar host")) {
                    SidebarWorkspace(TabBarPosition.LEFT,expanded.value,{expanded.value=false},
                        drawer={Box(Modifier.fillMaxSize().testTag("Expanded rail"))}) {
                        Box(Modifier.fillMaxSize().background(color.value))
                    }
                }
            }
        }
        ui.mainClock.autoAdvance=false
        ui.runOnIdle {expanded.value=true}
        ui.mainClock.advanceTimeBy(210)
        val drawer=ui.onNodeWithTag("Expanded rail")
        val host=ui.onNodeWithTag("Sidebar host")
        val bounds=drawer.fetchSemanticsNode().boundsInRoot
        val root=host.fetchSemanticsNode().boundsInRoot
        val x=(bounds.left-root.left+bounds.width*.65f).toInt()
        val y=(bounds.center.y-root.top).toInt()
        fun backdropColor()=host.captureToImage().toPixelMap()[x,y]
        val green=backdropColor()
        assertTrue("Glass should show the green workspace during the slide: $green",
            green.green>maxOf(green.red,green.blue)+.04f)
        ui.mainClock.autoAdvance=true
        assertTrue(drawer.fetchSemanticsNode().boundsInRoot.right>bounds.right)
        ui.runOnIdle {color.value=Color.Magenta}
        val magenta=backdropColor()
        assertTrue("Glass should show the live workspace: $green to $magenta",
            green.green-magenta.green>.04f && magenta.red-green.red>.04f)
    }

    @Test fun activeTabTintStaysStableWhenWorkspaceBackdropChanges() {
        val workspaceColor=mutableStateOf(Color.Gray)
        ui.setContent {
            RexTheme(true,ThemeCatalog.defaults[0]) {
                val workspaceHaze=remember {HazeState()}
                SidebarWorkspace(TabBarPosition.LEFT,true,{},drawer={width->
                    TerminalTabRail(listOf(WindowItem("tab","fish",listOf(BlockItem("pane","fish")))),
                        "tab",true,{}, {emptyList()}, {0},TabBarPosition.LEFT,TabRailStyle.TITLES,
                        drawerWidth=width,hazeState=workspaceHaze) {}
                }) {
                    Box(Modifier.fillMaxSize().hazeSource(workspaceHaze).background(workspaceColor.value))
                }
            }
        }
        val tab=ui.onNodeWithContentDescription("Tab fish,",substring=true)
        fun highlightColor(): Color {
            val pixels=tab.captureToImage().toPixelMap()
            return pixels[(pixels.width*.8f).toInt(),pixels.height/2]
        }
        val grayBackdrop=highlightColor()
        ui.runOnIdle {workspaceColor.value=Color.Black}
        val darkBackdrop=highlightColor()
        assertTrue("Active tab tint changed with the workspace: $grayBackdrop to $darkBackdrop",
            kotlin.math.abs(grayBackdrop.red-darkBackdrop.red)<.02f &&
            kotlin.math.abs(grayBackdrop.green-darkBackdrop.green)<.02f &&
            kotlin.math.abs(grayBackdrop.blue-darkBackdrop.blue)<.02f)
    }

    @Test fun darkSessionHeaderUsesTheThemeForegroundAndOpensSessions() {
        var opened=0
        var foreground=Color.Unspecified
        ui.setContent {
            RexTheme(true,ThemeCatalog.defaults[0]) {
                foreground=MaterialTheme.colorScheme.onSurface
                SidebarWorkspace(TabBarPosition.LEFT,true,{},drawer={width->
                    TerminalTabRail(listOf(WindowItem("tab","fish",listOf(BlockItem("pane","fish")))),
                        "tab",true,{}, {emptyList()}, {0},TabBarPosition.LEFT,TabRailStyle.TITLES,
                        drawerWidth=width,drawerHeader={
                            SidebarSessionHeader(ServerProfile("server","Shipyard","https://example.com"),"Work") {opened++}
                        }) {}
                }) {}
            }
        }
        val header=ui.onNodeWithText("Work")
        val tab=ui.onNodeWithText("fish")
        val footer=ui.onNodeWithContentDescription("Close sidebar")
        val headerBounds=header.fetchSemanticsNode().boundsInRoot
        val tabBounds=tab.fetchSemanticsNode().boundsInRoot
        val footerBounds=footer.fetchSemanticsNode().boundsInRoot
        assertTrue(footerBounds.top-tabBounds.bottom<tabBounds.top-headerBounds.bottom)

        val layouts=mutableListOf<TextLayoutResult>()
        ui.onNodeWithText("Work",useUnmergedTree=true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) {assertTrue(it(layouts))}
        assertEquals(foreground,layouts.single().layoutInput.style.color)
        assertEquals(FontWeight.Normal,layouts.single().layoutInput.style.fontWeight)
        header.performClick()
        assertEquals(1,ui.runOnIdle {opened})
    }

    @Test fun wideSidebarDragResizesTheRailAndSavesItsWidth() {
        val preferred=mutableIntStateOf(200)
        ui.setContent {
            RexTheme(false,ThemeCatalog.defaults[1]) {
                TerminalTabRail(listOf(WindowItem("tab","fish",listOf(BlockItem("pane","fish")))),
                    "tab",true,{}, {emptyList()}, {0},TabBarPosition.LEFT,TabRailStyle.TITLES,
                    windowWidthDp=900,wideWidth=preferred.intValue,onWideWidth={preferred.intValue=it}) {}
            }
        }
        val tabs=ui.onNodeWithContentDescription("Tabs")
        val before=tabs.fetchSemanticsNode().boundsInRoot.width
        ui.onNodeWithContentDescription("Resize sidebar").performTouchInput {
            swipe(center,center+Offset(130f,0f),durationMillis=400)
        }
        assertTrue(ui.runOnIdle {preferred.intValue>200})
        assertTrue(tabs.fetchSemanticsNode().boundsInRoot.width>before)
    }
}
