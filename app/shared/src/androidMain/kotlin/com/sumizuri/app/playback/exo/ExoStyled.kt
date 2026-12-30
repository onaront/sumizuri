package com.sumizuri.app.playback.exo

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import androidx.media3.common.util.Consumer
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import com.sumizuri.app.playback.ass.AssEvent
import com.sumizuri.app.playback.ass.AssNow
import com.sumizuri.app.playback.ass.AssScript
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

// What the words of a line start with when they are only the number a styled line is kept under.
private const val Mark = "\u0001ass:"

private class Kept(val script: AssScript, val event: AssEvent, val inside: Boolean)

// Keeps the styled lines the player reads, and lets only their numbers through it, since it drops most of their looks. The app draws the lines itself once a number comes out at its time.
@OptIn(UnstableApi::class)
internal class StyledLines : SubtitleParser.Factory {
    private val usual = DefaultSubtitleParserFactory()
    private val lines = ConcurrentHashMap<Int, Kept>()
    private val last = AtomicInteger()

    // When each line of a video was first seen, as the player does not say when it started.
    private val seen = HashMap<Int, AssEvent>()

    @Volatile var on = true

    private fun styled(format: Format) = on && MimeTypes.TEXT_SSA == format.sampleMimeType

    override fun supportsFormat(format: Format): Boolean = usual.supportsFormat(format)

    override fun getCueReplacementBehavior(format: Format): Int = usual.getCueReplacementBehavior(format)

    override fun create(format: Format): SubtitleParser = if (styled(format)) Reader(format) else usual.create(format)

    fun clear() {
        lines.clear()
        seen.clear()
    }

    private fun keep(line: Kept): String {
        val number = last.incrementAndGet()
        lines[number] = line
        return Mark + number
    }

    // The styled lines behind the numbers that show now, or null when what shows is not styled.
    fun now(cues: List<Cue>, positionMs: Long): AssNow? {
        val found = cues.mapNotNull { cue ->
            val text = cue.text?.toString()?.takeIf { it.startsWith(Mark) } ?: return@mapNotNull null
            text.removePrefix(Mark).toIntOrNull()?.let { number -> lines[number]?.let { number to it } }
        }
        val script = found.firstOrNull()?.second?.script ?: return null
        return AssNow(
            script,
            found.map { (number, line) ->
                if (line.inside) seen.getOrPut(number) { line.event.startingAt(positionMs) } else line.event
            },
        )
    }

    private inner class Reader(format: Format) : SubtitleParser {
        // A video holds the head of the script and the order of the fields apart from the lines.
        private val fields = format.initializationData.firstOrNull()?.let { AssScript.fieldsOf(it.decodeToString()) }
        private val head = format.initializationData.getOrNull(1)?.let { AssScript.read(it.decodeToString()) }
        private val replaces = usual.getCueReplacementBehavior(format)

        override fun getCueReplacementBehavior(): Int = replaces

        override fun parse(
            data: ByteArray,
            offset: Int,
            length: Int,
            outputOptions: SubtitleParser.OutputOptions,
            output: Consumer<CuesWithTiming>,
        ) {
            val text = data.decodeToString(offset, offset + length)
            if (fields != null && head != null) {
                for (line in text.lineSequence()) {
                    if (!line.startsWith("Dialogue:")) continue
                    head.event(fields, line.substringAfter(':'))?.let { give(Kept(head, it, inside = true), output) }
                }
            } else {
                val script = AssScript.read(text)
                giveAll(script, output)
            }
        }

        // A whole file is given as spans of time, each with every line that shows in it, so a jump into the middle of a line still finds it.
        private fun giveAll(script: AssScript, output: Consumer<CuesWithTiming>) {
            val waiting = ArrayDeque(script.events.filter { it.endMs > it.startMs }.sortedBy { it.startMs })
            val edges = waiting.flatMap { listOf(it.startMs, it.endMs) }.distinct().sorted()
            val showing = mutableListOf<Pair<AssEvent, Cue>>()
            for ((from, to) in edges.zipWithNext()) {
                showing.removeAll { (event, _) -> event.endMs <= from }
                while (waiting.isNotEmpty() && waiting.first().startMs <= from) {
                    val event = waiting.removeFirst()
                    showing += event to cueOf(Kept(script, event, inside = false))
                }
                if (showing.isEmpty()) continue
                output.accept(CuesWithTiming(showing.map { it.second }, from * 1000, (to - from) * 1000))
            }
            // The player cannot jump past the start of the last thing in a file, so an empty one marks the end of the last line.
            edges.lastOrNull()?.let { output.accept(CuesWithTiming(emptyList(), it * 1000, 1000)) }
        }

        private fun cueOf(line: Kept) = Cue.Builder().setText(keep(line)).build()

        private fun give(line: Kept, output: Consumer<CuesWithTiming>) {
            val length = (line.event.endMs - line.event.startMs) * 1000
            output.accept(
                CuesWithTiming(
                    listOf(cueOf(line)),
                    line.event.startMs * 1000,
                    length.takeIf { it > 0 } ?: C.TIME_UNSET,
                ),
            )
        }
    }
}
