package com.sumizuri.app.feature.learning

import androidx.compose.runtime.*
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.learning.network.*
import com.sumizuri.app.feature.player.SessionState
import com.sumizuri.app.feature.reader.lookup.WordPick
import com.sumizuri.app.playback.*
import com.sumizuri.app.shared.resources.*
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.StringResource

internal val LocalSceneCard = compositionLocalOf<((Word, String) -> Unit)?> { null }

internal data class StudyTrack(val name: String, val cues: List<SubtitleCue>, val shift: Long = 0) {
    fun at(time: Long) = SubtitleParser.at(cues, time - shift)
    fun active(time: Long) = cues.firstOrNull { time - shift in it.startMs until it.endMs }
}

internal fun studyTrack(name: String, raw: String): StudyTrack {
    require(raw.length <= 6 * 1024 * 1024)
    val cues = SubtitleParser.parse(raw.removePrefix("\uFEFF"))
    require(cues.isNotEmpty())
    return StudyTrack(name, cues)
}

internal fun timeLabel(ms: Long): String {
    val secs = ms.coerceAtLeast(0) / 1000
    return (secs / 60).toString() + ":" + (secs % 60).toString().padStart(2, '0')
}

internal data class CaptionStyle(val size: Int, val inset: Int = 0, val color: Int = 0, val visible: Boolean = true)

