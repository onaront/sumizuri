@file:OptIn(ExperimentalForeignApi::class)

package com.sumizuri.app.playback

import com.sumizuri.app.data.model.player.SubtitleBackground
import com.sumizuri.app.playback.ass.AssNow
import com.sumizuri.app.playback.ass.AssScript
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.AVFAudio.*
import platform.AVFoundation.*
import platform.CoreMedia.*
import platform.Foundation.*
import kotlin.time.Duration.Companion.milliseconds

private const val PollMs = 250L

// How often the line of a subtitle file is looked up, finer than the rest so a line does not show late.
private const val CueMs = 100L

// The most a stream takes in bits a second while data is saved.
private const val SavingBits = 1_500_000.0

// The start of the id of a subtitle or a sound that is inside the video, then its place in the list the system gives.
private const val InsideSubtitle = "in:s:"
private const val InsideAudio = "in:a:"

// The start of the id of a sound that was a file of its own, then its number in what is played.
private const val BesideAudio = "by:a:"

// Plays a video with AVPlayer of the system. It plays what the system can play, which is the streams and files of the usual kinds. The subtitles and sounds in the video are chosen with the system, and the subtitle files of a source are read here and drawn by the screen.
class AvEngine : PlayerEngine {
    private val mutable = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = mutable

    val player = AVPlayer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val controls = NowPlayingCenter(this, scope)
    private var speed = 1f

    // The line of a subtitle file that shows now, which the screen draws over the picture, and how it looks and how high it stands.
    private val shown = MutableStateFlow<String?>(null)
    val cue: StateFlow<String?> = shown
    private val looks = MutableStateFlow(SubtitleStyle())
    val style: StateFlow<SubtitleStyle> = looks
    private val raised = MutableStateFlow(0f)
    val lift: StateFlow<Float> = raised

    private var media: PlayerMedia? = null

    // Makes what is opened, which takes a moment for a video that comes in several parts, and the sounds that were files of their own.
    private val sources = AvSources()
    private val captions = AppleCaptions { text -> mutable.update { it.copy(caption = text) } }
    internal val studying = MutableStateFlow(false)
    override fun studyCaptions(active: Boolean) {
        studying.value = active
        captions.hideOriginal(active)
    }
    private var opening: Job? = null
    private var beside: List<Pair<Int, PlayerTrack>> = emptyList()

    internal fun positionNow(): Long = (
        (
            CMTimeGetSeconds(player.currentTime()).takeIf {
                it.isFinite()
            } ?: 0.0
            ) * 1000
        ).toLong()
    private var cues: List<SubtitleCue> = emptyList()

    // A subtitle file with looks of its own, and its lines that show now.
    private var script: AssScript? = null
    internal val styled = MutableStateFlow<AssNow?>(null)

    private val pictures = AvPictures(scope)
    override val thumbnail: StateFlow<VideoThumbnail?> = pictures.picture
    override val movesSound: Boolean = false
    private var tuning = PlayerTuning()
    private var cueLoad: Job? = null
    private var sidecar: String? = null

    // The subtitle and sound choices inside the video, read once the video is ready.
    private var readTracks = false
    private var legible: AVMediaSelectionGroup? = null
    private var audible: AVMediaSelectionGroup? = null
    private var inSubtitles: List<AVMediaSelectionOption> = emptyList()
    private var inAudios: List<AVMediaSelectionOption> = emptyList()

    init {
        wakeSound()
        // The sound goes on when the screen is turned off. The player stops it itself when the person does not want that.
        player.audiovisualBackgroundPlaybackPolicy = AVPlayerAudiovisualBackgroundPlaybackPolicyContinuesIfPossible
        scope.launch {
            while (isActive) {
                refresh()
                controls.update(mutable.value)
                delay(PollMs.milliseconds)
            }
        }
        scope.launch {
            while (isActive) {
                val now = (CMTimeGetSeconds(player.currentTime()).takeIf { it.isFinite() } ?: 0.0) * 1000
                val at = now.toLong() - mutable.value.subtitleDelayMs
                val text = if (script != null || cues.isEmpty()) null else SubtitleParser.at(cues, at).ifEmpty { null }
                if (shown.value != text) shown.value = text
                if (sidecar != null) {
                    val line = if (script == null) text.orEmpty() else SubtitleParser.at(cues, at)
                    if (mutable.value.caption != line) mutable.update { it.copy(caption = line) }
                }
                val lines = script?.at(at).orEmpty()
                if (styled.value?.events.orEmpty() != lines) {
                    styled.value = script?.takeIf { lines.isNotEmpty() }?.let { AssNow(it, lines) }
                }
                delay(CueMs.milliseconds)
            }
        }
    }

