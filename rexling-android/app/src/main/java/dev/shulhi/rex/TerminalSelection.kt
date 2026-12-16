package dev.shulhi.rex

/** A scrollback-aware terminal selection. Coordinates are terminal cells, never UTF-16 offsets. */
class TerminalSelection(frame: TerminalScreen, column: Int, row: Int) {
    data class Point(val column: Int,val line: Long): Comparable<Point> {
        override fun compareTo(other: Point): Int = compareValuesBy(this,other,Point::line,Point::column)
    }
    var frame: TerminalScreen=frame;private set
    private var virtualOffset: Long=frame.scroll.offset
    private val captured=HashMap<Long,List<TerminalCell>>()
    init {capture(frame)}
    var anchor=point(column,row);private set
    var extent=anchor;private set
    val first: Point get()=minOf(anchor,extent)
    val last: Point get()=maxOf(anchor,extent)
    val baseLine: Long get()=virtualOffset
    fun viewportRow(point: Point): Int = (point.line-virtualOffset).toInt()
    private fun capture(screen: TerminalScreen) {
        val offset=virtualOffset
        for(r in 0 until screen.rows) captured.putIfAbsent(offset+r,screen.lines[r])
        for(i in screen.above.indices) {
            val line=offset-(screen.above.size-i)
            if(line>=0L) captured.putIfAbsent(line,screen.above[i])
        }
        for(i in screen.below.indices) captured.putIfAbsent(offset+screen.rows+i,screen.below[i])
    }
    fun updateFrame(next: TerminalScreen): Boolean {
        if(next.columns!=frame.columns || next.rows!=frame.rows || next.scroll.offset==frame.scroll.offset) return false
        frame=next
        virtualOffset=next.scroll.offset
        capture(next)
        return true
    }
    /**
     * Tracks an application-scrolled frame (e.g. alternate screen TUIs where scroll.offset stays 0)
     * by detecting the row shift of the scrollable interior band and capturing newly revealed lines.
     */
    fun updateApplicationFrame(next: TerminalScreen,direction: Int): Boolean {
        if(direction==0 || next.columns!=frame.columns || next.rows!=frame.rows) return false
        val rows=next.rows
        if(rows<3) return false
        val oldText=Array(rows) {rowText(frame.lines[it])}
        val newText=Array(rows) {rowText(next.lines[it])}
        var fixedTop=0
        while(fixedTop<rows && oldText[fixedTop]==newText[fixedTop]) fixedTop++
        if(fixedTop>=rows) return false
        var fixedBottom=rows-1
        while(fixedBottom>fixedTop && oldText[fixedBottom]==newText[fixedBottom]) fixedBottom--
        val bandSize=fixedBottom-fixedTop+1
        if(bandSize<2) return false
        var bestShift=0;var bestNonBlank=0;var bestTotal=0
        for(s in 1 until bandSize) {
            var nonBlank=0;var total=0
            val overlap=bandSize-s
            if(direction<0) {
                for(y in (fixedTop+s)..fixedBottom) {
                    if(newText[y]==oldText[y-s]) {
                        total++
                        if(newText[y].isNotEmpty()) nonBlank++
                    }
                }
            } else {
                for(y in fixedTop..(fixedBottom-s)) {
                    if(newText[y]==oldText[y+s]) {
                        total++
                        if(newText[y].isNotEmpty()) nonBlank++
                    }
                }
            }
            if(nonBlank>0 && total>=maxOf(1,overlap/3) &&
                (nonBlank>bestNonBlank || (nonBlank==bestNonBlank && total>bestTotal))) {
                bestShift=s;bestNonBlank=nonBlank;bestTotal=total
            }
        }
        if(bestShift==0) return false
        val delta=if(direction<0) -bestShift else bestShift
        virtualOffset+=delta
        frame=next
        if(direction<0) {
            var firstMatch=fixedTop+bestShift
            while(firstMatch<=fixedBottom && (newText[firstMatch]!=oldText[firstMatch-bestShift] || newText[firstMatch].isEmpty())) firstMatch++
            val revealStart=(firstMatch-bestShift).coerceIn(fixedTop,fixedBottom)
            val revealEnd=minOf(fixedBottom,revealStart+bestShift-1)
            for(r in revealStart..revealEnd) captured[virtualOffset+r]=next.lines[r]
        } else {
            var lastMatch=fixedBottom-bestShift
            while(lastMatch>=fixedTop && (newText[lastMatch]!=oldText[lastMatch+bestShift] || newText[lastMatch].isEmpty())) lastMatch--
            val revealEnd=(lastMatch+bestShift).coerceIn(fixedTop,fixedBottom)
            val revealStart=maxOf(fixedTop,revealEnd-bestShift+1)
            for(r in revealStart..revealEnd) captured[virtualOffset+r]=next.lines[r]
        }
        return true
    }
    private fun rowText(cells: List<TerminalCell>): String {
        val sb=StringBuilder()
        for(c in cells) if(c.width>0) sb.append(c.text.ifEmpty {" "})
        return sb.toString().trimEnd()
    }
    private fun lineCells(line: Long): List<TerminalCell> =
        captured[line] ?: frame.lines.getOrNull((line-virtualOffset).toInt()).orEmpty()
    private fun cell(point: Point)=lineCells(point.line).firstOrNull {it.width>0 && point.column>=it.x && point.column<it.x+it.width}
    private fun point(column: Int,row: Int): Point {
        val p=Point(column.coerceIn(0,frame.columns-1),virtualOffset+row.coerceIn(0,frame.rows-1))
        return Point(cell(p)?.x ?: p.column,p.line)
    }
    fun word() {
        val origin=anchor
        val originRow=viewportRow(origin)
        fun whitespace(column: Int)=cell(point(column,originRow))?.text.orEmpty().ifEmpty {" "}.all(Char::isWhitespace)
        if(whitespace(origin.column)) return
        var left=origin.column;var right=origin.column
        while(left>0 && !whitespace(left-1)) left--
        while(right<frame.columns-1 && !whitespace(right+1)) right++
        anchor=point(left,originRow);extent=point(right,originRow)
    }
    fun move(column: Int,row: Int,moveAnchor: Boolean=false) {
        if(moveAnchor) anchor=point(column,row) else extent=point(column,row)
    }
    fun all() {anchor=Point(0,virtualOffset);extent=point(frame.columns-1,frame.rows-1)}
    fun endColumn(point: Point)=point.column+(cell(point)?.width ?: 1)
    fun text(): String = (first.line..last.line).joinToString("\n") {line->
        val start=if(line==first.line) first.column else 0
        val end=if(line==last.line) endColumn(last)-1 else frame.columns-1
        val result=StringBuilder();var column=start
        for(c in lineCells(line)) {
            if(c.width==0 || c.x+c.width<=start || c.x>end) continue
            if(c.x>column) result.append(" ".repeat(c.x-column))
            result.append(c.text.ifEmpty {" "});column=c.x+c.width
        }
        if(column<=end) result.append(" ".repeat(end-column+1))
        if(end>=frame.columns-1) result.toString().trimEnd() else result.toString()
    }.trimEnd('\n')
}
