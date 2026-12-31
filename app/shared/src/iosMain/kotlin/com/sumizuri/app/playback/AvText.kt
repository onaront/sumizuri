@file:OptIn(ExperimentalForeignApi::class)

package com.sumizuri.app.playback

import com.sumizuri.app.data.model.player.SubtitleBackground
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.*

// How the system draws the subtitles of the video: size, color, bold, and the edge or the box behind the letters.
internal fun textRules(style: SubtitleStyle): List<AVTextStyleRule> {
    fun channel(shift: Int) = ((style.color shr shift) and 0xFF) / 255.0
    val marks = mutableMapOf<Any?, Any?>(
        "ForegroundColorARGB" to listOf(channel(24), channel(16), channel(8), channel(0)),
        "BaseFontSizePercentageRelativeToVideoHeight" to style.sizeSp * 0.26,
        "BoldStyle" to style.bold,
    )
    when (style.background) {
        SubtitleBackground.Box -> marks["CharacterBackgroundColorARGB"] = listOf(0.7, 0.0, 0.0, 0.0)
        SubtitleBackground.Outline -> marks["EdgeStyle"] = "Uniform"
        SubtitleBackground.None -> marks["EdgeStyle"] = "None"
    }
    return listOfNotNull(AVTextStyleRule.textStyleRuleWithTextMarkupAttributes(marks))
}
