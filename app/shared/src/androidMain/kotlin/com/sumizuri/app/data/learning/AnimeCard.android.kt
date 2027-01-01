package com.sumizuri.app.data.learning

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

internal actual val canClip = true
internal actual fun sentenceAudio(url: String, start: Long, end: Long, track: Int): ByteArray? {
    val input = MediaExtractor()
    val out = File.createTempFile("sentence-", ".m4a")
    try {
        input.setDataSource(url.removePrefix("file://"))
        val streams = (0 until input.trackCount).filter {
            input.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        val index = streams.getOrNull(track) ?: return null
        val format = input.getTrackFormat(index)
        if (format.getString(MediaFormat.KEY_MIME) != "audio/mp4a-latm") return null
        input.selectTrack(index)
        input.seekTo(start * 1000, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val target = muxer.addTrack(format)
            val buffer = ByteBuffer.allocateDirect(256 * 1024)
            val info = MediaCodec.BufferInfo()
            muxer.start()
            val first = input.sampleTime
            if (first < 0 || kotlin.math.abs(first - start * 1000) > 500000) return null
            while (input.sampleTime in first until end * 1000) {
                buffer.clear()
                val size = input.readSampleData(buffer, 0)
                if (size < 0) break
                info.set(0, size, input.sampleTime - first, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                muxer.writeSampleData(target, buffer, info)
                if (!input.advance()) break
            }
            muxer.stop()
        } finally {
            muxer.release()
        }
        return if (out.length() in 1..2000000) out.readBytes() else null
    } finally {
        input.release()
        out.delete()
    }
}
