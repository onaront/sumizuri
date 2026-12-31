package com.sumizuri.app.feature.learning

import androidx.compose.ui.geometry.Rect
import com.sumizuri.app.feature.reader.lookup.WordPick
import com.sumizuri.app.feature.reader.translate.page.points.PagePixels
import kotlin.math.abs
import kotlin.math.roundToInt

// Measure only the tapped line. A pair of upright punctuation marks can share
// one cell in vertical manga even when OCR returns several characters.
internal fun PagePixels.lineEdges(line: Rect, text: String, vertical: Boolean): FloatArray? {
    if (text.length !in 2..128 || text.none(WordPick::isCjk)) return null
    val left = line.left.roundToInt()
    val top = line.top.roundToInt()
    val w = line.right.roundToInt() - left
    val h = line.bottom.roundToInt() - top
    val size = if (vertical) h else w
    val across = if (vertical) w else h
    if (across !in 6..512 || size !in 12..4096 || w * h > 262144) return null
    if (left < 0 || top < 0 || left + w > width || top + h > height) return null
    val pixels = try {
        read(left, top, w, h)
    } catch (_: Exception) {
        // Some hardware-backed bitmaps cannot be read directly.
        return null
    }
    val margin = maxOf(1, across / 12)
    val blank = BooleanArray(size) { along ->
        var ink = 0
        for (cross in margin until across - margin) {
            val color = pixels[if (vertical) along * w + cross else cross * w + along]
            if ((color ushr 8 and 255) < 145 && (color ushr 24) > 128) ink++
        }
        ink <= across / 24
    }
    val gaps = mutableListOf<Float>()
    var start = 0
    for (i in blank.indices) {
        if (blank[i]) continue
        if (start > 0 && i - start >= maxOf(1, across / 24)) gaps.add((start + i) / 2f)
        start = i + 1
    }
    if (gaps.isEmpty()) return null

    // Score possible pitches by whitespace near predicted boundaries. This
    // avoids counting the space between the two strokes of こ as a new cell.
    val letters = text.indexOfLast { it.isLetterOrDigit() } + 1
    val minimum = if (vertical && letters < text.length) letters + 1 else text.length
    var best = Float.POSITIVE_INFINITY
    var edges: FloatArray? = null
    for (count in maxOf(minimum, text.length - 8)..text.length) {
        val pitch = size.toFloat() / count
        if (pitch < 5f || pitch / across !in 0.55f..1.8f) continue
        val candidate = FloatArray(text.length + 1) { it.toFloat() / count }
        var error = 0f
        var hits = 0
        for (i in 1 until count) {
            val target = i * pitch
            val gap = gaps.minBy { abs(it - target) }
            val distance = abs(gap - target) / pitch
            if (distance < 0.32f) {
                candidate[i] = gap / size
                hits++
            }
            error += minOf(distance, 0.4f)
        }
        if (hits * 2 < count - 1) continue
        val score = error / (count - 1) + 0.06f * abs(pitch / across - 1f)
        if (score >= best) continue
        best = score
        // Keep the original string offsets, including any compact punctuation.
        val last = candidate[count - 1]
        for (i in count..text.length) {
            candidate[i] = last + (1f - last) * (i - count + 1) / (text.length - count + 1)
        }
        edges = candidate
    }
    return edges
}
