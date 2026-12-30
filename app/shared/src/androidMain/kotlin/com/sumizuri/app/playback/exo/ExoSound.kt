package com.sumizuri.app.playback.exo

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.math.tanh

// The loudness quiet and loud parts are brought to, and how far a part is raised or lowered for it at most.
private const val Wanted = 0.16f
private const val MostRaised = 4f
private const val MostLowered = 0.5f

// Below this it is silence, which is not raised.
private const val Silence = 0.003f

// From here on a sound is bent softly to its loudest, so one that was raised does not crackle.
private const val BendFrom = 0.8f

// Makes the sound louder than it is, and brings quiet and loud parts together, on its way to the speaker.
internal class SoundShaper : BaseAudioProcessor() {
    @Volatile var louder = 1f

    @Volatile var even = false

    // How loud it was lately, and how far it is raised now.
    private var level = Wanted
    private var raised = 1f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) return inputAudioFormat
        throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val gain = louder
        val evens = even
        if (gain == 1f && !evens) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val channels = inputAudioFormat.channelCount
        val rate = inputAudioFormat.sampleRate.toFloat()
        val hears = share(0.4f, rate)
        val lowers = share(0.05f, rate)
        val raises = share(1f, rate)
        val samples = inputBuffer.asShortBuffer()
        val written = out.asShortBuffer()
        val frames = samples.remaining() / channels
        repeat(frames) { frame ->
            val at = frame * channels
            if (evens) {
                var power = 0f
                for (channel in 0 until channels) {
                    val sample = samples.get(at + channel) / 32768f
                    power += sample * sample
                }
                level += (power / channels - level) * hears
                val loud = sqrt(level)
                if (loud > Silence) {
                    val goal = (Wanted / loud).coerceIn(MostLowered, MostRaised)
                    raised += (goal - raised) * if (goal < raised) lowers else raises
                }
            }
            val by = if (evens) gain * raised else gain
            for (channel in 0 until channels) {
                val bent = bent(samples.get(at + channel) / 32768f * by)
                written.put(at + channel, (bent * 32767f).toInt().toShort())
            }
        }
        inputBuffer.position(inputBuffer.limit())
        out.position(frames * channels * 2)
        out.flip()
    }

    override fun onReset() {
        level = Wanted * Wanted
        raised = 1f
    }

    // How much of the way is gone in one sample, for a change that takes some seconds.
    private fun share(seconds: Float, rate: Float): Float = 1f - exp(-1f / (seconds * rate))

    private fun bent(sample: Float): Float {
        val loud = abs(sample)
        if (loud <= BendFrom) return sample
        val over = BendFrom + (1 - BendFrom) * tanh((loud - BendFrom) / (1 - BendFrom))
        return if (sample < 0) -over else over
    }
}
