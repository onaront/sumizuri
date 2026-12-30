package com.sumizuri.app.feature.player

import com.sumizuri.app.data.anilist.FillerMarks
import com.sumizuri.app.data.anilist.ShowEpisode
import com.sumizuri.app.data.anilist.SkipTimes
import com.sumizuri.app.data.model.ChapterPlace
import com.sumizuri.app.feature.player.overlay.MarkerKind
import com.sumizuri.app.feature.player.overlay.Marks
import com.sumizuri.app.feature.player.overlay.PlayerMarkers
import com.sumizuri.app.playback.PlayerEngine
import com.sumizuri.app.source.model.TimeRange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The recap, the opening and the ending of the episode that plays: from its source, or looked up when the source does not say. When the person chose so, each is skipped by itself, once, so going back to one plays it.
internal class EpisodeMarkers(
    private val engine: PlayerEngine,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<SessionState>,
    private val times: SkipTimes,
    private val fillers: FillerMarks,
    private val log: PlaybackLog,
    private val onNext: () -> Unit,
) {
    private var job: Job? = null
    private val skipped = HashSet<MarkerKind>()

    fun start() {
        job?.cancel()
        skipped.clear()
    }

    fun onPlaying(here: ChapterPlace) {
        job?.cancel()
        job = scope.launch {
            val now = state.value
            val video = now.current ?: return@launch
            if (now.prefs.fillerMarks) launch { showFillers(here) }
            var marks = Marks(video.intro, video.outro)
            if (!marks.any && now.prefs.skipTimes) {
                val found = times.of(here, engine.state.value.durationMs) ?: return@launch
                marks = Marks(found.intro, found.outro, found.recap)
                log.add(
                    "Opening ${marks.intro?.let(::spanText) ?: "not known"}, " +
                        "ending ${marks.outro?.let(::spanText) ?: "not known"}" +
                        marks.recap?.let { ", recap ${spanText(it)}" }.orEmpty(),
                )
            }
            state.update { it.copy(marks = marks) }
            engine.state.collect { player ->
                val at = state.value
                val wanted = at.prefs.autoSkip || at.prefs.skipRecaps
                if (!wanted || at.phase != PlayerPhase.Ready || !player.playing) return@collect
                val marker = PlayerMarkers.active(player.positionMs, marks, player.durationMs, lead = 0)
                val on = if (marker?.kind == MarkerKind.Recap) at.prefs.skipRecaps else at.prefs.autoSkip
                if (marker == null || !on || !skipped.add(marker.kind)) return@collect
                when {
                    !marker.endsEpisode -> engine.seekTo(marker.skipToMs)
                    at.hasNext && at.prefs.autoNext -> onNext()
                    else -> return@collect
                }
                val part = when (marker.kind) {
                    MarkerKind.Recap -> "recap"
                    MarkerKind.Intro -> "opening"
                    MarkerKind.Outro -> "ending"
                }
                log.add("Skipped the $part")
            }
        }
    }

    // Tells which episodes around this one are fillers or recaps.
    private suspend fun showFillers(here: ChapterPlace) {
        val found = fillers.of(here, state.value.episodes.map { ShowEpisode(it.id, it.number, it.season) })
        if (found.isNotEmpty()) state.update { it.copy(fillers = found) }
    }

    private fun spanText(range: TimeRange) = "${formatTime(range.startMs)} to ${formatTime(range.endMs)}"
}
