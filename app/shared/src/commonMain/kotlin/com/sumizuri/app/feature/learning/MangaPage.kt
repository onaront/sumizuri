package com.sumizuri.app.feature.learning

import androidx.compose.ui.geometry.Rect
import com.sumizuri.app.data.learning.Bubble
import com.sumizuri.app.data.translate.models.MangaRuntime
import com.sumizuri.app.feature.reader.translate.page.points.PagePixels
import com.sumizuri.app.feature.reader.translate.page.points.PageSlices
import com.sumizuri.app.feature.reader.translate.page.points.PixelRows
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.*

// The detector reports normalized center/size coordinates. Ignore its "bubble"
// class: only the two text classes contain crops suitable for recognition.
internal fun mangaRegions(logits: FloatArray, boxes: FloatArray): List<Rect> {
    require(logits.size % 3 == 0 && boxes.size == logits.size / 3 * 4)
    val candidates = (0 until logits.size / 3).mapNotNull { i ->
        val score = max(logits[3 * i + 1], logits[3 * i + 2])
        if (!score.isFinite() || score < -0.4054651f) return@mapNotNull null // sigmoid < 0.4
        val x = boxes[4 * i]
        val y = boxes[4 * i + 1]
        val w = boxes[4 * i + 2] / 2
        val h = boxes[4 * i + 3] / 2
        if (!x.isFinite() || !y.isFinite() || !w.isFinite() || !h.isFinite()) return@mapNotNull null
        val box = Rect(max(0f, x - w), max(0f, y - h), min(1f, x + w), min(1f, y + h))
        if (box.isEmpty) null else score to box
    }
    val kept = mutableListOf<Rect>()
    for ((_, box) in candidates.sortedByDescending { it.first }) {
        val area = box.width * box.height
        val duplicate = kept.any { old ->
            val both = old.intersect(box)
            val overlap = if (both.isEmpty) 0f else both.width * both.height
            overlap >= area * 0.8f || overlap > (area + old.width * old.height - overlap) / 2
        }
        if (!duplicate) kept.add(box)
    }
    return kept.sortedBy { it.top }
}

private class Weights(input: Int, output: Int, at: Int) {
    private val scale = input.toFloat() / output
    private val center = (at + 0.5f) * scale - 0.5f
    private val radius = max(1f, scale)
    val first = max(0, ceil(center - radius).toInt())
    val taps = FloatArray(min(input - 1, floor(center + radius).toInt()) - first + 1) {
        max(0f, 1f - abs(first + it - center) / radius)
    }
    init {
        val total = taps.sum()
        for (i in taps.indices) taps[i] /= total
    }
}

// Antialiased bilinear sampling, RGB channel planes, no letterboxing.
internal fun mangaInput(source: IntArray, width: Int, side: Int, gray: Boolean): FloatArray {
    val height = source.size / width
    val xs = Array(side) { Weights(width, side, it) }
    val plane = side * side
    val result = FloatArray(3 * plane)
    for (y in 0 until side) {
        val ys = Weights(height, side, y)
        for (x in 0 until side) {
            val col = xs[x]
            var r = 0f
            var g = 0f
            var b = 0f
            for (j in ys.taps.indices) {
                val start = (ys.first + j) * width + col.first
                for (i in col.taps.indices) {
                    val weight = col.taps[i] * ys.taps[j]
                    val pixel = source[start + i]
                    r += (pixel ushr 16 and 255) * weight
                    g += (pixel ushr 8 and 255) * weight
                    b += (pixel and 255) * weight
                }
            }
            val pos = y * side + x
            if (gray) {
                val value = (0.299f * r + 0.587f * g + 0.114f * b) / 127.5f - 1f
                result[pos] = value
                result[pos + plane] = value
                result[pos + 2 * plane] = value
            } else {
                result[pos] = r / 255
                result[pos + plane] = g / 255
                result[pos + 2 * plane] = b / 255
            }
        }
    }
    return result
}

internal suspend fun MangaRuntime.mangaPage(slices: PageSlices, area: Rect? = null): List<Bubble> {
    val context = currentCoroutineContext()
    val page = PagePixels(slices.map(::PixelRows))
    val width = page.width
    val height = page.height
    val output = mutableListOf<Bubble>()
    fun read(rect: Rect) {
        context.ensureActive()
        val l = (rect.left * width).roundToInt().coerceIn(0, width)
        val t = (rect.top * height).roundToInt().coerceIn(0, height)
        val w = (rect.right * width).roundToInt().coerceAtMost(width) - l
        val h = (rect.bottom * height).roundToInt().coerceAtMost(height) - t
        if (w < 4 || h < 4) return
        require(w.toLong() * h <= 12000000)
        val crop = page.read(l, t, w, h)
        val x = max(0, l - 4)
        val y = max(0, t - 4)
        val paddedWidth = min(width, l + w + 4) - x
        val paddedHeight = min(height, t + h + 4) - y
        val padded = page.read(x, y, paddedWidth, paddedHeight)
        val text = recognize(mangaInput(padded, paddedWidth, 224, true)) { context.ensureActive() }
        if (text.isNotBlank()) output.add(mangaLayout(rect, text, crop, w, h))
    }
    if (area != null) {
        read(area)
        return output
    }
    val tile = (width * 3 / 2).coerceIn(1024, 3072)
    val overlap = tile / 5
    var top = 0
    while (top < height) {
        context.ensureActive()
        val rows = min(tile, height - top)
        require(rows.toLong() * width <= 12000000)
        val input = mangaInput(page.read(0, top, width, rows), width, 640, false)
        val (scores, boxes) = detect(input)
        for (box in mangaRegions(scores, boxes)) {
            val center = box.center.y * rows
            if (top > 0 && center < overlap / 2f) continue
            if (top + rows < height && center >= rows - overlap / 2f) continue
            read(Rect(box.left, (top + box.top * rows) / height, box.right, (top + box.bottom * rows) / height))
        }
        if (top + rows == height) break
        top += rows - overlap
    }
    return output
}
