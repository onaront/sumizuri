package com.sumizuri.app.feature.settings.reading

import com.sumizuri.app.shared.resources.player_set_styled
import com.sumizuri.app.shared.resources.player_set_styled_hint
import com.sumizuri.app.shared.resources.player_color_own
import com.sumizuri.app.shared.resources.player_set_font
import com.sumizuri.app.shared.resources.player_font_usual
import com.sumizuri.app.shared.resources.player_font_add
import com.sumizuri.app.shared.resources.player_font_bad
import com.sumizuri.app.shared.resources.player_font_add_hint
import com.sumizuri.app.shared.resources.player_font_remove
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layoutId
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.sumizuri.app.playback.SubtitleFonts
import com.sumizuri.app.playback.fontFamilyOf
import com.sumizuri.app.feature.theme.panel.ColorPicker
import com.sumizuri.app.ui.kit.input.FileKind
import com.sumizuri.app.ui.kit.input.rememberFilePicker
import com.sumizuri.app.ui.kit.setting.FillsRow
import com.sumizuri.app.ui.kit.setting.SettingIcon
import com.sumizuri.app.ui.kit.setting.SettingRow
import com.sumizuri.app.ui.kit.setting.SliderSetting
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumizuri.app.data.model.player.PlayerPrefs
import com.sumizuri.app.data.model.player.SubtitleBackground
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.player_bg_box
import com.sumizuri.app.shared.resources.player_bg_none
import com.sumizuri.app.shared.resources.player_bg_outline
import com.sumizuri.app.shared.resources.player_color_cyan
import com.sumizuri.app.shared.resources.player_color_green
import com.sumizuri.app.shared.resources.player_color_white
import com.sumizuri.app.shared.resources.player_color_yellow
import com.sumizuri.app.shared.resources.player_group_subtitles
import com.sumizuri.app.shared.resources.player_set_language
import com.sumizuri.app.shared.resources.player_set_language_none
import com.sumizuri.app.shared.resources.player_set_show_subtitles
import com.sumizuri.app.shared.resources.player_set_sub_background
import com.sumizuri.app.shared.resources.player_set_sub_bold
import com.sumizuri.app.shared.resources.player_set_sub_color
import com.sumizuri.app.shared.resources.player_set_sub_position
import com.sumizuri.app.shared.resources.player_set_sub_size
import com.sumizuri.app.shared.resources.player_sub_preview
import com.sumizuri.app.ui.kit.setting.ChoiceSetting
import com.sumizuri.app.ui.kit.setting.SettingsSection
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.text.languageName
import com.sumizuri.app.ui.theme.FixedColors
import org.jetbrains.compose.resources.StringResource
import com.sumizuri.app.ui.language.stringResource

// The languages a person can ask for first, and nothing for no choice.
private val Languages = listOf("", "en", "ja", "es", "pt", "fr", "de", "it", "ru", "ar", "id", "vi", "th", "tr", "zh", "ko")

private val ColorNames = listOf(Res.string.player_color_white, Res.string.player_color_yellow, Res.string.player_color_cyan, Res.string.player_color_green)

private fun backgroundName(background: SubtitleBackground): StringResource = when (background) {
    SubtitleBackground.None -> Res.string.player_bg_none
    SubtitleBackground.Outline -> Res.string.player_bg_outline
    SubtitleBackground.Box -> Res.string.player_bg_box
}

// The group of the subtitles: a line that shows how they will look, then the size, color, style, weight and place of the letters, and which subtitle to turn on.
@Composable
internal fun PlayerSubtitleSettings(prefs: PlayerPrefs, change: ((PlayerPrefs) -> PlayerPrefs) -> Unit) {
    SettingsSection(Res.string.player_group_subtitles) {
        padded { SubtitlePreview(prefs) }
        padded {
            SliderSetting(
                Res.string.player_set_sub_size,
                prefs.subtitleSize.toFloat(),
                PlayerPrefs.SubtitleRange.first.toFloat()..PlayerPrefs.SubtitleRange.last.toFloat(),
                { it.roundToInt().toString() },
            ) { size -> change { it.copy(subtitleSize = size.roundToInt()) } }
        }
        padded { SubtitleColor(prefs.subtitleColor) { color -> change { it.copy(subtitleColor = color) } } }
        padded { SubtitleFont(prefs.subtitleFont) { font -> change { it.copy(subtitleFont = font) } } }
        padded { ChoiceSetting(Res.string.player_set_sub_background, SubtitleBackground.entries, prefs.subtitleBackground, { stringResource(backgroundName(it)) }) { value -> change { it.copy(subtitleBackground = value) } } }
        padded { SwitchSetting(Res.string.player_set_sub_bold, prefs.subtitleBold, { on -> change { it.copy(subtitleBold = on) } }) }
        padded {
            SliderSetting(
                Res.string.player_set_sub_position,
                prefs.subtitleRaise.toFloat(),
                PlayerPrefs.SubtitleRoom.first.toFloat()..PlayerPrefs.SubtitleRoom.last.toFloat(),
                { it.roundToInt().toString() },
            ) { raise -> change { it.copy(subtitleRaise = raise.roundToInt()) } }
        }
        padded {
            SwitchSetting(Res.string.player_set_styled, prefs.styledSubtitles, { on ->
                change { it.copy(styledSubtitles = on) }
            }, Res.string.player_set_styled_hint)
        }
        padded { SubtitleKeyRow() }
        padded { SwitchSetting(Res.string.player_set_show_subtitles, prefs.showSubtitles, { on -> change { it.copy(showSubtitles = on) } }) }
        padded { ChoiceSetting(Res.string.player_set_language, Languages, prefs.subtitleLanguage, { if (it.isEmpty()) stringResource(Res.string.player_set_language_none) else languageName(it) }) { language -> change { it.copy(subtitleLanguage = language) } } }
    }
}

