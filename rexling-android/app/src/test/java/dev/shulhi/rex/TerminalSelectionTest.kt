package dev.shulhi.rex

import org.junit.Assert.*
import org.junit.Test

class TerminalSelectionTest {
    private val frame=TerminalScreen(12,2,null,null,-1,0,listOf(
        TerminalCell(0,0,"h",-1,0,0,1),TerminalCell(1,0,"i",-1,0,0,1),TerminalCell(3,0,"🦖",-1,0,0,2),TerminalCell(4,0,"",-1,0,0,0),
        TerminalCell(0,1,"o",-1,0,0,1),TerminalCell(1,1,"k",-1,0,0,1)))
    @Test fun wordSelectionKeepsWideGlyphsWhole() {
        val selection=TerminalSelection(frame,4,0);selection.word()
        assertEquals("🦖",selection.text());assertEquals(3,selection.first.column);assertEquals(5,selection.endColumn(selection.last))
    }
    @Test fun reversedMultilineSelectionPreservesSpacesAndLineBreaks() {
        val selection=TerminalSelection(frame,1,1);selection.move(0,0)
        assertEquals("hi 🦖\nok",selection.text())
    }
    @Test fun selectAllIncludesSparseCellsWithoutCopyingWideSpacers() {
        val selection=TerminalSelection(frame,0,0);selection.all()
        assertEquals("hi 🦖\nok",selection.text())
    }
    @Test fun eitherHandleCanCrossTheOtherAndBoundsAreClamped() {
        val selection=TerminalSelection(frame,0,0);selection.word();assertEquals("hi",selection.text())
        selection.move(1,1,true);assertEquals("i 🦖\nok",selection.text())
        selection.move(-50,-50,true);selection.move(100,100);assertEquals("hi 🦖\nok",selection.text())
    }
    private fun scrolledFrame(offset: Long,rows: Int=3,total: Long=10): TerminalScreen {
        val lines=List(rows) {r->
            val label="line-${offset+r}"
            label.mapIndexed {x,c->TerminalCell(x,r,c.toString(),-1,0,0,1)}
        }
        return TerminalScreen(12,rows,null,null,-1,0,lines.flatten(),TerminalScroll(total,offset,rows.toLong()),lines)
    }
    @Test fun scrollingUpDuringSelectionExtendsPastTopOfViewport() {
        val selection=TerminalSelection(scrolledFrame(offset=5),0,1)
        selection.word()
        assertEquals("line-6",selection.text())
        assertTrue(selection.updateFrame(scrolledFrame(offset=4)))
        selection.move(0,0,moveAnchor=true)
        assertTrue(selection.updateFrame(scrolledFrame(offset=2)))
        selection.move(0,0,moveAnchor=true)
        assertEquals("line-2\nline-3\nline-4\nline-5\nline-6",selection.text())
        assertEquals(0,selection.viewportRow(selection.first))
        assertEquals(4,selection.viewportRow(selection.last))
    }
    @Test fun scrollingDownDuringSelectionExtendsPastBottomOfViewport() {
        val selection=TerminalSelection(scrolledFrame(offset=1),0,0)
        selection.word()
        assertTrue(selection.updateFrame(scrolledFrame(offset=3)))
        selection.move(5,2)
        assertTrue(selection.updateFrame(scrolledFrame(offset=5)))
        selection.move(5,2)
        assertEquals("line-1\nline-2\nline-3\nline-4\nline-5\nline-6\nline-7",selection.text())
        assertEquals(-4,selection.viewportRow(selection.first))
        assertEquals(2,selection.viewportRow(selection.last))
    }
    @Test fun updateFrameIgnoresSameOffsetOrResizedFrames() {
        val initial=scrolledFrame(offset=5)
        val selection=TerminalSelection(initial,0,0)
        selection.word()
        assertFalse(selection.updateFrame(initial.copy(lines=List(3) {emptyList()},cells=emptyList())))
        assertFalse(selection.updateFrame(scrolledFrame(offset=4,rows=4)))
        assertEquals("line-5",selection.text())
    }
    private fun appFrame(start: Int): TerminalScreen {
        val texts=listOf("HEADER")+(0 until 5).map {"body-${start+it}"}+listOf("FOOTER")
        val lines=texts.mapIndexed {r,label->label.mapIndexed {x,c->TerminalCell(x,r,c.toString(),-1,0,0,1)}}
        return TerminalScreen(12,lines.size,null,null,-1,0,lines.flatten(),TerminalScroll(lines.size.toLong(),0,lines.size.toLong()),lines,inputFlags=3)
    }
    @Test fun applicationScrollUpAndDownTracksContentBetweenFixedHeaderAndFooter() {
        val selection=TerminalSelection(appFrame(start=10),0,3)
        selection.word()
        assertEquals("body-12",selection.text())
        assertTrue(selection.updateApplicationFrame(appFrame(start=8),-1))
        selection.move(0,1,moveAnchor=true)
        assertEquals("body-8\nbody-9\nbody-10\nbody-11\nbody-12",selection.text())
        assertEquals(5,selection.viewportRow(selection.last))
        assertFalse(selection.updateApplicationFrame(appFrame(start=8),-1))
        assertTrue(selection.updateApplicationFrame(appFrame(start=11),1))
        selection.move(6,5)
        assertEquals("body-8\nbody-9\nbody-10\nbody-11\nbody-12\nbody-13\nbody-14\nbody-15",selection.text())
    }
}
