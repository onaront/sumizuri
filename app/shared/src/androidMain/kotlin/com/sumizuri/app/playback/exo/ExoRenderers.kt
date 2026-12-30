package com.sumizuri.app.playback.exo

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.text.TextOutput

// How much later the sound and the subtitles come than the video says, in microseconds.
internal class Shifts {
    @Volatile var sound = 0L

    @Volatile var words = 0L
}

// Makes the parts of the player that read the sound and the subtitles, with the ones of this app in place of the usual ones: the sound can be shaped, and both can be moved.
@OptIn(UnstableApi::class)
internal class ShiftedRenderers(context: Context, private val shifts: Shifts, private val shaper: SoundShaper) :
    DefaultRenderersFactory(context) {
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

// Shows the subtitles as if the video were at another time.
@OptIn(UnstableApi::class)
private class ShiftedWords(renderer: Renderer, private val shifts: Shifts) : ForwardingRenderer(renderer) {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) =
        super.render(positionUs - shifts.words, elapsedRealtimeUs)
}
