package com.sumizuri.app.data.model.player

import com.sumizuri.app.data.text.enumNamed
import com.sumizuri.app.playback.AspectMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Format = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

// What a person picked while watching one show, which counts there in place of the usual choices. Nothing is said about what was never picked.
@Serializable
data class ShowChoices(
    val soundLanguage: String? = null,
    // The name of the sound, for a show with two in the same language.
    val soundName: String? = null,
    val dub: Boolean? = null,
    val subtitlesOn: Boolean? = null,
    val subtitleLanguage: String? = null,
    val subtitleName: String? = null,
    val quality: String? = null,
    val speed: Float? = null,
    val aspect: String? = null,
    // How many milliseconds later the subtitles and the sound come than the video says, or earlier when below zero.
    val subtitleDelay: Long = 0,
    val soundDelay: Long = 0,
) {
    val isEmpty: Boolean get() = this == None

    fun write(): String = Format.encodeToString(serializer(), this)

    // The choices for every show with those of this one over them.
    fun over(usual: PlayerPrefs): PlayerPrefs = usual.copy(
        audioPreference = when (dub) {
            true -> AudioPreference.Dub
            false -> AudioPreference.Sub
            null -> usual.audioPreference
        },
        soundLanguages = listOfNotNull(soundLanguage) + usual.soundLanguages.filter { it != soundLanguage },
        showSubtitles = subtitlesOn ?: usual.showSubtitles,
        subtitleLanguage = subtitleLanguage ?: usual.subtitleLanguage,
        preferredQuality = quality ?: usual.preferredQuality,
        qualityMode = if (quality != null) QualityMode.Remember else usual.qualityMode,
        speed = speed ?: usual.speed,
        aspect = enumNamed<AspectMode>(aspect) ?: usual.aspect,
    )

    companion object {
        val None = ShowChoices()

        fun read(text: String?): ShowChoices =
            text?.let { runCatching { Format.decodeFromString(serializer(), it) }.getOrNull() } ?: None
    }
}
