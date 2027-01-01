package com.sumizuri.app.playback

import androidx.media3.common.MimeTypes
import androidx.media3.common.text.CueGroup
import com.sumizuri.app.playback.ass.AssNow

private val tags = Regex("\\{[^}]*}")

internal fun CueGroup.caption(ass: AssNow?) = ass?.events?.joinToString("\n") {
    it.text.replace(tags, "").replace("\\N", "\n")
} ?: cues.mapNotNull { it.text?.toString() }.joinToString("\n")

// The kind of a subtitle file, from the format the source named or else from the end of its address.
internal fun subtitleMime(address: String): String {
    val clean = address.substringBefore('?').lowercase()
    return when {
        clean.endsWith("vtt") || clean == "webvtt" -> MimeTypes.TEXT_VTT
        clean.endsWith("ass") || clean.endsWith("ssa") -> MimeTypes.TEXT_SSA
        clean.endsWith("ttml") || clean.endsWith("xml") -> MimeTypes.APPLICATION_TTML
        else -> MimeTypes.APPLICATION_SUBRIP
    }
}
