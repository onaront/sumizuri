package com.sumizuri.app.feature.player

import com.sumizuri.app.playback.PlayerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

// Counts down to the next episode once one ended. The person can start it at once or stay, and playing the ended one again stays too.
internal class UpNextCountdown(
    private val engine: PlayerEngine,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SessionState>,
    private val onGo: (EpisodeRef) -> Unit,
) {
    private var job: Job? = null

    fun start(next: EpisodeRef, seconds: Int) {
        job?.cancel()
        if (seconds <= 0) return onGo(next)
        job = scope.launch {
            for (left in seconds downTo 1) {
                state.update { it.copy(upNext = UpNext(next, left)) }
                delay(1.seconds)
                if (engine.state.value.playing) return@launch stay()
            }
            go()
        }
    }

    fun go() {
        val next = state.value.upNext ?: return
        stay()
        onGo(next.episode)
    }

    fun stay() {
        state.update { it.copy(upNext = null) }
        job?.cancel()
    }
}
