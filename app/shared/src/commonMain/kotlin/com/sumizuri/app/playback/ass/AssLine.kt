package com.sumizuri.app.playback.ass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

// A stretch of a line in one look: its words, or the shape it draws in their place.
internal class AssRun(val text: String, val look: AssLook, val shape: AssShape? = null)

// The part of the screen a line shows in, or the part it leaves out.
internal class AssClip(val box: Rect?, val shape: AssShape?, val outside: Boolean)

// A line as it is at one moment, with everything its marks say worked out.
internal class AssLine(
    val runs: List<AssRun>,
    val align: Int,
    val place: Offset?,
    val turn: Offset?,
    val alpha: Float,
    val clip: AssClip?,
    val wrap: Int,
)

// The marks this reads, the longest first, so fscx is not taken for fs.
private val Names = listOf(
    "1c", "2c", "3c", "4c", "1a", "2a", "3a", "4a", "alpha", "an", "a", "blur", "bord", "be", "b", "clip", "iclip", "c",
    "fade", "fad", "fscx", "fscy", "fsp", "fs", "fn", "fax", "fay", "frx", "fry", "frz", "fr", "i", "kf", "ko", "k", "K",
    "move", "org", "pos", "pbo", "p", "q", "r", "shad", "xshad", "yshad", "xbord", "ybord", "s", "t", "u",
).sortedByDescending { it.length }

// Works out what the marks of a line say at a time after it started. What is not known is passed over, as every player does.
internal class AssReader(private val script: AssScript, private val event: AssEvent, private val now: Long) {
    private var look = event.style.look
    private var align = event.style.align
    private var place: Offset? = null
    private var turn: Offset? = null
    private var alpha = 1f
    private var clip: AssClip? = null
    private var wrap = script.wrap
    private var drawing = 0

    // When the syllable being read starts and ends, for words that light up with a song.
    private var sungFrom = -1L
    private var sungTo = 0L

    fun read(): AssLine {
        val runs = mutableListOf<AssRun>()
        var at = 0
        val text = event.text
        while (at < text.length) {
            val open = text.indexOf('{', at).let { if (it < 0) text.length else it }
            if (open > at) runs += runOf(text.substring(at, open))
            if (open == text.length) break
            val close = text.indexOf('}', open)
            if (close < 0) {
                runs += runOf(text.substring(open))
                break
            }
            for (tag in tagsIn(text.substring(open + 1, close))) apply(tag)
            at = close + 1
        }
        return AssLine(runs, align, place, turn, alpha, clip, wrap)
    }

    private fun runOf(text: String): AssRun {
        if (drawing > 0) return AssRun("", look, AssShape.read(text, drawing))
        val words = text.replace("\\N", "\n").replace("\\n", if (wrap == 2) "\n" else " ").replace("\\h", "\u00A0")
        val waits = sungFrom >= 0 && now < sungFrom
        return AssRun(words, if (waits) look.copy(fill = look.waiting) else look)
    }

    // The marks of a block, split at each backslash that is not inside brackets.
    private fun tagsIn(block: String): List<String> {
        val tags = mutableListOf<String>()
        var depth = 0
        var from = -1
        block.forEachIndexed { index, mark ->
            when (mark) {
                '(' -> depth++

                ')' -> depth--

                '\\' -> if (depth <= 0) {
                    if (from >= 0) tags += block.substring(from, index)
                    from = index + 1
                }
            }
        }
        if (from >= 0) tags += block.substring(from)
        return tags
    }

    private fun apply(tag: String) {
        val name = Names.firstOrNull { tag.startsWith(it) } ?: return
        val value = tag.removePrefix(name).trim()
        if (!lineMark(name, value)) look = changed(look, name, value)
    }

