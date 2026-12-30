package com.sumizuri.app.playback

import android.content.Context
import android.net.Uri
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import com.sumizuri.app.data.storage.places.pickedAddress
import com.sumizuri.app.playback.ass.AssNow
import com.sumizuri.app.playback.dash.dashHeight
import com.sumizuri.app.playback.exo.ExoThumbnails
import com.sumizuri.app.playback.exo.SetLoading
import com.sumizuri.app.playback.exo.ShiftedRenderers
import com.sumizuri.app.playback.exo.Shifts
import com.sumizuri.app.playback.exo.SoundShaper
import com.sumizuri.app.playback.exo.StyledLines
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import kotlin.time.Duration.Companion.milliseconds

// How often the position is read while a video plays, in milliseconds.
private const val TickMs = 250L

// How long the person has to leave the timing of the subtitles alone before the lines are read again.
private const val SettleMs = 500L

// The pictures in a second of a video that does not say.
private const val UsualRate = 24f

// Plays video with Media3, which streams the usual files and the adaptive HLS and DASH streams, sends the headers a site wants with every request, and shows the subtitles itself.
class ExoEngine(context: Context) : PlayerEngine {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // How much later the sound and the subtitles come, how the sound is shaped, and how far ahead is loaded.
    private val shifts = Shifts()
    private val shaper = SoundShaper()
    private val loading = SetLoading()

    // A call or another app that plays pauses the video, and so does pulling out the headphones. The network stays up while the screen is off.
    val exo: ExoPlayer = ExoPlayer
        .Builder(appContext)
        .setAudioAttributes(
            AudioAttributes
                .Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        ).setRenderersFactory(ShiftedRenderers(appContext, shifts, shaper))
        .setLoadControl(loading)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()
    private val controls = PlaybackControls(appContext, exo, scope)
    private val mutable = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = mutable

    // The colors at the edges of the picture, read from the screen by the view that shows the video while they are wanted.
    internal val glow = MutableStateFlow(emptyList<androidx.compose.ui.graphics.Color>())
    override val ambient: StateFlow<List<androidx.compose.ui.graphics.Color>> = glow

    internal var glowOn = false

    override fun setAmbient(on: Boolean) {
        glowOn = on
        if (!on) glow.value = emptyList()
    }
    private var ticking: Job? = null
    private val pictures = ExoThumbnails(appContext, scope)
    override val thumbnail: StateFlow<VideoThumbnail?> = pictures.picture

    // The styled subtitles the app draws itself, and the ones that show now.
    private val styledLines = StyledLines()
    internal val styled = MutableStateFlow<AssNow?>(null)

    private var media: PlayerMedia? = null
    private var opening = 0L

    // The sounds put beside the video, which the player lists by the place they were given.
    private var beside = emptyList<PlayerTrack>()
    private var soundPicked = false

    // The view that shows the video, for reading the picture that shows.
    internal var surface: SurfaceView? = null
    private var settling: Job? = null

    // How the subtitles look and how far they are lifted over the controls, which the surface reads.
    val style = MutableStateFlow(SubtitleStyle())
    val lift = MutableStateFlow(0f)

    // Where each track id the screen sees is in the tracks of the player: the group and the place in it.
    private var places = emptyMap<String, Pair<Tracks.Group, Int>>()

    init {
        exo.addListener(
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) = push()

                override fun onIsPlayingChanged(isPlaying: Boolean) = push()

                override fun onVideoSizeChanged(videoSize: VideoSize) = mutable.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }

                override fun onTracksChanged(tracks: Tracks) = readTracks(tracks)

                override fun onCues(cueGroup: CueGroup) {
                    styled.value = styledLines.now(cueGroup.cues, exo.currentPosition - mutable.value.subtitleDelayMs)
                }