// The color of the letters: one of the usual ones, or any other from the picker that opens under it.
@Composable
private fun SubtitleColor(color: Long, onPick: (Long) -> Unit) {
    var own by remember { mutableStateOf(color !in PlayerPrefs.SubtitleColors) }
    Column(Modifier.fillMaxWidth().layoutId(FillsRow)) {
        ChoiceSetting(
            Res.string.player_set_sub_color,
            ColorNames.indices.toList() + ColorNames.size,
            if (own) ColorNames.size else PlayerPrefs.SubtitleColors.indexOf(color).coerceAtLeast(0),
            { stringResource(ColorNames.getOrElse(it) { Res.string.player_color_own }) },
        ) { place ->
            own = place == ColorNames.size
            if (!own) onPick(PlayerPrefs.SubtitleColors[place])
        }
        if (own) {
            Box(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                ColorPicker(
                    Color(color),
                    {},
                    { onPick(it.toArgb().toLong() and 0xFFFFFFFFL) },
                    {
                        own = false
                        onPick(PlayerPrefs.SubtitleColors.first())
                    },
                )
            }
        }
    }
}

// The letters: the usual ones, or a font file the person added, which can be taken out again.
@Composable
private fun SubtitleFont(font: String, onPick: (String) -> Unit) {
    var fonts by remember { mutableStateOf(SubtitleFonts.names()) }
    var bad by remember { mutableStateOf(false) }
    val add = rememberFilePicker(FileKind.Fonts) { file ->
        val name = SubtitleFonts.add(file)
        bad = name == null
        fonts = SubtitleFonts.names()
        if (name != null) onPick(name)
    }
    Column(Modifier.fillMaxWidth().layoutId(FillsRow)) {
        if (fonts.isNotEmpty()) {
            ChoiceSetting(Res.string.player_set_font, listOf("") + fonts, font.takeIf { it in fonts }.orEmpty(), {
                if (it.isEmpty()) stringResource(Res.string.player_font_usual) else it.substringBeforeLast('.')
            }, onSelect = onPick)
        }
        SettingRow(
            stringResource(Res.string.player_font_add),
            subtitle = stringResource(if (bad) Res.string.player_font_bad else Res.string.player_font_add_hint),
            leading = { SettingIcon(Icons.Outlined.FontDownload) },
            trailing = {
                if (font in fonts) {
                    IconButton({
                        SubtitleFonts.remove(font)
                        fonts = SubtitleFonts.names()
                        onPick("")
                    }) { Icon(Icons.Outlined.DeleteOutline, stringResource(Res.string.player_font_remove)) }
                }
            },
            onClick = add,
        )
    }
}

// A sample line over a dark picture, drawn with the look that was chosen.
@Composable
private fun SubtitlePreview(prefs: PlayerPrefs) {
    // The still is a small screen, so the room under the line is halved.
    val raise = prefs.subtitleRaise / 2
    val letters = remember(prefs.subtitleFont) { SubtitleFonts.pathOf(prefs.subtitleFont)?.let { fontFamilyOf(it) } }
    val box = prefs.subtitleBackground == SubtitleBackground.Box
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(FixedColors.VideoStill),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(
            stringResource(Res.string.player_sub_preview),
            Modifier.padding(bottom = (8 + raise).dp).then(if (box) Modifier.background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 6.dp) else Modifier),
            color = Color(prefs.subtitleColor),
            fontSize = prefs.subtitleSize.sp,
            fontFamily = letters,
            fontWeight = if (prefs.subtitleBold) FontWeight.Bold else FontWeight.Medium,
            style = TextStyle(shadow = if (prefs.subtitleBackground == SubtitleBackground.Outline) Shadow(Color.Black, Offset(0f, 0f), 8f) else null),
        )
    }
}