    // The marks about the whole line. False for one about the look of the letters.
    private fun lineMark(name: String, value: String): Boolean {
        val inside = value.removePrefix("(").removeSuffix(")")
        val numbers by lazy { inside.split(',').mapNotNull { it.trim().toFloatOrNull() } }
        when (name) {
            "an" -> align = value.toIntOrNull()?.takeIf { it in 1..9 } ?: align
            "a" -> align = value.toIntOrNull()?.let { oldAlign(it) } ?: align
            "pos" -> if (numbers.size >= 2) place = Offset(numbers[0], numbers[1])
            "org" -> if (numbers.size >= 2) turn = Offset(numbers[0], numbers[1])
            "move" -> if (numbers.size >= 4) place = moved(numbers)
            "fad" -> if (numbers.size >= 2) alpha = faded(numbers[0], numbers[1])
            "fade" -> if (numbers.size >= 7) alpha = fadedLong(numbers)
            "clip", "iclip" -> clip = clipOf(inside, numbers, name == "iclip")
            "p" -> drawing = value.toIntOrNull() ?: 0
            "q" -> wrap = value.toIntOrNull() ?: script.wrap
            "k", "K", "kf", "ko" -> sing(value.toLongOrNull() ?: 0)
            "t" -> changeOverTime(inside)
            "r" -> look = (script.styles[value] ?: event.style).look
            else -> return false
        }
        return true
    }

    private fun sing(tens: Long) {
        sungFrom = sungTo
        sungTo += tens * 10
    }

    private fun moved(numbers: List<Float>): Offset {
        val from = numbers.getOrElse(4) { 0f }
        val to = numbers.getOrElse(5) { 0f }.takeIf { it > from } ?: (event.endMs - event.startMs).toFloat()
        val share = share(from, to)
        return Offset(
            numbers[0] + (numbers[2] - numbers[0]) * share,
            numbers[1] + (numbers[3] - numbers[1]) * share,
        )
    }

    private fun share(from: Float, to: Float): Float =
        if (to <= from) 1f else ((now - from) / (to - from)).coerceIn(0f, 1f)

    private fun faded(come: Float, go: Float): Float {
        val left = event.endMs - event.startMs - now
        val coming = if (come > 0) (now / come).coerceIn(0f, 1f) else 1f
        val going = if (go > 0) (left / go).coerceIn(0f, 1f) else 1f
        return minOf(coming, going)
    }

    // The long form gives how clear the line is at three moments, from 0 for solid to 255 for gone, and the four times between them.
    private fun fadedLong(n: List<Float>): Float {
        val clear = when {
            now < n[4] -> n[0] + (n[1] - n[0]) * share(n[3], n[4])
            else -> n[1] + (n[2] - n[1]) * share(n[5], n[6])
        }
        return (1 - clear / 255).coerceIn(0f, 1f)
    }

    private fun clipOf(inside: String, numbers: List<Float>, outside: Boolean): AssClip? {
        if (numbers.size == 4) return AssClip(Rect(numbers[0], numbers[1], numbers[2], numbers[3]), null, outside)
        val first = inside.substringBefore(',').trim().toIntOrNull()
        val shape = if (first != null) inside.substringAfter(',') else inside
        return AssShape.read(shape, first ?: 1)?.let { AssClip(null, it, outside) }
    }

    // Changes the look bit by bit between two times, as the marks inside say.
    private fun changeOverTime(inside: String) {
        val head = inside.substringBefore('\\')
        val numbers = head.split(',').mapNotNull { it.trim().toFloatOrNull() }
        val whole = (event.endMs - event.startMs).toFloat()
        val (from, to) = if (numbers.size >= 2) numbers[0] to numbers[1] else 0f to whole
        val pace = if (numbers.size == 1 || numbers.size == 3) numbers.last() else 1f
        val share = powered(share(from, to), pace)
        if (share <= 0f) return
        var goal = look
        for (tag in tagsIn(inside.substring(head.length))) {
            val name = Names.firstOrNull { tag.startsWith(it) } ?: continue
            goal = changed(goal, name, tag.removePrefix(name).trim())
        }
        look = between(look, goal, share)
    }

    private fun powered(share: Float, pace: Float): Float =
        if (pace == 1f) share else kotlin.math.exp(kotlin.math.ln(share.coerceAtLeast(1e-6f)) * pace)

