package com.sumizuri.app.playback.ass

// How the letters of a styled subtitle look, with colors as ARGB and sizes in the pixels of the script.
internal data class AssLook(
    val size: Float = 48f,
    val fill: Int = -1,
    val waiting: Int = -1,
    val border: Int = 0xFF000000.toInt(),
    val back: Int = 0xFF000000.toInt(),
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val spacing: Float = 0f,
    val angle: Float = 0f,
    val outline: Float = 2f,
    val shadowX: Float = 2f,
    val shadowY: Float = 2f,
    // A box behind the letters in place of an outline around them.
    val boxed: Boolean = false,
)

internal data class AssStyle(
    val look: AssLook = AssLook(),
    // The place on the screen by the keys of a number pad: 2 is the middle of the bottom, 7 the top left corner.
    val align: Int = 2,
    val left: Int = 10,
    val right: Int = 10,
    val vertical: Int = 10,
)

// One line of a styled subtitle, with its times in milliseconds and its text with the marks still in it.
class AssEvent internal constructor(
    val startMs: Long,
    val endMs: Long,
    internal val layer: Int,
    internal val style: AssStyle,
    internal val left: Int,
    internal val right: Int,
    internal val vertical: Int,
    internal val text: String,
) {
    // The same line shown from another time, for a video that says when its lines come apart from the lines.
    fun startingAt(ms: Long) = AssEvent(ms, ms + endMs - startMs, layer, style, left, right, vertical, text)

    // Whether it changes while it shows, so it has to be drawn again for each frame.
    internal val moves: Boolean = Moving.any { it in text }

    private companion object {
        val Moving = listOf("\\t(", "\\move", "\\fad", "\\k", "\\K")
    }
}

