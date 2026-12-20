package dev.shulhi.rex
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectionChromeTest {
    @get:Rule val ui=createComposeRule()
    @Test fun takeoverNoticeIsContextualAndDisappearsWhenTheOtherOwnerLeaves() {
        val other=mutableStateOf(true);var takes=0;var capture=false
        ui.setContent {MaterialTheme {OtherOwnerNotice("b",other.value,true,67 to 25,{takes++},onVisibleChange={capture=it})}}
        ui.mainClock.autoAdvance=false;ui.mainClock.advanceTimeBy(450)
        ui.onNodeWithText("Sized by another client · 67×25").assertIsDisplayed()
        ui.onNodeWithText("Take over").performClick();ui.runOnIdle {assertTrue(capture);assertEquals(1,takes);other.value=false}
        ui.mainClock.advanceTimeByFrame();ui.onNodeWithText("Take over").assertDoesNotExist();ui.runOnIdle {assertFalse(capture)}
    }
    @Test fun cancelledOwnershipNoticeDoesNotResurrectAfterItsDelay() {
        val other=mutableStateOf(true)
        ui.setContent {MaterialTheme {OtherOwnerNotice("b",other.value,true,67 to 25,{})}}
        ui.mainClock.autoAdvance=false;ui.mainClock.advanceTimeBy(100);ui.runOnIdle {other.value=false}
        ui.mainClock.advanceTimeBy(1000);ui.onNodeWithText("Take over").assertDoesNotExist()
    }
    @Test fun reconnectNoticeMakesPausedInputAndRetryExplicit() {
        val feedback=mutableStateOf(ConnectionFeedback(ConnectionNoticeKind.OFFLINE,"Your phone is offline."));var retries=0
        ui.setContent {MaterialTheme {ConnectionNotice(feedback.value,{retries++})}}
        ui.onNodeWithText("Waiting for network").assertIsDisplayed()
        ui.onNodeWithText("Retry").assertDoesNotExist()
        ui.runOnIdle {feedback.value=ConnectionFeedback(ConnectionNoticeKind.RECONNECTING)}
        ui.onNodeWithText("Reconnecting… · Input paused").assertIsDisplayed()
        ui.onNodeWithText("Retry").assertDoesNotExist()
        ui.runOnIdle {feedback.value=ConnectionFeedback(ConnectionNoticeKind.FAILED)}
        ui.onNodeWithText("Retry").performClick();ui.runOnIdle {assertEquals(1,retries)}
    }
}