                override fun onPlayerError(error: PlaybackException) = failed(error)
            },
        )
        ticking = scope.launch {
            while (true) {
                delay(TickMs.milliseconds)
                push()
            }
        }
    }

    private fun failed(error: PlaybackException) {
        val playing = media
        // A sound beside the video that cannot be read stops the whole video, so it is opened once more without them.
        if (playing != null && beside.size > listOfNotNull(playing.pairedAudio).size) {
            open(
                playing.copy(audios = emptyList()),
                exo.currentPosition.takeIf { it > 0 } ?: opening,
                exo.playWhenReady,
            )
            return
        }
        mutable.update {
            it.copy(
                problem = PlayerProblem.Failed,
                message = listOfNotNull(error.errorCodeName, error.message).joinToString(": "),
                buffering = false,
                playing = false,
            )
        }
    }

    override fun open(media: PlayerMedia, startMs: Long, play: Boolean) {
        this.media = media
        opening = startMs
        styled.value = null
        styledLines.clear()
        styledLines.on = style.value.styled
        pictures.forget()
        beside = listOfNotNull(media.pairedAudio) + media.audios.filter { it.url != null }
        soundPicked = false
        // Sites go through OkHttp with their headers, and a saved episode is read from its files.
        val sites = DefaultDataSource.Factory(
            appContext,
            OkHttpDataSource.Factory(OkHttpClient()).setDefaultRequestProperties(media.headers),
        )
        // An episode in a picked folder has no path, so each of its files is asked of the system by its address there.
        val factory = ResolvingDataSource.Factory(sites) { spec ->
            val picked = spec.uri
                .takeIf { it.scheme == "file" }
                ?.path
                ?.let { pickedAddress(it.toPath()) }
            if (picked == null) spec else spec.withUri(picked)
        }
        val subtitles = media.subtitles.mapNotNull { track ->
            val address = track.url ?: return@mapNotNull null
            MediaItem.SubtitleConfiguration
                .Builder(Uri.parse(address))
                .setMimeType(subtitleMime(track.format ?: address))
                .setLanguage(track.language)
                .setLabel(track.label)
                .setId(track.id)
                .build()
        }
        val height = dashHeight(media.url)
        // A playlist at an address that does not end in m3u8 is not found out by the address, so the source's word is used.
        val item = MediaItem
            .Builder()
            .setUri(media.url.substringBefore("#height="))
            .setSubtitleConfigurations(subtitles)
            .apply {
                when (media.type) {
                    "hls" -> setMimeType(MimeTypes.APPLICATION_M3U8)
                    "dash" -> setMimeType(MimeTypes.APPLICATION_MPD)
                }
            }.build()
        // A manifest holds every quality, so the player is kept to the height that was picked, or left to choose when none was.
        exo.trackSelectionParameters = exo.trackSelectionParameters
            .buildUpon()
            .setMinVideoSize(0, height ?: 0)
            .setMaxVideoSize(Int.MAX_VALUE, height ?: Int.MAX_VALUE)
            .build()
        mutable.update { PlayerState(speed = it.speed, volume = it.volume) }
        val sources = DefaultMediaSourceFactory(factory).setSubtitleParserFactory(styledLines)
        val video = sources.createMediaSource(item)
        // The sound that is kept apart from the picture is played together with it, and the other sounds of the source can be picked in its place.
        val sounds = beside.mapNotNull { it.url }.map { sources.createMediaSource(MediaItem.fromUri(Uri.parse(it))) }
        exo.setMediaSource(if (sounds.isEmpty()) video else MergingMediaSource(video, *sounds.toTypedArray()), startMs)
        exo.prepare()
        exo.playWhenReady = play
    }

    override fun play() {
        if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0)
        exo.play()
    }

    override fun pause() = exo.pause()

    override fun seekTo(positionMs: Long) {
        exo.seekTo(positionMs.coerceAtLeast(0))
        push()
    }

    override fun setSpeed(speed: Float) {
        exo.playbackParameters = PlaybackParameters(speed)
        push()
    }

    override fun setVolume(percent: Int) {
        exo.volume = (percent / 100f).coerceIn(0f, 1f)
        shaper.louder = (percent / 100f).coerceAtLeast(1f)
        mutable.update { it.copy(volume = percent) }
    }

    override fun selectSubtitle(id: String?) {
        val params = exo.trackSelectionParameters.buildUpon()
        val place = id?.let { places[it] }
        if (place == null) {
            params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            params
                .setTrackTypeDisabled(
                    C.TRACK_TYPE_TEXT,
                    false,
                ).setOverrideForType(TrackSelectionOverride(place.first.mediaTrackGroup, place.second))
        }
        exo.trackSelectionParameters = params.build()
        mutable.update { it.copy(subtitle = id.takeIf { place != null }) }
    }

    override fun selectAudio(id: String) {
        val place = places[id] ?: return
        soundPicked = true
        exo.trackSelectionParameters = exo.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(place.first.mediaTrackGroup, place.second))
            .build()
        mutable.update { it.copy(audio = id) }
    }

    override fun setSoundDelay(ms: Long) {
        shifts.sound = ms * 1000
        mutable.update { it.copy(soundDelayMs = ms) }
    }

    override fun setSubtitleDelay(ms: Long) {
        if (ms == mutable.value.subtitleDelayMs) return
        shifts.words = ms * 1000
        mutable.update { it.copy(subtitleDelayMs = ms) }
        // The lines already read are gone from the player, so it reads them again once the person has settled on a time.
        settling?.cancel()
        settling = scope.launch {
            delay(SettleMs.milliseconds)
            if (exo.playbackState == Player.STATE_READY) exo.seekTo(exo.currentPosition)
        }
    }

    override fun setTuning(tuning: PlayerTuning) {
        loading.tuning = tuning
        shaper.even = tuning.evenSound
    }

    override fun thumbnailAt(positionMs: Long) = pictures.ask(media, positionMs)

    override fun stepFrame(forward: Boolean) {
        exo.pause()
        val rate = exo.videoFormat?.frameRate?.takeIf { it > 1f } ?: UsualRate
        val frame = (1000 / rate).toLong().coerceAtLeast(1) + 1
        seekTo(exo.currentPosition + if (forward) frame else -frame)
    }

    override suspend fun snapshot(): ByteArray? = surface?.let { pictureOf(it, exo.videoSize) }

    override fun setSubtitleStyle(style: SubtitleStyle) {
        this.style.value = style
    }

    override fun setSubtitleLift(share: Float) {
        lift.value = share
    }

    override fun setNowPlaying(playing: NowPlaying?) = controls.show(playing)

    override fun release() {
        controls.release()
        pictures.release()
        ticking?.cancel()
        exo.release()
        scope.cancel()
    }

    private fun push() {
        val duration = exo.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0
        val phase = exo.playbackState
        mutable.update {
            it.copy(
                ready = phase == Player.STATE_READY || phase == Player.STATE_ENDED,
                playing = exo.isPlaying,
                buffering = phase == Player.STATE_BUFFERING,
                ended = phase == Player.STATE_ENDED,
                positionMs = exo.currentPosition.coerceAtLeast(0),
                durationMs = duration,
                bufferedMs = exo.bufferedPosition.coerceAtLeast(0),
                speed = exo.playbackParameters.speed,
            )
        }
    }

    // The subtitle and audio tracks of the video, with the ones chosen.
    private fun readTracks(tracks: Tracks) {
        val found = mutableMapOf<String, Pair<Tracks.Group, Int>>()
        val subtitles = mutableListOf<PlayerTrack>()
        val audios = mutableListOf<PlayerTrack>()
        var subtitle: String? = null
        var audio: String? = null
        var usualSound: String? = null
        tracks.groups.forEachIndexed { at, group ->
            val type = group.type
            if (type != C.TRACK_TYPE_TEXT && type != C.TRACK_TYPE_AUDIO) return@forEachIndexed
            for (index in 0 until group.length) {
                val format = group.getTrackFormat(index)
                val id = "$at:$index"
                // A sound beside the video has the name the source gave it. Its place comes first in the id of its group.
                val own = beside
                    .getOrNull(
                        (
                            group.mediaTrackGroup.id
                                .substringBefore(':')
                                .toIntOrNull() ?: 0
                            ) - 1,
                    )?.takeIf { type == C.TRACK_TYPE_AUDIO }
                if (type == C.TRACK_TYPE_AUDIO && own == null && usualSound == null) usualSound = "$at:$index"
                if (own != null && own === media?.pairedAudio) usualSound = "$at:$index"
                val label = own?.label ?: TrackNames.label(format.label, format.language)
                found[id] = group to index
                if (type == C.TRACK_TYPE_TEXT) {
                    subtitles += PlayerTrack(id, label, format.language, ordinal = subtitles.size + 1)
                    if (group.isTrackSelected(index)) subtitle = id
                } else {
                    audios += PlayerTrack(id, label, own?.language ?: format.language, ordinal = audios.size + 1)
                    if (group.isTrackSelected(index)) audio = id
                }
            }
        }
        places = found
        mutable.update { it.copy(subtitles = subtitles, audios = audios, subtitle = subtitle, audio = audio) }
        // With other sounds beside it, the video starts with its own until one is picked.
        if (beside.isNotEmpty() && !soundPicked) usualSound?.takeIf { it != audio }?.let(::selectAudio)
    }

    // The kind of a subtitle file, from the format the source named or else from the end of its address.
    private fun subtitleMime(address: String): String {
        val clean = address.substringBefore('?').lowercase()
        return when {
            clean.endsWith("vtt") || clean == "webvtt" -> MimeTypes.TEXT_VTT
            clean.endsWith("ass") || clean.endsWith("ssa") -> MimeTypes.TEXT_SSA
            clean.endsWith("ttml") || clean.endsWith("xml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }
}
