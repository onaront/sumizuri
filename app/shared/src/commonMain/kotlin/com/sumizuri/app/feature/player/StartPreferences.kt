package com.sumizuri.app.feature.player

import com.sumizuri.app.data.model.player.PlayerPrefs
import com.sumizuri.app.data.model.player.ShowChoices
import com.sumizuri.app.playback.PlayerEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds

// Applies the speed, the sound and the subtitle the person likes to a video that just started, while it is still the one that plays. A choice that cannot be applied never stops the episode.
internal suspend fun PlayerEngine.applyStart(
    prefs: PlayerPrefs,
    show: ShowChoices,
    log: PlaybackLog,
    stillPlays: () -> Boolean,
) {
    if (abs(prefs.speed - state.value.speed) > 0.001f) {
        setSpeed(prefs.speed)
        log.add("Speed ${prefs.speed}x")
    }
    setSubtitleDelay(show.subtitleDelay)
    setSoundDelay(show.soundDelay)
    if (!prefs.showSubtitles) {
        selectSubtitle(null)
        log.add("Subtitles off, as set")
    }
    val found = withTimeoutOrNull(3.seconds) {
        state.first { it.audios.isNotEmpty() && (!prefs.showSubtitles || it.subtitles.isNotEmpty()) }
    } ?: state.value
    if (!stillPlays()) return
    SoundChoice.pick(found.audios, prefs, show)?.takeIf { it.id != found.audio }?.let {
        selectAudio(it.id)
        log.add("Sound: ${it.label}")
    }
    if (!prefs.showSubtitles) return
    val named = show.subtitleName?.let { name -> found.subtitles.firstOrNull { it.label == name } }
    val choice = named ?: VideoChoice.alwaysOn(found.subtitles, emptyList(), prefs.subtitleLanguage)?.track
    if (choice == null) {
        log.add("This episode has no subtitles")
        return
    }
    selectSubtitle(choice.id)
    log.add("Subtitles: ${choice.label}")
}
