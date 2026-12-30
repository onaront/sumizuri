package com.sumizuri.app.playback.cast

import com.sumizuri.app.playback.SubtitleCue
import com.sumizuri.app.playback.SubtitleParser
import com.sumizuri.app.playback.hls.HlsPlaylist

private val UriValue = Regex("""URI="([^"]*)"""")
private val DashAddress = Regex("""(<BaseURL[^>]*>\s*|(?:media|initialization|sourceURL)=")(https?://[^<"]*)""")

// A playlist with each address in it changed, so the device asks for every part where this one says.
internal fun redirectHls(text: String, base: String, to: (String) -> String): String =
    text.lines().joinToString("\n") { line ->
        when {
            line.isBlank() -> line

            line.startsWith("#") -> UriValue.replace(line) { found ->
                val address = found.groupValues[1]
                "URI=\"" + to(if (address.startsWith("data:")) address else HlsPlaylist.resolve(base, address)) + "\""
            }

            else -> to(HlsPlaylist.resolve(base, line.trim()))
        }
    }

// A DASH manifest with its whole addresses changed. The ones that build on the address of the manifest need no change, as the parts of an address stay in order.
internal fun redirectDash(text: String, to: (String) -> String): String = DashAddress.replace(text) { found ->
    found.groupValues[1] + to(found.groupValues[2].replace("&amp;", "&")).replace("&", "&amp;")
}

// A playlist that joins a picture and the sound kept in a playlist of its own.
internal fun joinedPlaylist(video: String, sound: String): String = listOf(
    "#EXTM3U",
    "#EXT-X-VERSION:4",
    "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"sound\",NAME=\"Sound\",DEFAULT=YES,AUTOSELECT=YES,URI=\"$sound\"",
    "#EXT-X-STREAM-INF:BANDWIDTH=4000000,AUDIO=\"sound\"",
    video,
    "",
).joinToString("\n")

// A subtitle file of any kind as WebVTT, the only kind such a device reads.
internal fun webVttOf(file: String): String = buildString {
    append("WEBVTT\n")
    for (cue in SubtitleParser.parse(file)) {
        append('\n').append(vttTime(cue)).append('\n')
        append(
            cue.text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;"),
        ).append('\n')
    }
}

private fun vttTime(cue: SubtitleCue) = clock(cue.startMs) + " --> " + clock(cue.endMs)

private fun clock(ms: Long): String {
    fun two(value: Long) = value.toString().padStart(2, '0')
    return two(ms / 3_600_000) + ":" + two(ms / 60_000 % 60) + ":" + two(ms / 1000 % 60) + "." +
        (ms % 1000).toString().padStart(3, '0')
}