    override fun open(media: PlayerMedia, startMs: Long, play: Boolean) {
        opening?.cancel()
        pictures.forget()
        resetTracks(media)
        mutable.update {
            PlayerState(
                speed = speed,
                volume = it.volume,
                subtitles = media.subtitles.filter { track ->
                    track.url !=
                        null
                },
            )
        }
        if (sources.plain(media)) return begin(sources.open(media), startMs, play)
        // Nothing of the video before it plays on while the parts are put together.
        player.replaceCurrentItemWithPlayerItem(null)
        opening = scope.launch { begin(sources.make(media), startMs, play) }
    }

    fun wake() {
        scope.launch { sources.wake() }
    }

    private fun begin(source: AvSource?, startMs: Long, play: Boolean) {
        if (source == null) {
            mutable.update {
                it.copy(
                    problem = PlayerProblem.Failed,
                    message = "The address of the video is not valid",
                )
            }
            return
        }
        beside = source.sounds
        val item = AVPlayerItem(asset = source.asset)
        captions.attach(item)
        item.textStyleRules = textRules(looks.value)
        tune(item)
        player.replaceCurrentItemWithPlayerItem(item)
        if (startMs > 0) seekTo(startMs)
        if (play) play()
    }

    override fun play() {
        wakeSound()
        player.playImmediatelyAtRate(speed)
    }