    private fun changed(now: AssLook, name: String, value: String): AssLook {
        val usual = event.style.look
        val number = value.toFloatOrNull()
        val on = value.toIntOrNull()?.let { it != 0 }
        return when (name) {
            "b" -> now.copy(bold = value.toIntOrNull()?.let { it == 1 || it >= 600 } ?: usual.bold)
            "i" -> now.copy(italic = on ?: usual.italic)
            "u" -> now.copy(underline = on ?: usual.underline)
            "s" -> now.copy(strike = on ?: usual.strike)
            "fs" -> now.copy(size = sizeOf(now, value, number) ?: usual.size)
            "fscx" -> now.copy(scaleX = number?.div(100) ?: usual.scaleX)
            "fscy" -> now.copy(scaleY = number?.div(100) ?: usual.scaleY)
            "fsp" -> now.copy(spacing = number ?: usual.spacing)
            "frz", "fr" -> now.copy(angle = number ?: usual.angle)
            "bord" -> now.copy(outline = number ?: usual.outline)
            "xbord", "ybord" -> now.copy(outline = maxOf(now.outline, number ?: 0f))
            "shad" -> now.copy(shadowX = number ?: usual.shadowX, shadowY = number ?: usual.shadowY)
            "xshad" -> now.copy(shadowX = number ?: usual.shadowX)
            "yshad" -> now.copy(shadowY = number ?: usual.shadowY)
            "c", "1c" -> now.copy(fill = tinted(now.fill, value, usual.fill))
            "2c" -> now.copy(waiting = tinted(now.waiting, value, usual.waiting))
            "3c" -> now.copy(border = tinted(now.border, value, usual.border))
            "4c" -> now.copy(back = tinted(now.back, value, usual.back))
            "1a" -> now.copy(fill = cleared(now.fill, value, usual.fill))
            "2a" -> now.copy(waiting = cleared(now.waiting, value, usual.waiting))
            "3a" -> now.copy(border = cleared(now.border, value, usual.border))
            "4a" -> now.copy(back = cleared(now.back, value, usual.back))
            "alpha" -> now.copy(
                fill = cleared(now.fill, value, usual.fill),
                waiting = cleared(now.waiting, value, usual.waiting),
                border = cleared(now.border, value, usual.border),
                back = cleared(now.back, value, usual.back),
            )
            else -> now
        }
    }

    // A size with a sign before it grows or shrinks the letters by tenths.
    private fun sizeOf(now: AssLook, value: String, number: Float?): Float? = when {
        number == null -> null
        value.startsWith('+') || value.startsWith('-') -> now.size * (1 + number / 10)
        else -> number.takeIf { it > 0 }
    }

    // The color of a mark, which says nothing about how clear it is.
    private fun tinted(now: Int, value: String, usual: Int): Int =
        (now and 0xFF000000.toInt()) or ((colorOf(value) ?: usual) and 0xFFFFFF)

    private fun cleared(now: Int, value: String, usual: Int): Int {
        val clear = value.trim().trim('&').removePrefix("H").removePrefix("h").toIntOrNull(16)
        val alpha = clear?.let { (255 - (it and 0xFF)) shl 24 } ?: (usual and 0xFF000000.toInt())
        return (now and 0xFFFFFF) or alpha
    }
}

// The look on the way from one to another.
private fun between(from: AssLook, to: AssLook, share: Float): AssLook {
    fun mix(a: Float, b: Float) = a + (b - a) * share
    fun mix(a: Int, b: Int): Int {
        if (a == b) return a
        var color = 0
        for (shift in listOf(24, 16, 8, 0)) {
            val one = ((a ushr shift) and 0xFF).toFloat()
            val two = ((b ushr shift) and 0xFF).toFloat()
            color = color or (mix(one, two).toInt().coerceIn(0, 255) shl shift)
        }
        return color
    }
    return to.copy(
        size = mix(from.size, to.size),
        fill = mix(from.fill, to.fill),
        waiting = mix(from.waiting, to.waiting),
        border = mix(from.border, to.border),
        back = mix(from.back, to.back),
        scaleX = mix(from.scaleX, to.scaleX),
        scaleY = mix(from.scaleY, to.scaleY),
        spacing = mix(from.spacing, to.spacing),
        angle = mix(from.angle, to.angle),
        outline = mix(from.outline, to.outline),
        shadowX = mix(from.shadowX, to.shadowX),
        shadowY = mix(from.shadowY, to.shadowY),
    )
}
