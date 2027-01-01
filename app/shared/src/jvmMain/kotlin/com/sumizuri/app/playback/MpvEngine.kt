package com.sumizuri.app.playback

import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.data.model.player.Sharpness
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.thread
import kotlin.concurrent.write

// How often the place, the length and the waiting are read while a video plays, in seconds.
private const val LookEvery = 0.25

// Plays video through libmpv, which comes with the app on Windows. mpv is started away from the screen, so the window never waits for it, and a video asked for before then plays once it is ready. mpv draws every frame into memory and the screen of the player shows it, so the controls can lie over the picture. One thread waits for what mpv says and reads where the video is, and another draws the frames. A computer without libmpv gets a problem that says so.
class MpvEngine(style: SubtitleStyle = SubtitleStyle()) : PlayerEngine {
    private val mutable = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = mutable

    val picture = MpvPicture()

    // Whether the picture lights the bars around it with a soft copy of itself, and how sharp it is drawn.
    val lit = MutableStateFlow(false)
    val sharpness = MutableStateFlow(Sharpness.Off)

    override fun setAmbient(on: Boolean) {
        lit.value = on
    }
    private val thumbs = MutableStateFlow<VideoThumbnail?>(null)
    private var thumbnailer: MpvThumbnails? = null
    override val thumbnail get() = thumbs

