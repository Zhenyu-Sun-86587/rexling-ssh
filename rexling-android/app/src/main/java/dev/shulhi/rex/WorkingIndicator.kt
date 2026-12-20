package dev.shulhi.rex

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.cos

internal const val MarkerWarpMs = 230

internal fun workingBarBrightness(phase: Float): Float = (.725-.275*cos(phase*2*PI)).toFloat()

/** Vertical markers fill upward; horizontal markers fill across the tab. */
internal fun DrawScope.drawTabMarker(color: Color,origin: Offset,size: Size,percent: Int?,brightness: Float,vertical: Boolean=false) {
    if(percent!=null) drawRoundRect(color.copy(alpha=.18f),origin,size,CornerRadius(size.minDimension/2f))
    val fraction=(percent ?: 100).coerceIn(0,100)/100f
    if(fraction==0f) return
    val fill=if(vertical) size.copy(height=size.height*fraction) else size.copy(width=size.width*fraction)
    val start=if(vertical) origin.copy(y=origin.y+size.height-fill.height) else origin
    drawRoundRect(color.copy(alpha=brightness),start,fill,CornerRadius(fill.minDimension/2f))
}


internal fun Density.tabMarkerBounds(
    size: Size,layoutDirection: LayoutDirection,vertical: Boolean,leading: Dp=5.dp,
): Rect {
    val thickness=3.dp.toPx()
    val inset=5.dp.toPx()
    val rtl=layoutDirection==LayoutDirection.Rtl
    if(vertical) {
        val start=leading.toPx()
        val x=if(rtl) size.width-start-thickness else start
        val height=22.dp.toPx()
        return Rect(Offset(x,(size.height-height)/2),Size(thickness,height))
    }
    val start=leading.toPx()
    val width=(size.width-start-inset).coerceAtLeast(0f)
    return Rect(Offset(if(rtl) inset else start,size.height-thickness-inset),Size(width,thickness))
}

@Composable internal fun rememberTabMarkerWarp(selected: String,session: String,vertical: Boolean): TabMarkerWarp {
    val warp=remember(session,vertical) {TabMarkerWarp(selected,vertical)}
    LaunchedEffect(warp,selected) {warp.select(selected)}
    return warp
}

/** Draw one shared marker while its leading and trailing edges travel between items. */
internal class TabMarkerWarp(initial: String,private val vertical: Boolean) {
    private val progress=Animatable(1f)
    private val anchors=mutableStateMapOf<String,Rect>()
    private var list: LayoutCoordinates?=null
    private var settled by mutableStateOf(initial)
    private var movingTo by mutableStateOf(initial)
    private var from by mutableStateOf<Rect?>(null)
    private var lastDrawn: Rect?=null

    fun stationary(selected: String)=settled==selected && from==null

    suspend fun select(selected: String) {
        if(stationary(selected)) return
        val start=lastDrawn
        if(start!=null && anchors[selected]!=null) {
            progress.snapTo(0f)
            from=start
            movingTo=selected
            progress.animateTo(1f,tween(MarkerWarpMs,easing=LinearEasing))
        }
        settled=selected
        from=null
    }

    fun item(id: String,density: Density,direction: LayoutDirection,leading: Dp=5.dp): Modifier =
        Modifier.onGloballyPositioned {item->
            val viewport=list?.takeIf {it.isAttached} ?: return@onGloballyPositioned
            val bounds=viewport.localBoundingBoxOf(item,clipBounds=false)
            val marker=density.tabMarkerBounds(bounds.size,direction,vertical,leading).translate(bounds.topLeft)
            if(marker.overlaps(Rect(Offset.Zero,Size(viewport.size.width.toFloat(),viewport.size.height.toFloat()))))
                anchors[id]=marker
            else anchors.remove(id)
        }

    fun forget(id: String) {anchors.remove(id)}

    fun overlay(selected: String,color: Color,percent: Int?): Modifier = Modifier.onPlaced {list=it}.drawWithContent {
        drawContent()
        val target=anchors[selected]
        if(stationary(selected)) {
            lastDrawn=target
        } else {
            val start=if(movingTo==selected) from else null
            val marker=when {
                start!=null && target!=null -> warpMarker(start,target,progress.value,vertical)
                else -> lastDrawn ?: target
            }
            if(marker!=null) {
                lastDrawn=marker
                clipRect {drawTabMarker(color,marker.topLeft,marker.size,percent,1f,vertical)}
            }
        }
    }
}

internal fun warpMarker(start: Rect,end: Rect,progress: Float,vertical: Boolean): Rect {
    val lead=FastOutSlowInEasing.transform((progress/.76f).coerceIn(0f,1f))
    val trail=FastOutSlowInEasing.transform(((progress-.20f)/.80f).coerceIn(0f,1f))
    val movingForward=if(vertical) end.center.y>=start.center.y else end.center.x>=start.center.x
    val near=if(movingForward) trail else lead
    val far=if(movingForward) lead else trail
    return if(vertical) Rect(
        lerp(start.left,end.left,progress),lerp(start.top,end.top,near),
        lerp(start.right,end.right,progress),lerp(start.bottom,end.bottom,far),
    ) else Rect(
        lerp(start.left,end.left,near),lerp(start.top,end.top,progress),
        lerp(start.right,end.right,far),lerp(start.bottom,end.bottom,progress),
    )
}
