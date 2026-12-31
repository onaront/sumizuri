@file:OptIn(ExperimentalForeignApi::class)

package com.sumizuri.app.playback

import com.sumizuri.app.core.log.AppLog
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.AVFoundation.AVAsset
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVMediaTypeAudio
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMutableComposition
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.addMutableTrackWithMediaType
import platform.AVFoundation.duration
import platform.AVFoundation.preferredTransform
import platform.AVFoundation.tracksWithMediaType
import platform.CoreMedia.CMTimeCompare
import platform.CoreMedia.CMTimeRangeMake
import platform.CoreMedia.kCMPersistentTrackID_Invalid
import platform.CoreMedia.kCMTimeZero
import platform.Foundation.NSURL

// What the player opens for a video, and the sounds put beside it as files, each by its number in there.
internal class AvSource(val asset: AVAsset, val sounds: List<Pair<Int, PlayerTrack>> = emptyList())

// Makes what the player of the system opens for a video. It takes one address and nothing beside it, so a sound kept apart from the picture is put together with it first.
internal class AvSources {
    private val streams = LocalStreams()

    // Whether the address of a video can be opened as it is.
    fun plain(media: PlayerMedia): Boolean = media.pairedAudio == null && media.audios.none { it.url != null } &&
        !(isPlaylist(media.url, media.type) && media.url.startsWith("file:"))

    // The address as it is, or null when it is not one.
    fun open(media: PlayerMedia): AvSource? = assetAt(media.url, media.headers)?.let { AvSource(it) }

    suspend fun make(media: PlayerMedia): AvSource? {
        if (isPlaylist(media.url, media.type)) {
            return assetAt(streams.addressOf(media) ?: media.url, media.headers)?.let { AvSource(it) }
        }
        val sounds = (listOfNotNull(media.pairedAudio) + media.audios).filter { it.url != null && !isPlaylist(it.url) }
        val joined = if (sounds.isEmpty()) null else withContext(Dispatchers.IO) { join(media, sounds) }
        return joined ?: open(media)
    }

    // The headers a site wants with its video go in an option the system reads, though it is not documented.
    private fun assetAt(address: String, headers: Map<String, String>): AVURLAsset? =
        NSURL.URLWithString(address)?.let {
            AVURLAsset(uRL = it, options = mapOf("AVURLAssetHTTPHeaderFieldsKey" to headers))
        }

    // A picture that is one file with sounds that are files of their own. The files are read far enough to know their tracks, which waits for the network.
    private fun join(media: PlayerMedia, sounds: List<PlayerTrack>): AvSource? {
        val picture = assetAt(media.url, media.headers) ?: return null
        val shown = picture.first(AVMediaTypeVideo) ?: return null
        val made = AVMutableComposition()

        fun add(from: AVAsset, track: AVAssetTrack, type: String?): Int? {
            val place = made.addMutableTrackWithMediaType(type, kCMPersistentTrackID_Invalid) ?: return null
            // A sound may be a little longer than its picture, and the video ends with the picture.
            val long = if (CMTimeCompare(from.duration, picture.duration) < 0) from.duration else picture.duration
            val zero = kCMTimeZero.readValue()
            if (!place.insertTimeRange(CMTimeRangeMake(zero, long), track, zero, null)) return null
            if (type == AVMediaTypeVideo) place.preferredTransform = track.preferredTransform
            return place.trackID
        }
        add(picture, shown, AVMediaTypeVideo) ?: return null
        val own = if (media.pairedAudio == null) picture.first(AVMediaTypeAudio) else null
        val placed = buildList {
            own?.let { add(picture, it, AVMediaTypeAudio) }?.let { add(it to PlayerTrack("own", "")) }
            for (sound in sounds) {
                val asset = assetAt(sound.url.orEmpty(), media.headers)
                val number = asset?.first(AVMediaTypeAudio)?.let { add(asset, it, AVMediaTypeAudio) }
                if (number !=
                    null
                ) {
                    add(number to sound)
                } else {
                    AppLog.warn("player", "the sound ${sound.label} can not be read")
                }
            }
        }
        return AvSource(made, placed)
    }

    private fun AVAsset.first(type: String?): AVAssetTrack? = tracksWithMediaType(type).firstOrNull() as? AVAssetTrack

    suspend fun wake() = streams.wake()

    fun close() = streams.close()
}
