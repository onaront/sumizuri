package com.sumizuri.app.feature.settings.learning

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.feature.learning.Pod
import com.sumizuri.app.feature.learning.hasAnkiMobile
import com.sumizuri.app.feature.learning.hoshiAvailable
import com.sumizuri.app.feature.learning.validAudioSource
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.input.ActionButton
import com.sumizuri.app.ui.kit.input.AppTextField
import com.sumizuri.app.ui.kit.setting.ChoiceSetting
import com.sumizuri.app.ui.kit.setting.SettingsSection
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.language.stringResource

@Composable
internal fun PopupSettings(profile: LearningProfile, model: LearningViewModel) {
    SettingsSection(Res.string.learn_layout) {
        padded {
            ChoiceSetting(Res.string.learn_width, listOf(340, 430, 480, 680), profile.width, {
                stringResource(
                    when (it) {
                        340 -> Res.string.learn_narrow
                        430 -> Res.string.hoshi_default
                        680 -> Res.string.learn_wide
                        else -> Res.string.learn_regular
                    },
                )
            }) { width -> model.edit { it.copy(width = width) } }
        }
        padded {
            ChoiceSetting(
                Res.string.hoshi_height,
                listOf(280, 360, 460, 560),
                profile.popupHeight,
                { it.toString() },
            ) { height ->
                model.edit { it.copy(popupHeight = height) }
            }
        }
        padded {
            ChoiceSetting(
                Res.string.hoshi_opacity,
                listOf(70, 80, 90, 100),
                profile.popupOpacity,
                { "$it%" },
            ) { opacity ->
                model.edit { it.copy(popupOpacity = opacity) }
            }
        }
        if (hoshiAvailable) {
            row {
                SwitchSetting(Res.string.hoshi_renderer, profile.hoshi, { enabled ->
                    model.edit { it.copy(hoshi = enabled) }
                }, Res.string.hoshi_hint, enabled = !model.busy)
            }
        }
        if (hasAnkiMobile && profile.hoshi) {
            padded {
                var deck by remember(profile.name, profile.ankiDeck) { mutableStateOf(profile.ankiDeck) }
                Column {
                    AppTextField(
                        deck,
                        { deck = it.take(120) },
                        singleLine = true,
                        label = { Text(stringResource(Res.string.hoshi_deck)) },
                    )
                    Text(stringResource(Res.string.hoshi_deck_hint))
                    ActionButton(
                        Res.string.hoshi_deck_save,
                        { model.edit { it.copy(ankiDeck = deck.trim()) } },
                        enabled = !model.busy && deck.trim() != profile.ankiDeck,
                    )
                }
            }
        }
        padded {
            ChoiceSetting(Res.string.learn_place, Placement.entries, profile.placement, {
                stringResource(
                    when (it) {
                        Placement.Top -> Res.string.learn_top
                        Placement.Center -> Res.string.learn_center
                        Placement.Bottom -> Res.string.learn_bottom
                    },
                )
            }) { position -> model.edit { it.copy(placement = position) } }
        }
        padded {
            ChoiceSetting(Res.string.learn_appearance, Appearance.entries, profile.appearance, {
                stringResource(
                    when (it) {
                        Appearance.System -> Res.string.learn_system
                        Appearance.Light -> Res.string.learn_light
                        Appearance.Dark -> Res.string.learn_dark
                        Appearance.Ink -> Res.string.learn_ink
                    },
                )
            }) { appearance -> model.edit { it.copy(appearance = appearance) } }
        }
        row {
            SwitchSetting(Res.string.learn_mean, profile.averageFrequency, { on ->
                model.edit { it.copy(averageFrequency = on) }
            }, enabled = !model.busy && profile.frequency)
        }
    }
    val options = listOf("", Pod, "custom")
    var choice by remember(profile.name, profile.audio) {
        mutableStateOf(
            if (profile.audio in
                options
            ) {
                profile.audio
            } else {
                "custom"
            },
        )
    }
    var template by remember(
        profile.name,
    ) { mutableStateOf(profile.audio.takeIf { it.startsWith("https://") }.orEmpty()) }
    SettingsSection(Res.string.learn_audio, Res.string.learn_audio_help) {
        padded {
            ChoiceSetting(Res.string.learn_audio, options, choice, {
                when (it) {
                    "" -> stringResource(Res.string.learn_off)
                    Pod -> Pod
                    else -> stringResource(Res.string.learn_audio_custom)
                }
            }) { value ->
                if (!model.busy) {
                    choice = value
                    if (value != "custom") model.edit { it.copy(audio = value) }
                }
            }
        }
        if (choice == "custom") {
            padded {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(
                        template,
                        { template = it.trim() },
                        Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(Res.string.learn_audio_address)) },
                    )
                    ActionButton(
                        Res.string.learn_audio_save,
                        { model.edit { it.copy(audio = template) } },
                        enabled = !model.busy && template != profile.audio && validAudioSource(template),
                    )
                }
            }
        }
    }
}