    // Sound plays as in a video app, even with the silent switch on. The session is set and turned on before each play, as nothing else turns it on and another part of the system may change it.
    private fun wakeSound() {
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayback, AVAudioSessionModeMoviePlayback, 0uL, null)
        session.setActive(true, null)
    }

    override fun pause() {
        player.pause()
    }

    // Goes to the very moment asked for. Left to itself the system goes to a near place that opens faster, which can be seconds away.
    override fun seekTo(positionMs: Long) {
        val exact = kCMTimeZero.readValue()
        player.seekToTime(CMTimeMakeWithSeconds(positionMs / 1000.0, 600), exact, exact)
    }

    override fun setSpeed(speed: Float) {
        this.speed = speed
        if (player.rate > 0f) player.rate = speed
        mutable.update { it.copy(speed = speed) }
    }

    override fun setVolume(percent: Int) {
        player.volume = (percent / 100f).coerceIn(0f, 1f)
        mutable.update { it.copy(volume = percent) }
    }

    override fun selectSubtitle(id: String?) {
        cueLoad?.cancel()
        cues = emptyList()
        script = null
        sidecar = null
        val item = player.currentItem
        val group = legible
        val inside = id?.takeIf { it.startsWith(InsideSubtitle) }?.removePrefix(InsideSubtitle)?.toIntOrNull()
        when {
            // A track in the video is chosen with the system, which draws it.
            inside != null -> if (item != null &&
                group != null
            ) {
                item.selectMediaOption(inSubtitles.getOrNull(inside), group)
            }

            // A file of the source is read here, and the system shows none meanwhile.
            else -> {
                if (item != null && group != null) item.selectMediaOption(null, group)
                if (id != null) {
                    sidecar = id
                    loadCues(id)
                }
            }
        }
        mutable.update { it.copy(subtitle = id, caption = "") }
    }

    override fun selectAudio(id: String) {
        val item = player.currentItem ?: return
        id.removePrefix(BesideAudio).toIntOrNull()?.let { return hear(item, it) }
        val group = audible ?: return
        val at = id.removePrefix(InsideAudio).toIntOrNull() ?: return
        val option = inAudios.getOrNull(at) ?: return
        item.selectMediaOption(option, group)
        mutable.update { it.copy(audio = id) }
    }

    // Lets one of the sounds that were files of their own be heard, and silences the others.
    private fun hear(item: AVPlayerItem, number: Int) {
        for (track in item.tracks.filterIsInstance<AVPlayerItemTrack>()) {
            val sound = track.assetTrack?.takeIf { it.mediaType == AVMediaTypeAudio } ?: continue
            track.enabled = sound.trackID == number
        }
        mutable.update { it.copy(audio = "$BesideAudio$number") }
    }

    // Only the subtitle files read here can be moved, as the system shows the ones in the video itself.
    override fun setSubtitleDelay(ms: Long) = mutable.update { it.copy(subtitleDelayMs = ms) }

    override fun setTuning(tuning: PlayerTuning) {
        this.tuning = tuning
        player.currentItem?.let(::tune)
    }

    // How far ahead the system loads, with 0 for its own way, and the most it takes of a stream in bits a second.
    private fun tune(item: AVPlayerItem) {
        item.preferredForwardBufferDuration = tuning.bufferSeconds.toDouble()
        item.preferredPeakBitRate = if (tuning.lessData) SavingBits else 0.0
    }

    override fun thumbnailAt(positionMs: Long) = pictures.ask(media, positionMs)

    override fun stepFrame(forward: Boolean) {
        player.pause()
        player.currentItem?.stepByCount(if (forward) 1 else -1)
    }

    override suspend fun snapshot(): ByteArray? = player.pictureNow()

    override fun setSubtitleStyle(style: SubtitleStyle) {
        looks.value = style
        player.currentItem?.textStyleRules = textRules(style)
    }

    // The system draws the subtitles of the video itself, so only the subtitle files of a source are lifted.
    override fun setSubtitleLift(share: Float) {
        raised.value = share
    }

    override fun setNowPlaying(playing: NowPlaying?) = controls.show(playing)

    override fun release() {
        controls.release()
        opening?.cancel()
        cueLoad?.cancel()
        scope.cancel()
        sources.close()
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
    }

    // Forgets the subtitles of the video before it, and keeps the files the new one comes with.
    private fun resetTracks(next: PlayerMedia) {
        media = next
        cueLoad?.cancel()
        cues = emptyList()
        script = null
        sidecar = null
        shown.value = null
        readTracks = false
        legible = null
        audible = null
        inSubtitles = emptyList()
        inAudios = emptyList()
        beside = emptyList()
    }

    // Reads the subtitle file at the address of a track and keeps its lines to draw.
    private fun loadCues(id: String) {
        val current = media ?: return
        val track = current.subtitles.firstOrNull { it.id == id } ?: return
        val address = track.url ?: return
        cueLoad = scope.launch {
            val bytes = withContext(Dispatchers.Default) { fetchBytes(address, current.headers) }
            if (sidecar != id) return@launch
            val text = bytes?.decodeToString() ?: return@launch
            cues = SubtitleParser.parse(text)
            if (looks.value.styled && AssScript.looksLike(text)) {
                script = withContext(Dispatchers.Default) { AssScript.read(text) }
            }
        }
    }

    // Reads the subtitles and sounds inside the video the first time it is ready, and which of them the system chose.
    private fun readInside(item: AVPlayerItem) {
        if (item.status != AVPlayerItemStatusReadyToPlay) return
        if (!readTracks) {
            readTracks = true
            val asset = item.asset
            legible = AVMediaCharacteristicLegible?.let { asset.mediaSelectionGroupForMediaCharacteristic(it) }
            audible = AVMediaCharacteristicAudible?.let { asset.mediaSelectionGroupForMediaCharacteristic(it) }
            inSubtitles = legible?.options.orEmpty().filterIsInstance<AVMediaSelectionOption>()
            inAudios = audible?.options.orEmpty().filterIsInstance<AVMediaSelectionOption>()
            // Only the first of them is heard at the start, as all of them would play at once.
            beside.firstOrNull()?.let { hear(item, it.first) }
        }
        val files = media?.subtitles.orEmpty().filter { it.url != null }
        val subtitles =
            files + inSubtitles.mapIndexed { index, option -> named("$InsideSubtitle$index", option, index) }
        val audios = if (beside.isEmpty()) {
            inAudios.mapIndexed { index, option -> named("$InsideAudio$index", option, index) }
        } else {
            beside.mapIndexed { index, (number, sound) -> sound.copy(id = "$BesideAudio$number", ordinal = index + 1) }
        }
        val selection = item.currentMediaSelection
        val picked = legible?.let { selection.selectedMediaOptionInMediaSelectionGroup(it) }
        val subtitle = sidecar ?: inSubtitles.indexOf(picked).takeIf { it >= 0 }?.let { "$InsideSubtitle$it" }
        val spoken = audible?.let { selection.selectedMediaOptionInMediaSelectionGroup(it) }
        val audio = inAudios.indexOf(spoken).takeIf { it >= 0 }?.let { "$InsideAudio$it" }
        mutable.update {
            val heard = if (beside.isEmpty()) audio else it.audio
            it.copy(subtitles = subtitles, audios = audios, subtitle = subtitle, audio = heard)
        }
    }

    private fun named(id: String, option: AVMediaSelectionOption, index: Int): PlayerTrack {
        val tag = option.extendedLanguageTag
        return PlayerTrack(
            id,
            TrackNames.label(option.displayName, tag),
            tag?.substringBefore('-'),
            ordinal = index + 1,
        )
    }

    // Reads how the player is doing and puts it in the state.
    private fun refresh() {
        val item = player.currentItem ?: return
        val seconds = CMTimeGetSeconds(player.currentTime())
        val total = CMTimeGetSeconds(item.duration)
        val position = if (seconds.isFinite()) (seconds * 1000).toLong() else 0L
        val length = if (total.isFinite()) (total * 1000).toLong() else 0L
        val size = item.presentationSize.useContents { width.toInt() to height.toInt() }
        val failed = item.status == AVPlayerItemStatusFailed
        readInside(item)
        mutable.update {
            it.copy(
                ready = length > 0,
                playing = player.rate > 0f,
                buffering = player.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate,
                ended = length > 0 && position >= length - 500,
                positionMs = position,
                durationMs = length,
                videoWidth = size.first,
                videoHeight = size.second,
                problem = if (failed) PlayerProblem.Failed else null,
                message = if (failed) item.error?.localizedDescription else null,
            )
        }
    }
}
