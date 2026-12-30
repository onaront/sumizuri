package com.sumizuri.app.playback.cast

import com.sumizuri.app.playback.PlayerMedia

internal class VideoKind(val type: String, val pieces: Boolean = false, val silent: Boolean = false)

// What a video is, by its first bytes, as neither the name nor the word of a site can be relied on.
internal fun CastRelay.kindOf(url: String, media: PlayerMedia): VideoKind {
    val (told, bytes) = peek(url, media.headers) ?: (null to ByteArray(0))
    val text = bytes.decodeToString()
    return when {
        text.trimStart('\uFEFF', ' ', '\n', '\r').startsWith("#EXTM3U") -> VideoKind(HlsType, "#EXT-X-MAP" in text)
        "<MPD" in text -> VideoKind(DashType)
        text.isEmpty() && media.type == "hls" -> VideoKind(HlsType)
        text.isEmpty() && media.type == "dash" -> VideoKind(DashType)
        told?.startsWith("video/") == true -> VideoKind(told.substringBefore(';'))
        else -> VideoKind(typeOf(url.substringBefore('?')))
    }
}
