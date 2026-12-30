package com.sumizuri.app.feature.player

import com.sumizuri.app.data.model.player.PlayerPrefs
import com.sumizuri.app.data.model.player.ShowChoices
import com.sumizuri.app.playback.AspectMode
import com.sumizuri.app.playback.LanguageCodes
import com.sumizuri.app.playback.PlayerEngine
import com.sumizuri.app.source.model.SourceVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// The furthest the subtitles and the sound can be moved.
private const val FurthestDelayMs = 600_000L

// What the person changes while watching: it takes effect at once and is kept, for the show or for all of them.
internal class PlayerPicks(
    private val engine: PlayerEngine,
    private val scope: CoroutineScope,
    private val memory: ShowMemory,
    private val perShow: () -> Boolean,
    private val onKept: () -> Unit,
) {
    fun speed(speed: Float) {
        engine.setSpeed(speed)
        keep { it.copy(speed = speed) }
    }

    fun subtitle(id: String?) {
        val track = engine.state.value.subtitles
            .firstOrNull { it.id == id }
        engine.selectSubtitle(id)
        keep {
            it.copy(
                subtitlesOn = track != null,
                subtitleLanguage = track?.language?.let(LanguageCodes::plain) ?: it.subtitleLanguage,
                subtitleName = track?.label?.ifBlank { null } ?: it.subtitleName,
            )
        }
    }

    fun sound(id: String) {
        val track = engine.state.value.audios
            .firstOrNull { it.id == id }
        engine.selectAudio(id)
        keep {
            it.copy(
                soundLanguage = track?.language?.let(LanguageCodes::plain),
                soundName = track?.label?.ifBlank { null },
            )
        }
    }

    fun fit(aspect: AspectMode) = keep({ it.copy(aspect = aspect) }) { it.copy(aspect = aspect.name) }

    // A video that was picked by hand, with the version it is when the source has both.
    fun video(video: SourceVideo, both: Boolean) {
        val quality = video.quality?.takeIf { it.isNotEmpty() } ?: return
        val dub = VideoChoice.isDub(video).takeIf { both }
        keep({ it.copy(preferredQuality = quality) }) { it.copy(quality = quality, dub = dub ?: it.dub) }
    }

    fun subtitleDelay(by: Long) = setSubtitleDelay(engine.state.value.subtitleDelayMs + by)

    fun setSubtitleDelay(to: Long) {
        val delay = to.coerceIn(-FurthestDelayMs, FurthestDelayMs)
        engine.setSubtitleDelay(delay)
        keep { it.copy(subtitleDelay = delay) }
    }

    fun soundDelay(by: Long) = setSoundDelay(engine.state.value.soundDelayMs + by)

    fun setSoundDelay(to: Long) {
        val delay = to.coerceIn(-FurthestDelayMs, FurthestDelayMs)
        engine.setSoundDelay(delay)
        keep { it.copy(soundDelay = delay) }
    }

    fun forget() {
        scope.launch {
            memory.forget()
            onKept()
        }
    }

    private fun keep(everyShow: ((PlayerPrefs) -> PlayerPrefs)? = null, change: (ShowChoices) -> ShowChoices) {
        scope.launch {
            memory.keep(perShow(), everyShow, change)
            onKept()
        }
    }
}
