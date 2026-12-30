package com.sumizuri.app.feature.learning

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.sumizuri.app.data.learning.Bubble
import com.sumizuri.app.feature.reader.lookup.WordPick

internal data class WordMark(val page: String, val block: Bubble, val start: Int, val end: Int, val above: Boolean)

// OCR often gives only the enclosing rectangle. Preserve line breaks when available,
// then divide each line into character cells, with vertical columns read right to left.
internal class WordOverlay(val block: Bubble) {
    private val lines = block.lineLengths.takeIf {
        it.isNotEmpty() && it.all { length -> length > 0 } &&
            it.sum() + (if (block.vertical) 0 else it.size - 1) == block.text.length
    } ?: listOf(block.text.length)
    private val offsets = lines.runningFold(0) { offset, length -> offset + length + if (block.vertical) 0 else 1 }

    fun letter(box: Rect, point: Offset): Int? {
        val x = (point.x - box.left) / box.width
        val y = (point.y - box.top) / box.height
        val line = (((if (block.vertical) 1f - x else y) * lines.size).toInt()).coerceIn(lines.indices)
        val cell = ((if (block.vertical) y else x) * lines[line]).toInt().coerceIn(0, lines[line] - 1)
        val at = offsets[line] + cell
        return listOf(at, at - 1, at + 1).firstOrNull {
            it in offsets[line] until offsets[line] + lines[line] && block.text[it].isLetter()
        }
    }

    fun boxes(box: Rect, start: Int, end: Int): List<Rect> = lines.indices.mapNotNull { i ->
        val count = lines[i]
        val from = (start - offsets[i]).coerceIn(0, count) / count.toFloat()
        val to = (end - offsets[i]).coerceIn(0, count) / count.toFloat()
        if (from >= to) return@mapNotNull null
        val a = i.toFloat() / lines.size
        val b = (i + 1f) / lines.size
        val cell = if (block.vertical) Rect(1f - b, from, 1f - a, to) else Rect(from, a, to, b)
        cell.inPicture(box)
    }
}

internal fun wordStart(text: String, at: Int): Int {
    if (WordPick.isCjk(text[at])) return at
    val word = WordPick.at(text, at) ?: return at
    return text.lastIndexOf(word, at).takeIf { it >= 0 && at < it + word.length } ?: at
}
