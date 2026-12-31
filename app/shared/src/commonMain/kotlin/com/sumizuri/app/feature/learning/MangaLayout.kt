package com.sumizuri.app.feature.learning

import androidx.compose.ui.geometry.Rect
import com.sumizuri.app.data.learning.Bubble
import com.sumizuri.app.data.learning.LineFrame
import com.sumizuri.app.feature.reader.lookup.WordPick
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Manga OCR transcribes a complete text block in one pass. Retain that string
// for lookup across columns, but locate clearly separated columns in the crop.
internal fun mangaLayout(rect: Rect, text: String, pixels: IntArray, width: Int, height: Int): Bubble {
    val vertical = height > width || (height * 2 >= width && text.any(WordPick::isCjk))
    val block = Bubble(rect.left, rect.top, rect.right, rect.bottom, text, vertical)
    if (!vertical || text.length < 4 || text.none(WordPick::isCjk)) return block
    val pitch = sqrt(width.toFloat() * height / text.length)
    if (width < pitch * 1.6f) return block
    val spans = mutableListOf<IntRange>()
    var last = -1
    var start = -1
    val upper = IntArray(width) { height }
    val lower = IntArray(width) { -1 }
    for (x in 0 until width) {
        for (y in 0 until height) {
            if ((pixels[y * width + x] ushr 8 and 255) < 145) {
                upper[x] = min(upper[x], y)
                lower[x] = y
            }
        }
        if (lower[x] < 0) continue
        if (last >= 0 && x - last - 1 >= max(2f, pitch * 0.15f)) {
            spans.add(start..last)
            start = x
        }
        if (start < 0) start = x
        last = x
    }
    if (last >= 0) spans.add(start..last)
    if (spans.size !in 2..min(12, text.length)) return block
    val columns = spans.asReversed().map { span ->
        val w = span.last + 1 - span.first
        if (w < pitch * 0.42f || w > pitch * 1.5f) return block
        val top = span.minOf { upper[it] }
        val bottom = span.maxOf { lower[it] } + 1
        if (bottom - top < 0.5f * pitch) return block
        LineFrame(
            span.first.toFloat() / width,
            top.toFloat() / height,
            (span.last + 1f) / width,
            bottom.toFloat() / height,
        )
    }
    val total = columns.sumOf { (it.bottom - it.top).toDouble() }
    // Pairs like !! often occupy one cell. Avoid putting the first
    // character of the next sentence at the foot of the previous column.
    val stops = "。！？!?…」』"
    var covered = 0.0
    var offset = 0
    val lengths = columns.mapIndexed { i, column ->
        covered += column.bottom - column.top
        val expected = (covered * text.length / total).roundToInt()
        val last = text.length - (columns.lastIndex - i)
        if (expected !in offset + 1..last) return block
        val end = if (i == columns.lastIndex) {
            text.length
        } else {
            (max(offset + 1, expected - 1)..min(last, expected + 1))
                .filter { text[it - 1] in stops && text[it] !in stops }
                .minByOrNull { kotlin.math.abs(it - expected) } ?: expected
        }
        val length = end - offset
        offset = end
        length
    }
    return block.copy(lineLengths = lengths, frames = columns)
}