// A styled subtitle in the ASS or SSA format: the size of the screen it was made for, its styles and its lines.
class AssScript private constructor(
    internal val width: Int,
    internal val height: Int,
    internal val wrap: Int,
    internal val styles: Map<String, AssStyle>,
    val events: List<AssEvent>,
) {
    // The lines by the second they show in, so the ones of a moment are found at once.
    private val bySecond: Map<Long, List<AssEvent>> by lazy {
        val seconds = HashMap<Long, MutableList<AssEvent>>()
        for (event in events) {
            for (second in event.startMs / 1000..event.endMs / 1000) {
                seconds.getOrPut(second) { mutableListOf() } +=
                    event
            }
        }
        seconds
    }

    fun at(ms: Long): List<AssEvent> = bySecond[ms / 1000].orEmpty().filter { ms in it.startMs until it.endMs }

    // A line of this script on its own, as a video holds them, with the fields in the order given.
    fun event(fields: List<String>, line: String): AssEvent? = readEvent(fields, line, styles)

    companion object {
        private val EventFields =
            listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")

        fun looksLike(text: String): Boolean =
            "[Script Info]" in text.take(4_000) || "[V4+ Styles]" in text.take(20_000)

        // The names in a line that says how the lines after it are laid out.
        fun fieldsOf(line: String): List<String> = line.substringAfter(':').split(',').map { it.trim().lowercase() }

        fun read(text: String): AssScript {
            val facts = HashMap<String, String>()
            val styles = HashMap<String, AssStyle>()
            val events = mutableListOf<AssEvent>()
            var part = ""
            var styleFields = emptyList<String>()
            var eventFields = EventFields
            for (raw in text.lineSequence()) {
                val line = raw.trim().removePrefix("\uFEFF")
                val key = line.substringBefore(':', "").trim().lowercase()
                when {
                    line.startsWith("[") -> part = line.lowercase()

                    key == "format" && "styles" in part -> styleFields = fieldsOf(line)

                    key == "format" && part == "[events]" -> eventFields = fieldsOf(line)

                    key == "style" -> {
                        val values = line.substringAfter(':').split(',').map { it.trim() }
                        val named = styleFields.zip(values).toMap()
                        styles[named["name"].orEmpty().removePrefix("*")] = readStyle(named, old = "+" !in part)
                    }

                    key == "dialogue" -> readEvent(eventFields, line.substringAfter(':'), styles)?.let { events += it }

                    part == "[script info]" && key.isNotEmpty() -> facts[key] = line.substringAfter(':').trim()
                }
            }
            val wide = facts["playresx"]?.toIntOrNull()?.takeIf { it > 0 }
            val high = facts["playresy"]?.toIntOrNull()?.takeIf { it > 0 }
            return AssScript(
                wide ?: high?.let { it * 4 / 3 } ?: 384,
                high ?: wide?.let { it * 3 / 4 } ?: 288,
                facts["wrapstyle"]?.toIntOrNull() ?: 0,
                styles,
                events,
            )
        }

        private fun readStyle(values: Map<String, String>, old: Boolean): AssStyle {
            fun number(name: String, usual: Float) = values[name]?.toFloatOrNull() ?: usual
            fun on(name: String) = (values[name]?.toIntOrNull() ?: 0) != 0
            fun color(name: String, usual: Int) = values[name]?.let { colorOf(it) } ?: usual
            val align = number("alignment", 2f).toInt()
            val shadow = number("shadow", 0f)
            val look = AssLook(
                size = number("fontsize", 18f),
                fill = color("primarycolour", -1),
                waiting = color("secondarycolour", -1),
                border = color(if (old) "tertiarycolour" else "outlinecolour", 0xFF000000.toInt()),
                back = color("backcolour", 0xFF000000.toInt()),
                bold = on("bold"),
                italic = on("italic"),
                underline = on("underline"),
                strike = on("strikeout"),
                scaleX = number("scalex", 100f) / 100,
                scaleY = number("scaley", 100f) / 100,
                spacing = number("spacing", 0f),
                angle = number("angle", 0f),
                outline = number("outline", 0f),
                shadowX = shadow,
                shadowY = shadow,
                boxed = number("borderstyle", 1f).toInt() == 3,
            )
            return AssStyle(
                look,
                if (old) oldAlign(align) else align.coerceIn(1, 9),
                number("marginl", 0f).toInt(),
                number("marginr", 0f).toInt(),
                number("marginv", 0f).toInt(),
            )
        }

        private fun readEvent(fields: List<String>, line: String, styles: Map<String, AssStyle>): AssEvent? {
            // The text is the last field, and may hold commas of its own.
            val values = line.split(',', limit = fields.size)
            if (values.size < fields.size) return null
            val named = fields.zip(values).toMap()
            val name = named["style"].orEmpty().trim().removePrefix("*")
            val style = styles[name] ?: styles["Default"] ?: AssStyle()
            fun margin(field: String, usual: Int) = named[field]?.trim()?.toIntOrNull()?.takeIf { it != 0 } ?: usual
            return AssEvent(
                timeOf(named["start"]) ?: return null,
                timeOf(named["end"]) ?: return null,
                named["layer"]?.trim()?.toIntOrNull() ?: 0,
                style,
                margin("marginl", style.left),
                margin("marginr", style.right),
                margin("marginv", style.vertical),
                named["text"].orEmpty().trimEnd('\r', '\n'),
            )
        }

        // A time such as 0:01:02.34, and the last mark is a colon in the lines a video holds.
        private fun timeOf(text: String?): Long? {
            val parts = text?.trim()?.split(':', '.') ?: return null
            if (parts.size != 4) return null
            val (hours, minutes, seconds, part) = parts.map { it.toLongOrNull() ?: return null }
            return ((hours * 60 + minutes) * 60 + seconds) * 1000 + part * 10
        }
    }
}

// The older format counts the places another way: 1 to 3 at the bottom, 5 to 7 at the top and 9 to 11 in the middle.
internal fun oldAlign(place: Int): Int = when (place) {
    in 5..7 -> place + 2
    in 9..11 -> place - 5
    else -> place.coerceIn(1, 3)
}

// A color such as &H00FFFFFF, with its clearness first and then blue, green and red, as ARGB.
internal fun colorOf(text: String): Int? {
    val marks = text
        .trim()
        .trim('&')
        .removePrefix("H")
        .removePrefix("h")
    val value = marks.toLongOrNull(16) ?: text.trim().toLongOrNull() ?: return null
    val alpha = 255 - ((value shr 24) and 0xFF)
    val red = value and 0xFF
    val green = (value shr 8) and 0xFF
    val blue = (value shr 16) and 0xFF
    return ((alpha shl 24) or (red shl 16) or (green shl 8) or blue).toInt()
}
