@file:OptIn(ExperimentalForeignApi::class)

package com.sumizuri.app.playback

import androidx.compose.ui.graphics.toComposeImageBitmap
import com.sumizuri.app.ui.toByteArray
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.skia.Image
import platform.AVFoundation.*
import platform.CoreGraphics.*
import platform.CoreImage.*
import platform.CoreMedia.*
import platform.CoreVideo.*
import platform.Foundation.*
import platform.UIKit.*
import kotlin.time.Duration.Companion.milliseconds

private const val ThumbWidth = 240.0

// How long the picture that shows is waited for, and how often it is looked for.
private const val PictureTries = 30
private const val PictureStepMs = 50L

// Reads small pictures of a video in one file for the seek bar. A stream gets none, as each picture would ask its server for another piece.
internal class AvPictures(scope: CoroutineScope) {
    val picture = MutableStateFlow<VideoThumbnail?>(null)

    // Only the newest spot asked for is read, so a quick drag does not leave a line of old ones.
    private val asks = Channel<Pair<PlayerMedia, Long>>(Channel.CONFLATED)
    private var maker: AVAssetImageGenerator? = null
    private var madeFor: String? = null

    init {
        scope.launch(Dispatchers.IO) { for ((media, at) in asks) read(media, at) }
    }

    fun ask(media: PlayerMedia?, positionMs: Long) {
        if (media != null) asks.trySend(media to positionMs)
    }

    fun forget() {
        picture.value = null
    }

    private fun read(media: PlayerMedia, at: Long) {
        val address = media.url.substringBefore('?')
        if (media.type == "hls" || media.type == "dash" || address.endsWith(".m3u8")) return
        if (madeFor != media.url) {
            madeFor = media.url
            val url = NSURL.URLWithString(media.url) ?: return
            val asset = AVURLAsset(uRL = url, options = mapOf("AVURLAssetHTTPHeaderFieldsKey" to media.headers))
            maker = AVAssetImageGenerator(asset = asset).apply {
                maximumSize = CGSizeMake(ThumbWidth, ThumbWidth)
                appliesPreferredTrackTransform = true
            }
        }
        val image = maker?.copyCGImageAtTime(CMTimeMakeWithSeconds(at / 1000.0, 600), null, null) ?: return
        val bytes = UIImagePNGRepresentation(UIImage.imageWithCGImage(image))?.toByteArray()
        CGImageRelease(image)
        if (bytes != null) picture.value = VideoThumbnail(at, Image.makeFromEncoded(bytes).toComposeImageBitmap())
    }
}

// The picture of the video that shows now as a PNG. The way out for pictures is opened only for this, and the video is set to its own place again so a paused one gives its picture too.
internal suspend fun AVPlayer.pictureNow(): ByteArray? {
    val item = currentItem ?: return null
    val output = AVPlayerItemVideoOutput(
        pixelBufferAttributes = mapOf("PixelFormatType" to kCVPixelFormatType_32BGRA.toInt()),
    )
    item.addOutput(output)
    try {
        val zero = CMTimeMakeWithSeconds(0.0, 600)
        if (rate == 0f) seekToTime(currentTime(), zero, zero)
        repeat(PictureTries) {
            val buffer = output.copyPixelBufferForItemTime(item.currentTime(), null)
            if (buffer != null) {
                val picture = CIImage.imageWithCVPixelBuffer(buffer)
                val drawn = CIContext.context().createCGImage(picture, picture.extent)
                CVPixelBufferRelease(buffer)
                val bytes = drawn?.let { UIImagePNGRepresentation(UIImage.imageWithCGImage(it))?.toByteArray() }
                drawn?.let { CGImageRelease(it) }
                return bytes
            }
            delay(PictureStepMs.milliseconds)
        }
        return null
    } finally {
        item.removeOutput(output)
    }
}
