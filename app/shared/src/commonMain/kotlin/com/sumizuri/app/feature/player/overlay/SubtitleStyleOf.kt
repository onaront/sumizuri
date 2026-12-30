package com.sumizuri.app.feature.player.overlay

import com.sumizuri.app.data.model.player.PlayerPrefs
import com.sumizuri.app.playback.SubtitleFonts
import com.sumizuri.app.playback.SubtitleStyle

// How the subtitles look for these choices.
internal fun PlayerPrefs.subtitleStyle() = SubtitleStyle(
    sizeSp = subtitleSize,
    color = subtitleColor,
    background = subtitleBackground,
    bold = subtitleBold,
    raise = subtitleRaise,
    font = subtitleFont.ifBlank { null }?.let { SubtitleFonts.pathOf(it) },
    styled = styledSubtitles,
)
