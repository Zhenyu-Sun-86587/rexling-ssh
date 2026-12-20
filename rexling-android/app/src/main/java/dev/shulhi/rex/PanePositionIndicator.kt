package dev.shulhi.rex

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

internal data class PaneIndicatorMark(val width: Float,val active: Float)

internal enum class PaneIndicatorStyle(val title: String) {
    DOTS("Dots"), PROGRAM_ICONS("Program icons")
}

private fun paneIndicatorWindowStart(page: Int,count: Int,visible: Int): Int =
    (page-visible/2).coerceIn(0,count-visible)

/** Expanding capsules share one constant amount of active width, including wraparound. */
internal fun paneIndicatorMarks(index: Int,count: Int,offset: Float): List<PaneIndicatorMark> {
    if(count<=0) return emptyList()
    val visible=minOf(count,7)
    fun slot(page: Int)=page-paneIndicatorWindowStart(page,count,visible)
    val from=Math.floorMod(index,count)
    val step=if(offset>0f) 1 else if(offset<0f) -1 else 0
    val target=Math.floorMod(from+step,count)
    val start=slot(from);val end=slot(target)
    val progress=abs(offset).coerceIn(0f,1f)
    return List(visible) {i->
        val weight=if(start==end && i==start) 1f else if(i==start) 1f-progress else if(i==end) progress else 0f
        PaneIndicatorMark(5f+10f*weight,weight)
    }
}

@Composable internal fun ProgramPanePositionIndicator(
    index: Int,blocks: List<BlockItem>,programs: Map<String,ProgramIdentity>,haze: HazeState,
    modifier: Modifier=Modifier,offset: ()->Float,
) {
    val colors=MaterialTheme.colorScheme
    val selectionColor=if(LocalTerminalPalette.current.dark) Color.White.copy(alpha=.32f) else Color.Black.copy(alpha=.14f)
    val slotWidth=26.dp
    val slotHeight=18.dp
    val inset=3.dp
    BoxWithConstraints(modifier) {
        val visible=minOf(blocks.size,7,((maxWidth-inset*2)/slotWidth).toInt().coerceAtLeast(1))
        val first=paneIndicatorWindowStart(index,blocks.size,visible)
        val shown=first until first+visible
        Row(Modifier.clearAndSetSemantics {}
            .paneFrost(haze,CircleShape,tint=colors.surfaceVariant,opacity=.58f,blur=16.dp)
            .padding(horizontal=inset,vertical=2.dp)
            .drawBehind {
                val swipe=offset().coerceIn(-1f,1f)
                val next=Math.floorMod(index+if(swipe<0f) -1 else 1,blocks.size)
                val progress=if(next in shown) abs(swipe) else 0f
                fun slotBounds(page: Int): Rect {
                    val slot=if(layoutDirection==LayoutDirection.Ltr) page-first else shown.last-page
                    val width=size.width/visible
                    return Rect(slot*width,0f,(slot+1)*width,size.height)
                }
                fun drawSelection(bounds: Rect,weight: Float) {
                    drawRoundRect(selectionColor.copy(alpha=selectionColor.alpha*weight),bounds.topLeft,bounds.size,
                        CornerRadius(bounds.height/2f))
                }
                val start=slotBounds(index)
                when {
                    progress==0f -> drawSelection(start,1f)
                    progress==1f -> drawSelection(slotBounds(next),1f)
                    abs(next-index)==1 -> drawPaneSelectionFlow(start,slotBounds(next),progress,selectionColor)
                    else -> {
                        // Wrap without sweeping the selection across all intermediate panes.
                        drawSelection(start,1f-progress)
                        drawSelection(slotBounds(next),progress)
                    }
                }
            }) {
            for(page in shown) {
                Box(Modifier.size(slotWidth,slotHeight),contentAlignment=Alignment.Center) {
                    ProgramIcon(programs[blocks[page].id] ?: ProgramIdentity.Terminal,
                        Modifier.size(14.dp),colors.onSurface)
                }
            }
        }
    }
}

