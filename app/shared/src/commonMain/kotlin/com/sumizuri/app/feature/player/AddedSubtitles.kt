package com.sumizuri.app.feature.player

import com.sumizuri.app.playback.PlayerEngine
import com.sumizuri.app.playback.PlayerTrack
import com.sumizuri.app.source.model.SourceVideo

// The subtitle files the person added to the episode from their device.
internal class AddedSubtitles(private val engine: PlayerEngine, private val log: PlaybackLog) {
    var tracks = emptyList<PlayerTrack>()
        private set

    fun clear() {
        tracks = emptyList()
    }

    // Opens the video again at the same place with the file in it, turns the file on and gives its id.
    suspend fun add(path: String, name: String, video: SourceVideo, title: String?): String? {
        tracks = tracks + subtitleFileTrack(tracks.size, path, name)
        val before = engine.state.value
        log.add("Subtitle file: $name")
        engine.open(mediaOf(video, tracks, title), before.positionMs, before.playing)
        return engine.selectAddedSubtitle(before, name)
    }
}
