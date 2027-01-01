package com.sumizuri.app.feature.learning

import com.sumizuri.app.data.learning.Bubble

internal expect val mlKitOcr: NativeOcr?

// Both SDKs give line bounds in pixels from the top left of the upright input.
internal fun mlKitLine(
    text: String,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    width: Int,
    height: Int,
): Bubble? {
    if (width <= 0 || height <= 0 || text.isBlank()) return null
    val x = (left / width).coerceIn(0f, 1f)
    val y = (top / height).coerceIn(0f, 1f)
    val endX = (right / width).coerceIn(0f, 1f)
    val endY = (bottom / height).coerceIn(0f, 1f)
    if (!(endX > x && endY > y)) return null
    return Bubble(x, y, endX, endY, text.trim(), bottom - top > right - left)
}