private fun DrawScope.drawPaneSelectionFlow(start: Rect,end: Rect,progress: Float,color: Color) {
    fun lobe(slot: Rect,weight: Float): Rect {
        val scale=sqrt(weight)
        val halfWidth=slot.width*scale/2f
        val halfHeight=slot.height*scale/2f
        return Rect(slot.center.x-halfWidth,slot.center.y-halfHeight,slot.center.x+halfWidth,slot.center.y+halfHeight)
    }
    val departing=lobe(start,1f-progress)
    val arriving=lobe(end,progress)
    val (left,right)=if(departing.center.x<arriving.center.x) departing to arriving else arriving to departing
    val x1=left.center.x
    val x2=right.center.x
    val mid=(x1+x2)/2f
    val y=left.center.y
    val strength=sin(Math.PI*progress).toFloat()
    val neck=minOf(left.height,right.height)*.22f*strength
    val leftShoulder=left.height*.44f*strength
    val rightShoulder=right.height*.44f*strength
    val path=Path().apply {
        addRoundRect(RoundRect(left,CornerRadius(left.height/2f)),Path.Direction.Clockwise)
        addRoundRect(RoundRect(right,CornerRadius(right.height/2f)),Path.Direction.Clockwise)
        moveTo(x1,y-leftShoulder)
        cubicTo(mid,y-leftShoulder,mid,y-neck,mid,y-neck)
        cubicTo(mid,y-neck,mid,y-rightShoulder,x2,y-rightShoulder)
        lineTo(x2,y+rightShoulder)
        cubicTo(mid,y+rightShoulder,mid,y+neck,mid,y+neck)
        cubicTo(mid,y+neck,mid,y+leftShoulder,x1,y+leftShoulder)
        close()
    }
    drawPath(path,color)
}

private val paneIndicatorMarkHeight=5.dp
internal val paneIndicatorStripHeight=28.dp
internal val paneIndicatorBottomInset=(paneIndicatorStripHeight-paneIndicatorMarkHeight)/2

/** Progress is read in the draw phase; terminal views do not remeasure for the indicator. */
@Composable internal fun PanePositionIndicator(index: Int,count: Int,offset: ()->Float,modifier: Modifier=Modifier) {
    val active=MaterialTheme.colorScheme.primary
    val inactive=MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha=.35f)
    val visible=minOf(count.coerceAtLeast(0),7)
    val trackWidth=if(visible==0) 0f else visible*5f+(visible-1)*4f+10f
    Canvas(modifier.width(trackWidth.dp).height(14.dp)) {
        val marks=paneIndicatorMarks(index,count,offset())
        val scale=1.dp.toPx();val h=paneIndicatorMarkHeight.toPx();val y=(size.height-h)/2f
        var x=0f
        val edges=ArrayList<Pair<Float,Float>>(marks.size)
        for(mark in marks) {
            val width=mark.width*scale
            edges.add(x to x+width)
            drawRoundRect(lerp(inactive,active,mark.active),Offset(x,y),Size(width,h),CornerRadius(h/2f))
            x+=width+4.dp.toPx()
        }
        // A light neck joins neighboring capsules midway through the transfer.
        // At the loop boundary the two end capsules exchange width without a
        // bridge across the intervening inactive dots.
        val moving=marks.indices.filter {marks[it].active>0f}
        if(moving.size==2 && moving[1]==moving[0]+1) {
            val strength=sin(Math.PI*marks[moving[1]].active).toFloat().coerceAtLeast(0f)
            val left=edges[moving[0]].second-.5f*scale
            val right=edges[moving[1]].first+.5f*scale
            val middle=(left+right)/2f;val cy=size.height/2f;val neck=h*.32f*strength
            val path=Path().apply {
                moveTo(left,cy-neck)
                cubicTo(middle,cy-neck*.2f,middle,cy-neck*.2f,right,cy-neck)
                lineTo(right,cy+neck)
                cubicTo(middle,cy+neck*.2f,middle,cy+neck*.2f,left,cy+neck)
                close()
            }
            drawPath(path,active.copy(alpha=.6f*strength))
        }
    }
}
