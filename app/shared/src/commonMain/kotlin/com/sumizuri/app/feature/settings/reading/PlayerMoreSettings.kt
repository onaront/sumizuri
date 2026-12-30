package com.sumizuri.app.feature.settings.reading

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.model.player.AudioPreference
import com.sumizuri.app.data.model.player.DataSaver
import com.sumizuri.app.data.model.player.PlayerPrefs
import com.sumizuri.app.data.model.player.Sharpness
import com.sumizuri.app.playback.LanguageCodes
import com.sumizuri.app.playback.loudPlayer
import com.sumizuri.app.playback.touchPlayer
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.display_percent
import com.sumizuri.app.shared.resources.player_audio_any
import com.sumizuri.app.shared.resources.player_audio_dub
import com.sumizuri.app.shared.resources.player_audio_sub
import com.sumizuri.app.shared.resources.player_buffer_minutes
import com.sumizuri.app.shared.resources.player_buffer_usual
import com.sumizuri.app.shared.resources.player_countdown_none
import com.sumizuri.app.shared.resources.player_group_loading
import com.sumizuri.app.shared.resources.player_group_next
import com.sumizuri.app.shared.resources.player_group_sound
import com.sumizuri.app.shared.resources.player_hide_never
import com.sumizuri.app.shared.resources.player_saver_always
import com.sumizuri.app.shared.resources.player_saver_metered
import com.sumizuri.app.shared.resources.player_set_audio_pref
import com.sumizuri.app.shared.resources.player_set_auto_next
import com.sumizuri.app.shared.resources.player_set_auto_next_hint
import com.sumizuri.app.shared.resources.player_set_buffer
import com.sumizuri.app.shared.resources.player_set_countdown
import com.sumizuri.app.shared.resources.player_set_data_saver
import com.sumizuri.app.shared.resources.player_set_data_saver_hint
import com.sumizuri.app.shared.resources.player_set_even_sound
import com.sumizuri.app.shared.resources.player_set_even_sound_hint
import com.sumizuri.app.shared.resources.player_set_fillers
import com.sumizuri.app.shared.resources.player_set_fillers_hint
import com.sumizuri.app.shared.resources.player_set_language_none
import com.sumizuri.app.shared.resources.player_set_loudest
import com.sumizuri.app.shared.resources.player_set_loudest_hint
import com.sumizuri.app.shared.resources.player_set_pass_fillers
import com.sumizuri.app.shared.resources.player_set_pass_fillers_hint
import com.sumizuri.app.shared.resources.player_set_prepare_next
import com.sumizuri.app.shared.resources.player_set_prepare_next_hint
import com.sumizuri.app.shared.resources.player_set_sharpness
import com.sumizuri.app.shared.resources.player_set_sound_add
import com.sumizuri.app.shared.resources.player_set_sound_languages
import com.sumizuri.app.shared.resources.player_set_sound_languages_hint
import com.sumizuri.app.shared.resources.player_set_sound_remove
import com.sumizuri.app.shared.resources.player_set_widest
import com.sumizuri.app.shared.resources.player_set_widest_hint
import com.sumizuri.app.shared.resources.player_sharp_light
import com.sumizuri.app.shared.resources.player_sharp_medium
import com.sumizuri.app.shared.resources.player_sharp_strong
import com.sumizuri.app.shared.resources.player_unit_seconds
import com.sumizuri.app.shared.resources.player_widest_window
import com.sumizuri.app.ui.kit.art.InkTonalButton
import com.sumizuri.app.ui.kit.input.OptionsMenu
import com.sumizuri.app.ui.kit.scroll.DragReorderColumn
import com.sumizuri.app.ui.kit.setting.ChoiceSetting
import com.sumizuri.app.ui.kit.setting.IconSpace
import com.sumizuri.app.ui.kit.setting.SettingName
import com.sumizuri.app.ui.kit.setting.SettingsRows
import com.sumizuri.app.ui.kit.setting.SettingsSection
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.kit.setting.settingIconOf
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.text.languageName
import org.jetbrains.compose.resources.StringResource

private fun saverName(saver: DataSaver): StringResource = when (saver) {
    DataSaver.Off -> Res.string.player_set_language_none
    DataSaver.Metered -> Res.string.player_saver_metered
    DataSaver.Always -> Res.string.player_saver_always
}

private fun sharpName(sharpness: Sharpness): StringResource = when (sharpness) {
    Sharpness.Off -> Res.string.player_set_language_none
    Sharpness.Light -> Res.string.player_sharp_light
    Sharpness.Medium -> Res.string.player_sharp_medium
    Sharpness.Strong -> Res.string.player_sharp_strong
}

// The group of the sound: dubbed or not, the languages in the order they are wanted, and how loud it can be.
@Composable
internal fun PlayerSoundSettings(prefs: PlayerPrefs, change: ((PlayerPrefs) -> PlayerPrefs) -> Unit) {
    SettingsSection(Res.string.player_group_sound) {
        padded {
            ChoiceSetting(Res.string.player_set_audio_pref, AudioPreference.entries, prefs.audioPreference, {
                stringResource(
                    when (it) {
                        AudioPreference.Any -> Res.string.player_audio_any
                        AudioPreference.Sub -> Res.string.player_audio_sub
                        AudioPreference.Dub -> Res.string.player_audio_dub
                    },
                )
            }) { value -> change { it.copy(audioPreference = value) } }
        }
        padded { SoundLanguages(prefs.soundLanguages) { picked -> change { it.copy(soundLanguages = picked) } } }
        if (loudPlayer) {
            padded {
                ChoiceSetting(Res.string.player_set_loudest, PlayerPrefs.Loudest, prefs.loudest, {
                    stringResource(Res.string.display_percent, it)
                }, hint = Res.string.player_set_loudest_hint) { most -> change { it.copy(loudest = most) } }
            }
            padded {
                SwitchSetting(Res.string.player_set_even_sound, prefs.evenSound, { on ->
                    change { it.copy(evenSound = on) }
                }, Res.string.player_set_even_sound_hint)
            }
        }
    }
}

