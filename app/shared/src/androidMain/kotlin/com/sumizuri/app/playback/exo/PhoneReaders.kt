package com.sumizuri.app.playback.exo

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.sumizuri.app.core.log.AppLog
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary

// Lists what the phone reads by itself, without the formats it broke down on, so the readers of the app take those.
@OptIn(UnstableApi::class)
internal class PhoneReaders : MediaCodecSelector {
    @Volatile private var broken = emptySet<String>()

    override fun getDecoderInfos(mimeType: String, secure: Boolean, tunneling: Boolean): List<MediaCodecInfo> =
        if (mimeType in broken) emptyList() else MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)

    // Whether the video can go on with a reader of the app after this error, which is tried once for each format.
    fun giveUp(error: PlaybackException): Boolean {
        val broke = error.errorCode in Breakdowns
        val format = (error as? ExoPlaybackException)?.rendererFormat?.sampleMimeType
        if (!broke || format == null || format in broken) return false
        val own = try {
            FfmpegLibrary.supportsFormat(format)
        } catch (_: LinkageError) {
            false
        }
        if (own) {
            broken = broken + format
            AppLog.info("player", "the phone broke down on $format, the app reads it now")
        }
        return own
    }
}

private val Breakdowns = setOf(
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
)