internal class AnimeStudy(
    val engine: PlayerEngine,
    val state: SessionState,
    val scope: CoroutineScope,
    val study: Study,
) {
    val options = study.profile.anime
    val privateMode = state.privatePlayback
    private val client = lazy { studyClient() }
    val service by client
    fun close() {
        if (client.isInitialized()) service.close()
    }
    var firstStyle by mutableStateOf(CaptionStyle(options.primarySize))
    var secondStyle by mutableStateOf(CaptionStyle(options.secondarySize))
    var panel by mutableStateOf(false)
    var primary by mutableStateOf<StudyTrack?>(null)
    var secondary by mutableStateOf<StudyTrack?>(null)
    var history by mutableStateOf<List<SubtitleCue>>(emptyList())
    var status by mutableStateOf<StringResource?>(null)
    var busy by mutableStateOf(false)
    var live by mutableStateOf(false)
    var scan by mutableIntStateOf(0)
    var frame by mutableStateOf<StudyFrame?>(null)
    var scanning by mutableStateOf(false)
    var showCaptions by mutableStateOf(true)
    var resume = false
    var selectedTime = 0L
    var selectedCue: SubtitleCue? = null
    var selectedFrame: ByteArray? = null
    private var previous: String? = null
    private var suppressed = false
    private var adding = false
    private val parsed = linkedMapOf<String, List<StudyToken>>()
    val jiten get() = !privateMode && options.colorJiten && options.jiten.isNotEmpty()
    val player get() = engine.state.value
    val active get() = panel || study.mark != null || (!live && (frame != null || scanning))
    fun hold() {
        if (!active && player.playing) {
            resume = true
            engine.pause()
        }
    }
    fun release() {
        if (!active && resume) {
            resume = false
            if (!player.ended && player.problem == null) engine.play()
        }
    }
    fun menu() {
        hold()
        panel = true
    }
    fun closePanel() {
        panel = false
        release()
    }
    fun stopScan() {
        live = false
        scan = 0
        scanning = false
        frame = null
        release()
    }
    fun startScan(continuous: Boolean) {
        if (!continuous) hold()
        frame = null
        live = continuous
        scanning = true
        scan++
        panel = false
        release()
    }
    fun select(track: StudyTrack?, second: Boolean) {
        if (second) {
            secondary = track
        } else {
            if (track != null && player.subtitle != null) {
                previous = player.subtitle
                suppressed = true
                engine.selectSubtitle(null)
            }
            primary = track
            if (track == null) restore()
        }
    }
    fun restore() {
        if (suppressed && player.subtitle == null &&
            player.subtitles.any { it.id == previous }
        ) {
            engine.selectSubtitle(previous)
        }
        suppressed = false
    }
    fun record(text: String, at: Long) {
        if (text.isBlank()) return
        history =
            (
                history.filterNot {
                    it.text == text && kotlin.math.abs(it.startMs - at) < 800
                } + SubtitleCue(at, at + 3000, text)
                ).takeLast(1000)
    }
    fun lookup(
        block: Bubble,
        at: Int,
        anchor: LookupAnchor?,
        track: StudyTrack? = null,
        image: StudyFrame? = null,
        token: StudyToken? = null,
    ) {
        if (at !in block.text.indices || !block.text[at].isLetter()) return
        selectedTime = image?.at ?: player.positionMs
        selectedFrame = image?.bytes
        selectedCue =
            track?.active(selectedTime)?.let { SubtitleCue(it.startMs + track.shift, it.endMs + track.shift, it.text) }
        hold()
        study.tap("video", block, token?.start ?: at, true, anchor, token)
        panel = false
        release()
    }
    suspend fun tokens(lines: List<String>): Map<String, List<StudyToken>> {
        if (!jiten && study.mastery == null) return emptyMap()
        val texts = lines.distinct().filter { it.length <= 1000 && it.any(WordPick::isCjk) }.take(100)
        val missing = texts.filterNot { it in parsed }
        try {
            if (missing.isNotEmpty()) {
                val result = if (jiten) {
                    service.jitenTokens(options.jiten, missing)
                } else {
                    missing.associateWith { study.store.captionWords(it, study.profile, study.mastery) }
                }
                parsed.putAll(result)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (jiten) status = Res.string.anime_jiten_error
        }
        val output = texts.associateWith { parsed[it].orEmpty() }
        while (parsed.size > 160) parsed.remove(parsed.keys.first())
        return output
    }
    fun autoLoad() {
        val number = state.episode?.number ?: return
        val title = state.titleName.trim()
        if (privateMode || !options.autoJimaku || options.jimaku.isBlank() || title.isEmpty() || number.toInt() <= 0 ||
            number.toDouble() != number.toInt().toDouble()
        ) {
            return
        }
        request {
            val token = options.jimaku
            val id = service
                .jimakuSearch(
                    token,
                    title,
                ).singleOrNull { it.title.equals(title, true) }
                ?.id ?: return@request
            val file = service.jimakuFiles(token, id, number.toInt()).singleOrNull() ?: return@request
            val track = withContext(Dispatchers.Default) { studyTrack(file.title, service.jimakuDownload(token, file)) }
            if (primary == null && !panel) select(track, false)
        }
    }
    fun request(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status =
                    Res.string.anime_load_failed
            } finally {
                busy = false
            }
        }
    }
    fun card(word: Word, sentence: String) {
        if (adding || privateMode) return
        adding = true
        val pos = selectedTime
        val cue = selectedCue
        val captured = selectedFrame
        val video = state.current
        val audio = player.audios.indexOfFirst { it.id == player.audio }.coerceAtLeast(0)
        scope.launch {
            try {
                status = Res.string.anime_sending
                val shot = if (options.screenshot) captured ?: runCatching { engine.snapshot() }.getOrNull() else null
                val sound = options.clip && canClip
                val clip = if (sound && video != null) {
                    withContext(Dispatchers.IO) {
                        val start = ((cue?.startMs ?: (pos - 1500)) - 150).coerceAtLeast(0)
                        val end = ((cue?.endMs ?: (pos + 2000)) + 250).coerceIn(start + 250, start + 15000)
                        runCatching {
                            sentenceAudio(
                                video.pairedAudio?.url ?: video.url,
                                start,
                                end,
                                if (video.pairedAudio !=
                                    null
                                ) {
                                    0
                                } else {
                                    audio
                                },
                            )
                        }.getOrNull()
                    }
                } else {
                    null
                }
                withContext(Dispatchers.Default) {
                    sendAnimeCard(
                        options,
                        word,
                        sentence,
                        state.playingName.orEmpty() + " · " + timeLabel(pos),
                        shot,
                        clip,
                    )
                }
                status =
                    if ((shot == null && options.screenshot) ||
                        (sound && clip == null)
                    ) {
                        Res.string.anime_partial
                    } else {
                        Res.string.anime_added
                    }
            } catch (
                e: CancellationException,
            ) {
                throw e
            } catch (_: Exception) {
                status = Res.string.anime_card_error
            } finally {
                adding = false
            }
        }
    }
}
