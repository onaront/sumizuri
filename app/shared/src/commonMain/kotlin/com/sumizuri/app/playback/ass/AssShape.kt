package com.sumizuri.app.playback.ass

import androidx.compose.ui.graphics.Path

private val Gaps = Regex("\\s+")

// A shape a subtitle draws with lines and curves, such as the board behind a sign, in the pixels of the script.
internal class AssShape private constructor(val path: Path, val width: Float, val height: Float) {
    companion object {
        // Reads the letters of a drawing: m and n move, l draws lines, b draws curves, and the numbers after a letter go on with it. The scale halves the numbers for each step over one.
        fun read(text: String, scale: Int): AssShape? {
            val small = 1f / (1 shl (scale - 1).coerceIn(0, 10))
            val path = Path()
            val numbers = mutableListOf<Float>()
            var order = ""
            var low = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE)
            var top = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE)
            var drawn = false
            fun seen(x: Float, y: Float) {
                low = floatArrayOf(minOf(low[0], x), minOf(low[1], y))
                top = floatArrayOf(maxOf(top[0], x), maxOf(top[1], y))
            }
            for (word in text.trim().split(Gaps)) {
                val number = word.toFloatOrNull()
                if (number == null) {
                    order = word.lowercase()
                    numbers.clear()
                    if (order == "c" && drawn) path.close()
                    continue
                }
                numbers += number * small
                val wanted = if (order == "b" || order == "s") 6 else 2
                if (numbers.size < wanted) continue
                for (index in 0 until wanted step 2) seen(numbers[index], numbers[index + 1])
                when (order) {
                    "m", "n" -> {
                        if (drawn) path.close()
                        path.moveTo(numbers[0], numbers[1])
                    }

                    "l", "p" -> path.lineTo(numbers[0], numbers[1])

                    "b", "s" -> path.cubicTo(numbers[0], numbers[1], numbers[2], numbers[3], numbers[4], numbers[5])
                }
                drawn = true
                numbers.clear()
            }
            if (!drawn) return null
            path.close()
            return AssShape(path, top[0] - low[0], top[1] - low[1])
        }
    }
}
