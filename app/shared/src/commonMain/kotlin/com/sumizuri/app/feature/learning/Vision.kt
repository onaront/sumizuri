package com.sumizuri.app.feature.learning

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import com.sumizuri.app.data.learning.Bubble

internal fun interface NativeOcr {
    fun recognize(bytes: ByteArray, japanese: Boolean): List<Bubble>
}

internal expect val nativeOcr: NativeOcr?

// Vision measures from the lower left. Page overlays measure from the upper left.
internal fun visionBox(x: Double, y: Double, width: Double, height: Double, text: String): Bubble? {
    val left = x.toFloat().coerceIn(0f, 1f)
    val top = (1 - y - height).toFloat().coerceIn(0f, 1f)
    val right = (x + width).toFloat().coerceIn(0f, 1f)
    val bottom = (1 - y).toFloat().coerceIn(0f, 1f)
    if (text.isBlank() || !(right > left && bottom > top)) return null
    return Bubble(left, top, right, bottom, text.trim(), height > width)
}

// Overlap strips so a line cut at a seam can be read in full. Each strip owns
// the lines whose centers lie between its two overlap midpoints.
internal suspend fun NativeOcr.page(slices: List<ImageBitmap>, japanese: Boolean, check: () -> Unit): List<Bubble> =
    scanStrips(slices, check) { recognize(captureArea(it, slices), japanese) }

internal suspend fun scanStrips(
    slices: List<ImageBitmap>,
    check: () -> Unit,
    read: suspend (Rect) -> List<Bubble>,
): List<Bubble> = buildList {
    val height = slices.sumOf { it.height }
    var start = 0
    while (start < height) {
        check()
        val end = minOf(start + 2048, height)
        val top = start.toFloat() / height
        val bottom = end.toFloat() / height
        val region = Rect(0f, top, 1f, bottom)
        val lines = read(region)
        for (line in lines) {
            val center = (line.top + line.bottom) * 0.5f * (end - start)
            if ((start > 0 && center < 128) || (end < height && center >= end - start - 128)) continue
            add(
                line.copy(
                    top = top + line.top * region.height,
                    bottom = (top + line.bottom * region.height).coerceAtMost(1f),
                ),
            )
        }
        if (end == height) break
        start = end - 256
    }
}