    override fun thumbnailAt(positionMs: Long) = withMpv { mpv, _ ->
        (thumbnailer ?: MpvThumbnails(mpv, thumbs).also { thumbnailer = it }).ask(positionMs, lastMedia)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var api: MpvApi? = null

    @Volatile private var handle: Pointer? = null

    @Volatile private var render: Pointer? = null

    @Volatile private var alive = true
    private val frames = Semaphore(0)

    // The thread that waits for what mpv says. mpv must not be ended while it still does.
    @Volatile private var listener: Thread? = null

    // Held by every change while it runs on mpv, and taken whole before mpv is ended, so no change reaches an mpv that is gone.
    private val using = ReentrantReadWriteLock()

    // Kept here so the garbage collector never frees the callback while mpv may still call it.
    private val update = MpvUpdate { frames.release() }

    private var subtitleStyle = style
    private var lifted = 0f

    // The subtitle files of the video, added once mpv has loaded it.
    @Volatile private var pending = emptyList<PlayerTrack>()

    // What the log of mpv said about the video now playing, so a failure can say why it came.
    private val signs = LogSigns()
    private var lastMedia: PlayerMedia? = null

    private val ready: Job = scope.launch {
        val found = MpvLibrary.api()
        val made = found?.mpv_create()
        if (found == null || made == null) {
            mutable.update { it.copy(problem = PlayerProblem.EngineMissing, buffering = false) }
            return@launch
        }
        api = found
        val options = MpvPlayOptions + subtitleOptions(subtitleStyle, lifted)
        for ((name, value) in options) found.mpv_set_option_string(made, name, value)
        if (found.mpv_initialize(made) < 0) {
            found.mpv_terminate_destroy(made)
            mutable.update { it.copy(problem = PlayerProblem.EngineMissing, buffering = false) }
            return@launch
        }
        // What goes wrong inside mpv, such as a site that refuses the video, goes to the log of the app.
        found.mpv_request_log_messages(made, "warn")
        val sw = Mpv.text("sw")
        val result = PointerByReference()
        if (found.mpv_render_context_create(result, made, Mpv.params(Mpv.ParamApiType to sw)) < 0) {
            found.mpv_terminate_destroy(made)
            mutable.update { it.copy(problem = PlayerProblem.EngineMissing, buffering = false) }
            return@launch
        }
        val context = result.value
        found.mpv_render_context_set_update_callback(context, update, null)
        val keep = synchronized(this@MpvEngine) {
            if (alive) {
                handle = made
                render = context
            }
            alive
        }
        if (!keep) {
            found.mpv_render_context_free(context)
            found.mpv_terminate_destroy(made)
            return@launch
        }
        listener = thread(name = "mpv events", isDaemon = true) { listen(found, made) }
        thread(name = "mpv frames", isDaemon = true) { draw(found, context) }
    }

    // Plays once mpv is ready, with the headers the site wants, the sound kept apart from the picture, and the speed and the loudness already chosen.
    override fun open(media: PlayerMedia, startMs: Long, play: Boolean) {
        lastMedia = media
        pending = media.subtitles
        signs.clear()
        mutable.update {
            PlayerState(
                speed = it.speed,
                volume = it.volume,
                problem = it.problem.takeIf { problem -> problem == PlayerProblem.EngineMissing },
                buffering = it.problem != PlayerProblem.EngineMissing,
            )
        }
        withMpv { mpv, here ->
            mpv.useHeaders(here, media.headers)
            mpv.command(here, "change-list", "audio-files", "clr", "")
            media.pairedAudio?.url?.let { mpv.command(here, "change-list", "audio-files", "append", soundPath(it)) }
            mpv.mpv_set_property_string(here, "start", if (startMs > 0) seconds(startMs) else "none")
            mpv.mpv_set_property_string(here, "pause", if (play) "no" else "yes")
            val now = mutable.value
            mpv.mpv_set_property_string(here, "speed", String.format(Locale.ROOT, "%.2f", now.speed))
            mpv.mpv_set_property_string(here, "volume", now.volume.coerceIn(0, MostLoud).toString())
            mpv.mpv_set_property_string(here, "force-media-title", media.title.orEmpty())
            mpv.useLavfOptions(here, media.url)
            mpv.command(here, "loadfile", media.url, "replace")
        }
    }

    override fun play() = withMpv { mpv, here ->
        if (mutable.value.ended) mpv.command(here, "seek", "0", "absolute")
        mpv.mpv_set_property_string(here, "pause", "no")
    }

    override fun studyCaptions(active: Boolean) = withMpv { mpv, here ->
        mpv.mpv_set_property_string(here, "sub-visibility", if (active) "no" else "yes")
    }

    override fun pause() = withMpv { mpv, here -> mpv.mpv_set_property_string(here, "pause", "yes") }

    override fun seekTo(positionMs: Long) {
        mutable.update { it.copy(positionMs = positionMs.coerceAtLeast(0), ended = false) }
        withMpv { mpv, here -> mpv.command(here, "seek", seconds(positionMs.coerceAtLeast(0)), "absolute") }
    }

    override fun setSpeed(speed: Float) {
        mutable.update { it.copy(speed = speed) }
        withMpv { mpv, here -> mpv.mpv_set_property_string(here, "speed", String.format(Locale.ROOT, "%.2f", speed)) }
    }

    override fun setVolume(percent: Int) {
        mutable.update { it.copy(volume = percent) }
        withMpv { mpv, here -> mpv.mpv_set_property_string(here, "volume", percent.coerceIn(0, MostLoud).toString()) }
    }

    override fun selectSubtitle(id: String?) {
        mutable.update { it.copy(subtitle = id) }
        withMpv { mpv, here -> mpv.mpv_set_property_string(here, "sid", id ?: "no") }
    }

    override fun selectAudio(id: String) {
        mutable.update { it.copy(audio = id) }
        withMpv { mpv, here -> mpv.mpv_set_property_string(here, "aid", id) }
    }

    override fun setSubtitleDelay(ms: Long) {
        mutable.update { it.copy(subtitleDelayMs = ms) }
        withMpv { mpv, here -> mpv.mpv_set_property_string(here, "sub-delay", seconds(ms)) }
    }

    override fun setSoundDelay(ms: Long) {
        mutable.update { it.copy(soundDelayMs = ms) }
        withMpv { mpv, here -> mpv.mpv_set_property_string(here, "audio-delay", seconds(ms)) }
    }

    override fun setTuning(tuning: PlayerTuning) {
        picture.widest = tuning.widest
        sharpness.value = tuning.sharpness
        withMpv { mpv, here ->
            for ((name, value) in tuningOptions(tuning)) mpv.mpv_set_property_string(here, name, value)
        }
    }

    override fun stepFrame(forward: Boolean) =
        withMpv { mpv, here -> mpv.command(here, if (forward) "frame-step" else "frame-back-step") }

    // mpv writes the picture in its full size with the subtitles on it.
    override suspend fun snapshot(): ByteArray? = withContext(Dispatchers.IO) {
        val file = File.createTempFile("sumizuri-frame", ".png")
        try {
            using.read {
                val mpv = api
                val here = handle
                if (mpv != null && here != null) mpv.command(here, "screenshot-to-file", file.path, "subtitles")
            }
            file.readBytes().takeIf { it.isNotEmpty() }
        } finally {
            file.delete()
        }
    }

    // mpv changes the look of its subtitles while it plays.
    override fun setSubtitleStyle(style: SubtitleStyle) {
        subtitleStyle = style
        withMpv { mpv, here ->
            for ((name, value) in subtitleOptions(style, lifted)) mpv.mpv_set_property_string(here, name, value)
        }
    }

    override fun setSubtitleLift(share: Float) {
        if (lifted == share) return
        lifted = share
        withMpv { mpv, here -> mpv.mpv_set_property_string(here, "sub-pos", subtitlePlace(share)) }
    }

    // Lets mpv go away from the screen, since it waits for what it plays to stop.
    override fun release() {
        val (mpv, here, context) = synchronized(this) {
            alive = false
            Triple(api, handle, render).also {
                handle = null
                render = null
            }
        }
        frames.release()
        scope.cancel()
        if (mpv != null && here != null) {
            thread(name = "mpv release", isDaemon = true) {
                using.write { thumbnailer?.close() }
                listener?.join()
                if (context != null) {
                    // The thread that draws holds the render context while it draws, so it is let go only once that thread has stopped.
                    synchronized(update) {
                        mpv.mpv_render_context_set_update_callback(context, null, null)
                        mpv.mpv_render_context_free(context)
                    }
                }
                mpv.mpv_terminate_destroy(here)
            }
        }
        picture.clear()
    }

    // Runs a change on mpv away from the screen once it is ready, or not at all when it never became ready.
    private fun withMpv(change: (MpvApi, Pointer) -> Unit) {
        scope.launch {
            ready.join()
            using.read {
                val mpv = api
                val here = handle
                if (mpv != null && here != null) change(mpv, here)
            }
        }
    }

    // Waits for what mpv says, and between its messages reads where the video is.
    private fun listen(mpv: MpvApi, here: Pointer) {
        while (alive) {
            val event = mpv.mpv_wait_event(here, LookEvery)
            when (event.getInt(0)) {
                Mpv.EventShutdown -> return

                Mpv.EventFileLoaded -> loaded(mpv, here)

                Mpv.EventVideoReconfig -> {
                    picture.width = mpv.number(here, "dwidth")?.toInt() ?: 0
                    picture.height = mpv.number(here, "dheight")?.toInt() ?: 0
                    mutable.update { it.copy(videoWidth = picture.width, videoHeight = picture.height) }
                }

                Mpv.EventPlaybackRestart -> mutable.update { it.copy(buffering = false) }

                Mpv.EventLogMessage -> {
                    val data = event.getPointer(Native.POINTER_SIZE.toLong() * 2)
                    val prefix = data?.getPointer(0)?.getString(0).orEmpty()
                    val text = data
                        ?.getPointer(Native.POINTER_SIZE.toLong() * 2)
                        ?.getString(0)
                        .orEmpty()
                        .trim()
                    if (text.isNotEmpty()) AppLog.warn("mpv", "$prefix: $text")
                    if (signs.read(text)) mutable.update { it.copy(message = text) }
                }

                Mpv.EventEndFile -> {
                    val data = event.getPointer(Native.POINTER_SIZE.toLong() * 2)
                    when (data?.getInt(0)) {
                        Mpv.EndEof -> mutable.update { it.copy(playing = false, ended = true) }

                        Mpv.EndError -> {
                            val reason = signs.cutAt?.let(::cutReason) ?: mpv.mpv_error_string(data.getInt(4))
                            AppLog.warn("mpv", "the video stopped with an error, $reason")
                            mutable.update {
                                it.copy(
                                    problem = PlayerProblem.Failed,
                                    message = reason,
                                    buffering = false,
                                    playing = false,
                                )
                            }
                        }
                    }
                }
            }
            if (alive) look(mpv, here)
        }
    }

    // The video is loaded: the subtitle files are added, and the tracks are read.
    private fun loaded(mpv: MpvApi, here: Pointer) {
        for (track in pending) {
            track.url?.let { url -> mpv.command(here, "sub-add", url, "auto", track.label, track.language.orEmpty()) }
        }
        pending = emptyList()
        // The other sounds of the source are added away from this thread, as each is looked at before it is taken.
        val media = lastMedia
        for (sound in media?.audios.orEmpty()) {
            val url = sound.url ?: continue
            withMpv { _, _ ->
                if (lastMedia !== media) return@withMpv
                mpv.command(here, "audio-add", soundPath(url), "auto", sound.label, sound.language.orEmpty())
            }
        }
        mutable.update { it.copy(ready = true, ended = false) }
        readTracks(mpv, here)
    }

    // Where the video is, how long it is, whether it plays or waits for the network, and how far ahead it has loaded.
    private fun look(mpv: MpvApi, here: Pointer) {
        val position = mpv.number(here, "time-pos")
        val length = mpv.number(here, "duration")
        val paused = mpv.text(here, "pause") == "yes"
        val waiting = mpv.text(here, "paused-for-cache") == "yes" || mpv.text(here, "seeking") == "yes"
        val ahead = mpv.number(here, "demuxer-cache-time")
        val ended = mpv.text(here, "eof-reached") == "yes"
        mutable.update { now ->
            now.copy(
                caption = if (now.subtitle == null) "" else mpv.text(here, "sub-text").orEmpty(),
                positionMs = position?.let { (it * 1000).toLong() } ?: now.positionMs,
                durationMs = length?.let { (it * 1000).toLong() } ?: now.durationMs,
                bufferedMs = ahead?.let { (it * 1000).toLong() } ?: now.bufferedMs,
                playing = now.ready && !paused && !ended,
                buffering = if (now.ready) waiting else now.buffering,
                ended = now.ended || ended,
            )
        }
        // The list of tracks grows when a subtitle file is added after the video loaded.
        val count = mpv.number(here, "track-list/count")?.toInt() ?: 0
        if (count != knownTracks) readTracks(mpv, here)
    }

    @Volatile private var knownTracks = -1

    // The subtitle and audio tracks mpv knows, read again when their number changes.
    private fun readTracks(mpv: MpvApi, here: Pointer) {
        val count = mpv.number(here, "track-list/count")?.toInt() ?: 0
        knownTracks = count
        val found = mpv.tracks(here, count)
        mutable.update {
            it.copy(subtitles = found.subtitles, audios = found.audios, subtitle = found.subtitle, audio = found.audio)
        }
    }

    // Draws each frame once mpv has it ready.
    private fun draw(mpv: MpvApi, context: Pointer) {
        while (alive) {
            frames.tryAcquire(200, TimeUnit.MILLISECONDS)
            synchronized(update) {
                if (!alive) return
                if (mpv.mpv_render_context_update(context) and Mpv.UpdateFrame != 0L) picture.draw(mpv, context)
            }
        }
    }
}
