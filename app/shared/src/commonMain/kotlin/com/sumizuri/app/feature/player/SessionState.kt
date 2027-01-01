package com.sumizuri.app.feature.player

import com.sumizuri.app.data.elsewhere.ElsewhereState
import com.sumizuri.app.data.model.player.PlayerPrefs
import com.sumizuri.app.feature.player.overlay.Marks
import com.sumizuri.app.source.model.SourceVideo
import org.jetbrains.compose.resources.StringResource

// Where the session is: asking for the videos and opening one, playing, or stopped by a failure.
enum class PlayerPhase { Loading, Ready, Failed }

// Why the session stopped. The source could not list the videos or has none, the video did not start, it stopped with an error, the connection dropped, or the player of the system is missing.
enum class FailureKind { Source, NoVideos, DidNotStart, Playback, Network, EngineMissing }

// A failure with the words the engine or the source gave, the address to open to pass a bot check, and a fixed note that replaces the usual reason.
class PlayerFailure(
    val kind: FailureKind,
    val detail: String? = null,
    val challengeUrl: String? = null,
    val note: StringResource? = null,
)

// An episode in the list of the title.
class EpisodeRef(
    val id: Long,
    val number: Double,
    val name: String?,
    val read: Boolean,
    // The season the source puts it in, with its name, or null when the source has no seasons.
    val season: String? = null,
    val seasonName: String? = null,
)

// An episode that is no part of the story: one made up for the show, or one that only shows again what came before.
enum class EpisodeKind { Filler, Recap }

// The card of the next episode: which one, and the seconds left until it starts.
class UpNext(val episode: EpisodeRef, val left: Int)

// What the screen of the player reads from the session: the phase, the episodes with the one that plays, the videos with the one that plays, and the choices of the person.
data class SessionState(
    val phase: PlayerPhase = PlayerPhase.Loading,
    val failure: PlayerFailure? = null,
    val studyTitle: Long? = null,
    val privatePlayback: Boolean = false,
    val titleName: String = "",
    val episodes: List<EpisodeRef> = emptyList(),
    val index: Int = 0,
    val videos: List<SourceVideo> = emptyList(),
    val current: SourceVideo? = null,
    val prefs: PlayerPrefs = PlayerPrefs(),
    // Whether the episode is looked for or played from another source than its own.
    val elsewhere: ElsewhereState = ElsewhereState(),
    // Where the recap, the opening and the ending are, once that is known.
    val marks: Marks = Marks(),
    // The episodes that are fillers or recaps, by their id, once that is known.
    val fillers: Map<Long, EpisodeKind> = emptyMap(),
    // The episode about to start by itself, while its card counts down.
    val upNext: UpNext? = null,
) {
    val episode: EpisodeRef? get() = episodes.getOrNull(index)

    // The title with the episode that plays, by its name or else its number, as "Frieren - 12".
    val playingName: String? get() {
        val part = episode?.let { it.name?.takeIf(String::isNotBlank) ?: it.number.toString().removeSuffix(".0") }
        return listOfNotNull(titleName.takeIf(String::isNotBlank), part).joinToString(" - ").ifEmpty { null }
    }
    val hasNext: Boolean get() = index < episodes.size - 1

    // The episode that starts by itself after this one. Fillers are passed over when the person wants that, unless nothing else is left.
    val following: EpisodeRef? get() {
        val after = episodes.drop(index + 1)
        if (!prefs.passFillers) return after.firstOrNull()
        return after.firstOrNull { it.id !in fillers } ?: after.firstOrNull()
    }
    val hasPrevious: Boolean get() = index > 0
    val hasAnotherVideo: Boolean get() = videos.indexOf(current) + 1 in 1 until videos.size

    // The state while an episode is opened from the start, with nothing of the one before.
    fun emptied(elsewhere: ElsewhereState = ElsewhereState()): SessionState = copy(
        phase = PlayerPhase.Loading,
        failure = null,
        videos = emptyList(),
        current = null,
        elsewhere = elsewhere,
        marks = Marks(),
        upNext = null,
    )
}
