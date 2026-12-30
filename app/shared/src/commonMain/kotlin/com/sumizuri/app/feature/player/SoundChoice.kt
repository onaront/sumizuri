package com.sumizuri.app.feature.player

import com.sumizuri.app.data.model.player.AudioPreference
import com.sumizuri.app.data.model.player.PlayerPrefs
import com.sumizuri.app.data.model.player.ShowChoices
import com.sumizuri.app.playback.LanguageCodes
import com.sumizuri.app.playback.PlayerTrack

// Words of a sound where people talk about the show, which is never what someone wants to start with.
private val Talked = Regex("comment|description|descriptive", RegexOption.IGNORE_CASE)

// Picks among the sounds inside a video by what the person prefers.
internal object SoundChoice {
    // The sound to change to, or null to leave the one the video starts with. The show's own pick comes first, then the wanted languages in order, then subbed or dubbed: a dub is any sound that is not Japanese, the one in the language of the subtitles or English first.
    fun pick(tracks: List<PlayerTrack>, prefs: PlayerPrefs, show: ShowChoices): PlayerTrack? {
        if (tracks.size < 2) return null
        show.soundName?.let { name -> tracks.firstOrNull { it.label == name }?.let { return it } }
        val pool = tracks.filter { !Talked.containsMatchIn(it.label) }.ifEmpty { tracks }
        for (language in prefs.soundLanguages) {
            pool.firstOrNull { LanguageCodes.speaks(it, language) }?.let { return it }
        }
        return when (prefs.audioPreference) {
            AudioPreference.Any -> null

            AudioPreference.Sub -> pool.firstOrNull { LanguageCodes.speaks(it, "ja") }
                ?: pool.firstOrNull { VideoChoice.saysSub(it.label) }

            AudioPreference.Dub -> pool.firstOrNull { VideoChoice.saysDub(it.label) }
                ?: listOf(prefs.subtitleLanguage, "en")
                    .filter { it.isNotBlank() && it != "ja" }
                    .firstNotNullOfOrNull { wanted -> pool.firstOrNull { LanguageCodes.speaks(it, wanted) } }
                ?: pool.firstOrNull { it.language != null && !LanguageCodes.speaks(it, "ja") }
        }
    }
}
