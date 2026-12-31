package com.sumizuri.app.playback.exo

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.MediaClock
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import com.sumizuri.app.core.log.AppLog
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegVideoRenderer

// How much later the sound and the subtitles come than the video says, in microseconds.
internal class Shifts {
    @Volatile var sound = 0L

    @Volatile var words = 0L
}

// The player with its readers. A call or another app that plays pauses the video, and so does pulling out the headphones. The network stays up while the screen is off.
@OptIn(UnstableApi::class)
internal fun makePlayer(context: Context, renderers: ShiftedRenderers, loading: LoadControl): ExoPlayer = ExoPlayer
    .Builder(context)
    .setAudioAttributes(
        AudioAttributes
            .Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build(),
        true,
    ).setRenderersFactory(renderers)
    .setLoadControl(loading)
    .setHandleAudioBecomingNoisy(true)
    .setWakeMode(C.WAKE_MODE_NETWORK)
    .build()

// Makes the parts of the player that read the sound and the subtitles, with the ones of this app in place of the usual ones: the sound can be shaped, and both can be moved.
@OptIn(UnstableApi::class)
internal class ShiftedRenderers(
    context: Context,
    private val shifts: Shifts,
    private val shaper: SoundShaper,
    readers: PhoneReaders,
) : DefaultRenderersFactory(context) {
    init {
        setMediaCodecSelector(readers)
        setEnableDecoderFallback(true)
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink = DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(shaper)).build()

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        // The picture follows the time the sound tells, so telling a later time shows the picture earlier than its sound.
        out += object : MediaCodecAudioRenderer(
            context,
            codecAdapterFactory,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            audioSink,
        ) {
            override fun getPositionUs(): Long = super.getPositionUs() + shifts.sound
        }
        // What the phone can not read itself, such as AC3 or DTS, is read by the app.
        addOwn("sound") { out += ShiftedSound(FfmpegAudioRenderer(eventHandler, eventListener, audioSink), shifts) }
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        super.buildVideoRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            allowedVideoJoiningTimeMs,
            out,
        )
        // Pictures no phone has a chip for, such as 10 bit H.264, come after the ways of the phone, which cost less power.
        addOwn("pictures") {
            out += FfmpegVideoRenderer(
                allowedVideoJoiningTimeMs,
                eventHandler,
                eventListener,
                MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY,
            )
        }
    }

    // The player works with what the phone can read when the readers of the app can not be loaded.
    private fun addOwn(what: String, add: () -> Unit) = try {
        add()
    } catch (error: LinkageError) {
        AppLog.warn("player", "no readers of the app for $what, ${error.message}")
    }

    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>,
    ) {
        val made = ArrayList<Renderer>()
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, made)
        made.mapTo(out) { ShiftedWords(it, shifts) }
    }
}

// Tells the time of a sound that is read by the app with the same shift as one the phone reads.
@OptIn(UnstableApi::class)
private class ShiftedSound(renderer: Renderer, private val shifts: Shifts) : ForwardingRenderer(renderer) {
    // The player takes the clock for another one when it is not the same each time.
    private val clock: MediaClock? = renderer.mediaClock?.let { own ->
        object : MediaClock by own {
            override fun getPositionUs(): Long = own.positionUs + shifts.sound
        }
    }

    override fun getMediaClock(): MediaClock? = clock
}

// Shows the subtitles as if the video were at another time.
@OptIn(UnstableApi::class)
private class ShiftedWords(renderer: Renderer, private val shifts: Shifts) : ForwardingRenderer(renderer) {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) =
        super.render(positionUs - shifts.words, elapsedRealtimeUs)
}
