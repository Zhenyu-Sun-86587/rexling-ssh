package dev.shulhi.rex

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.first

@Composable
internal fun rememberTerminalTabFade(session: String,tab: String,frameReady: ()->Boolean): State<Float> {
    var previousTab by remember(session) {mutableStateOf(tab)}
    val progress=remember(session,tab) {
        Animatable(if(previousTab.isNotEmpty() && tab.isNotEmpty() && tab!=previousTab) 0f else 1f)
    }
    val ready by rememberUpdatedState(frameReady)
    LaunchedEffect(progress) {
        previousTab=tab
        if(progress.value<1f) {
            snapshotFlow {ready()}.first {it}
            progress.animateTo(1f,tween(110,easing=LinearOutSlowInEasing))
        }
    }
    return progress.asState()
}

internal fun Modifier.terminalTabFade(
    background: Color,progress: State<Float>,frameReady: ()->Boolean,
): Modifier = drawWithContent {
    drawContent()
    // Draw the first ready frame already tinted, and leave the loading message readable.
    val amount=(1f-progress.value)*.44f
    if(amount>0f && frameReady()) drawRect(background.copy(alpha=amount))
}
