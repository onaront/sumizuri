package com.sumizuri.app.feature.player

import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.playback.PlayerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

// How long the sound fades before the sleep timer stops the video, and in how many steps.
private const val FadeMs = 8_000L
private const val FadeSteps = 40

// The shortest part that can be repeated.
private const val ShortestPartMs = 500L

// What the tools of the player are set to: when it falls asleep, and the part that repeats.
internal data class ToolState(
    val sleepAt: Long? = null,
    val sleepAtEnd: Boolean = false,
    val repeatFrom: Long? = null,
    val repeatTo: Long? = null,
)

// The tools that only count while the player is open: the sleep timer and repeating a part.
internal class PlayerTools(private val engine: PlayerEngine, private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(ToolState())
    val state: StateFlow<ToolState> = mutable
    private var sleep: Job? = null
    private var repeat: Job? = null

    // Stops the video after some minutes, with the sound going down first, and leaves the volume as it was.
    fun sleepIn(minutes: Int?) {
        sleep?.cancel()
        mutable.update { it.copy(sleepAt = minutes?.let { wait -> nowMillis() + wait * 60_000L }, sleepAtEnd = false) }
        val until = mutable.value.sleepAt ?: return
        sleep = scope.launch {
            delay((until - nowMillis() - FadeMs).coerceAtLeast(0).milliseconds)
            // A paused video waits until it plays again.
            engine.state.first { it.playing }
            val loud = engine.state.value.volume
            for (step in FadeSteps downTo 0) {
                engine.setVolume((loud * step / FadeSteps.toFloat()).roundToInt())
                delay((FadeMs / FadeSteps).milliseconds)
            }
            engine.pause()
            engine.setVolume(loud)
            mutable.update { it.copy(sleepAt = null) }
        }
    }

    fun sleepAtEnd() {
        sleep?.cancel()
        mutable.update { it.copy(sleepAt = null, sleepAtEnd = true) }
    }

    // Whether the player stops at the end of this episode, which is asked once.
    fun stopsHere(): Boolean = mutable.value.sleepAtEnd.also {
        if (it) mutable.update { now -> now.copy(sleepAtEnd = false) }
    }

    // The first call marks where the part starts, the second where it ends, and the third lets go of it.
    fun markRepeat() {
        val at = engine.state.value.positionMs
        val now = mutable.value
        when {
            now.repeatFrom == null -> mutable.update { it.copy(repeatFrom = at) }
            now.repeatTo == null && at - now.repeatFrom >= ShortestPartMs -> repeatPart(now.repeatFrom, at)
            else -> stopRepeat()
        }
    }

    fun stopRepeat() {
        repeat?.cancel()
        mutable.update { it.copy(repeatFrom = null, repeatTo = null) }
    }

    private fun repeatPart(from: Long, to: Long) {
        mutable.update { it.copy(repeatFrom = from, repeatTo = to) }
        engine.seekTo(from)
        repeat = scope.launch { engine.state.collect { if (it.positionMs >= to || it.ended) replay(from) } }
    }

    private fun replay(from: Long) {
        engine.seekTo(from)
        if (!engine.state.value.playing) engine.play()
    }
}
