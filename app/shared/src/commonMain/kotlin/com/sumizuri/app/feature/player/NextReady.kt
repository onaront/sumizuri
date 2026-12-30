package com.sumizuri.app.feature.player

import com.sumizuri.app.data.download.Downloader
import com.sumizuri.app.data.library.LibraryRepository
import com.sumizuri.app.data.sources.SourceRepository
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.playback.PlayerEngine
import com.sumizuri.app.source.SourceManager
import com.sumizuri.app.source.model.SourceVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

// How long before the end the next episode is asked for, and how long its addresses are trusted, as many run out after a while.
private const val AskBeforeMs = 150_000L
private const val GoodForMs = 15 * 60_000L

// The videos of an episode, ready to play.
internal class ReadyVideos(val chapterId: Long, val sourceId: String, val videos: List<SourceVideo>, val at: Long)

// Asks for the videos of the next episode while this one still plays, so it starts without a wait.
internal class NextReady(
    private val engine: PlayerEngine,
    private val scope: CoroutineScope,
    private val library: LibraryRepository,
    private val sources: SourceRepository,
    private val manager: SourceManager,
    private val downloads: Downloader,
    private val log: PlaybackLog,
) {
    private var job: Job? = null
    private var asked = 0L
    private var ready: ReadyVideos? = null

    fun watch(state: StateFlow<SessionState>) {
        scope.launch {
            engine.state.collect { now ->
                val at = state.value
                if (at.phase != PlayerPhase.Ready || !at.prefs.prepareNext || at.elsewhere.from != null) return@collect
                if (!now.playing || now.durationMs < ShortestEpisodeMs) return@collect
                if (now.durationMs - now.positionMs > AskBeforeMs) return@collect
                at.following?.let { ask(it.id) }
            }
        }
    }

    private fun ask(id: Long) {
        if (asked == id) return
        asked = id
        job?.cancel()
        job = scope.launch {
            val here = library.chapterPlace(id) ?: return@launch
            if (downloads.savedVideo(here.titleId, id) != null) return@launch
            log.add("Getting the next episode ready")
            val listed = (askSource(here, sources, manager, log) as? Listed.Videos)?.videos.orEmpty()
            if (listed.isEmpty()) return@launch
            ready = ReadyVideos(id, here.sourceId, playable(listed, here.sourceId, log), nowMillis())
            log.add("The next episode is ready")
        }
    }

    // The videos of an episode when they were asked for already. One still being asked for is waited for, as asking twice takes longer.
    suspend fun take(id: Long): ReadyVideos? {
        if (asked == id) job?.join() else job?.cancel()
        val found = ready?.takeIf { it.chapterId == id && nowMillis() - it.at < GoodForMs }
        ready = null
        asked = 0
        return found
    }
}
