package com.sumizuri.app.feature.learning

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.sumizuri.app.data.learning.Bubble
import com.sumizuri.app.feature.reader.lookup.WordPick
import com.sumizuri.app.feature.reader.translate.page.points.PagePixels

internal data class WordMark(val page: String, val block: Bubble, val start: Int, val end: Int, val above: Boolean)

// Tap detection and painting use the same normalized boundaries, even after zooming.
internal class WordOverlay(val block: Bubble) {
    private val lines = block.lineLengths.takeIf {
        it.isNotEmpty() && it.all { length -> length > 0 } &&
            it.sum() + (if (block.vertical) 0 else it.size - 1) == block.text.length
    } ?: listOf(block.text.length)
    private val offsets = lines.runningFold(0) { offset, length -> offset + length + if (block.vertical) 0 else 1 }

    private val frames = block.frames.takeIf { it.size == lines.size }?.map {
        Rect(
            it.left,
            it.top,
            it.right,
            it.bottom,
        )
    }
    private val measured = mutableMapOf<Int, FloatArray?>()

    private fun lineBox(box: Rect, i: Int, from: Float, to: Float): Rect {
        frames?.get(i)?.let {
            val cell = if (block.vertical) Rect(0f, from, 1f, to) else Rect(from, 0f, to, 1f)
            return cell.inPicture(it.inPicture(box))
        }
        val a = i.toFloat() / lines.size
        val b = (i + 1f) / lines.size
        val cell = if (block.vertical) Rect(1f - b, from, 1f - a, to) else Rect(from, a, to, b)
        return cell.inPicture(box)
    }

    fun letter(box: Rect, point: Offset, pixels: PagePixels? = null): Int? {
        val x = (point.x - box.left) / box.width
        val y = (point.y - box.top) / box.height
        val line =
            frames?.indexOfFirst { it.contains(Offset(x, y)) }
                ?: (((if (block.vertical) 1f - x else y) * lines.size).toInt()).coerceIn(lines.indices)
        if (line < 0) return null
        if (pixels != null && line !in measured) {
            val image = Rect(0f, 0f, pixels.width.toFloat(), pixels.height.toFloat())
            val bounds = lineBox(block.bounds(image), line, 0f, 1f)
            val text = block.text.substring(offsets[line], offsets[line] + lines[line])
            measured[line] = pixels.lineEdges(bounds, text, block.vertical)
        }
        val bounds = lineBox(box, line, 0f, 1f)
        val position = if (block.vertical) {
            (point.y - bounds.top) / bounds.height
        } else {
            (point.x - bounds.left) /
                bounds.width
        }
        val index = measured[line]?.indexOfLast { it <= position } ?: (position * lines[line]).toInt()
        val cell = index.coerceIn(0, lines[line] - 1)
        val at = offsets[line] + cell
        return listOf(at, at - 1, at + 1).firstOrNull {
            it in offsets[line] until offsets[line] + lines[line] && block.text[it].isLetter()
        }
    }

    fun boxes(box: Rect, start: Int, end: Int): List<Rect> = lines.indices.mapNotNull { i ->
        val count = lines[i]
        fun edge(offset: Int): Float {
            val index = (offset - offsets[i]).coerceIn(0, count)
            return measured[i]?.get(index) ?: (index.toFloat() / count)
        }
        val from = edge(start)
        val to = edge(end)
        if (from >= to) return@mapNotNull null
        lineBox(box, i, from, to)
    }
}

internal fun wordStart(text: String, at: Int): Int {
    if (WordPick.isCjk(text[at])) return at
    val word = WordPick.at(text, at) ?: return at
    return text.lastIndexOf(word, at).takeIf { it >= 0 && at < it + word.length } ?: at
}