// The languages the sound is wanted in, dragged into the order they are wanted, with a menu of the ones that can be added.
@Composable
private fun SoundLanguages(picked: List<String>, onChange: (List<String>) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SettingName(
            stringResource(Res.string.player_set_sound_languages),
            stringResource(Res.string.player_set_sound_languages_hint),
            settingIconOf(Res.string.player_set_sound_languages),
            Modifier.fillMaxWidth(),
        )
        DragReorderColumn(picked, { it }, onChange, gap = 2.dp) { language, _, handle, rowModifier ->
            Row(
                rowModifier.fillMaxWidth().padding(start = IconSpace),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.DragHandle, null, handle.padding(end = 12.dp), MaterialTheme.colorScheme.outline)
                Text(languageName(language), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                IconButton({ onChange(picked - language) }) {
                    Icon(Icons.Outlined.Close, stringResource(Res.string.player_set_sound_remove))
                }
            }
        }
        val left = LanguageCodes.offered - picked.toSet()
        if (left.isNotEmpty()) {
            Box(Modifier.padding(start = IconSpace)) {
                InkTonalButton({ adding = true }) {
                    Icon(Icons.Outlined.Add, null, Modifier.padding(end = 8.dp))
                    Text(stringResource(Res.string.player_set_sound_add))
                }
                OptionsMenu(left, null, { languageName(it.orEmpty()) }, adding, { adding = false }) { language ->
                    if (language != null) onChange(picked + language)
                }
            }
        }
    }
}

// The group of the network: how much is loaded ahead, and when to use less.
@Composable
internal fun PlayerLoadingSettings(prefs: PlayerPrefs, change: ((PlayerPrefs) -> PlayerPrefs) -> Unit) {
    SettingsSection(Res.string.player_group_loading) {
        padded {
            ChoiceSetting(Res.string.player_set_buffer, PlayerPrefs.Buffers, prefs.bufferSeconds, {
                when {
                    it == 0 -> stringResource(Res.string.player_buffer_usual)
                    it < 60 -> stringResource(Res.string.player_unit_seconds, it)
                    else -> stringResource(Res.string.player_buffer_minutes, it / 60)
                }
            }) { seconds -> change { it.copy(bufferSeconds = seconds) } }
        }
        padded {
            ChoiceSetting(Res.string.player_set_data_saver, DataSaver.entries, prefs.dataSaver, {
                stringResource(saverName(it))
            }, hint = Res.string.player_set_data_saver_hint) { saver -> change { it.copy(dataSaver = saver) } }
        }
    }
}

// The group of what plays next: by itself or not, how it is counted down, and which episodes are passed over.
@Composable
internal fun PlayerNextSettings(prefs: PlayerPrefs, change: ((PlayerPrefs) -> PlayerPrefs) -> Unit) {
    SettingsSection(Res.string.player_group_next) {
        padded {
            SwitchSetting(Res.string.player_set_auto_next, prefs.autoNext, { on ->
                change { it.copy(autoNext = on) }
            }, Res.string.player_set_auto_next_hint)
        }
        if (prefs.autoNext) {
            padded {
                ChoiceSetting(Res.string.player_set_countdown, PlayerPrefs.Countdowns, prefs.nextCountdown, {
                    if (it == 0) {
                        stringResource(Res.string.player_countdown_none)
                    } else {
                        stringResource(Res.string.player_unit_seconds, it)
                    }
                }) { seconds -> change { it.copy(nextCountdown = seconds) } }
            }
        }
        padded {
            SwitchSetting(Res.string.player_set_prepare_next, prefs.prepareNext, { on ->
                change { it.copy(prepareNext = on) }
            }, Res.string.player_set_prepare_next_hint)
        }
        padded {
            SwitchSetting(Res.string.player_set_fillers, prefs.fillerMarks, { on ->
                change { it.copy(fillerMarks = on) }
            }, Res.string.player_set_fillers_hint)
        }
        if (prefs.fillerMarks) {
            padded {
                SwitchSetting(Res.string.player_set_pass_fillers, prefs.passFillers, { on ->
                    change { it.copy(passFillers = on) }
                }, Res.string.player_set_pass_fillers_hint)
            }
        }
    }
}

// The rows of the picture a computer has on top of the others.
internal fun SettingsRows.computerPicture(prefs: PlayerPrefs, change: ((PlayerPrefs) -> PlayerPrefs) -> Unit) {
    if (touchPlayer) return
    padded {
        ChoiceSetting(Res.string.player_set_sharpness, Sharpness.entries, prefs.sharpness, {
            stringResource(sharpName(it))
        }) { sharpness -> change { it.copy(sharpness = sharpness) } }
    }
    padded {
        ChoiceSetting(Res.string.player_set_widest, PlayerPrefs.Widest, prefs.widestPicture, {
            when (it) {
                0 -> stringResource(Res.string.player_widest_window)
                3840 -> "4K"
                else -> "${it * 9 / 16}p"
            }
        }, hint = Res.string.player_set_widest_hint) { widest -> change { it.copy(widestPicture = widest) } }
    }
}
