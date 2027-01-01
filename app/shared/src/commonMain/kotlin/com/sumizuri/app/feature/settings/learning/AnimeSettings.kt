package com.sumizuri.app.feature.settings.learning

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.learning.network.sealOcrKey
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.input.AppTextField
import com.sumizuri.app.ui.kit.setting.*
import com.sumizuri.app.ui.language.stringResource
import org.jetbrains.compose.resources.StringResource

@Composable
internal fun AnimeSettings(settings: LearningSettings, model: LearningViewModel) = key(settings.active) {
    val kind = Kind.Anime.code
    val options = settings.profile.anime
    fun save(value: AnimeOptions) = model.edit { it.copy(anime = value) }
    SettingsSection(Res.string.anime_study) {
        row {
            SwitchSetting(Res.string.anime_enable, kind in settings.media, { on ->
                model.change { it.copy(media = if (on) it.media + kind else it.media - kind) }
            }, Res.string.anime_hint, enabled = !model.busy)
        }
        padded {
            Column {
                ChoiceSetting(
                    Res.string.anime_primary_size,
                    listOf(16, 19, 23, 28, 34, 40),
                    options.primarySize,
                    { "$it sp" },
                ) {
                    save(options.copy(primarySize = it))
                }
                ChoiceSetting(
                    Res.string.anime_second_size,
                    listOf(13, 17, 20, 24, 28, 34),
                    options.secondarySize,
                    { "$it sp" },
                ) {
                    save(options.copy(secondarySize = it))
                }
                SwitchSetting(Res.string.anime_second_top, options.secondaryTop, {
                    save(options.copy(secondaryTop = it))
                }, enabled = !model.busy)
                if (options.jimaku.isNotBlank()) {
                    SwitchSetting(Res.string.anime_auto, options.autoJimaku, {
                        save(options.copy(autoJimaku = it))
                    }, enabled = !model.busy)
                }
                AnimeToken(Res.string.anime_jimaku, options.jimaku, !model.busy) { save(options.copy(jimaku = it)) }
                AnimeToken(
                    Res.string.anime_jiten,
                    options.jiten,
                    !model.busy,
                ) { save(options.copy(jiten = it, colorJiten = false)) }
                if (options.jiten.isNotBlank()) {
                    SwitchSetting(Res.string.anime_jiten_enable, options.colorJiten, {
                        save(options.copy(colorJiten = it))
                    }, Res.string.anime_jiten_hint, enabled = !model.busy)
                    SwitchSetting(
                        Res.string.anime_one,
                        options.iPlusOne,
                        { save(options.copy(iPlusOne = it)) },
                        enabled = !model.busy,
                    )
                }
                var address by remember(options.connect) { mutableStateOf(options.connect) }
                var deck by remember(options.deck) { mutableStateOf(options.deck) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(Res.string.anime_connect_hint))
                    AppTextField(
                        address,
                        { address = it.trim().take(400) },
                        singleLine = true,
                        label = { Text("AnkiConnect") },
                    )
                    AppTextField(
                        deck,
                        { deck = it.take(100) },
                        singleLine = true,
                        label = { Text(stringResource(Res.string.anime_deck)) },
                    )
                    TextButton(
                        { save(options.copy(connect = address, deck = deck.trim())) },
                        enabled =
                        !model.busy && deck.isNotBlank() && (address.isEmpty() || validAnkiAddress(address)),
                    ) {
                        Text(stringResource(Res.string.anime_apply))
                    }
                    SwitchSetting(Res.string.anime_picture, options.screenshot, {
                        save(options.copy(screenshot = it))
                    }, enabled = !model.busy)
                    if (canClip) {
                        SwitchSetting(Res.string.anime_clip, options.clip, {
                            save(options.copy(clip = it))
                        }, enabled = !model.busy)
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimeToken(label: StringResource, stored: String, enabled: Boolean, save: (String) -> Unit) {
    var input by remember(stored) { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    AppTextField(input, {
        input = it.trim().take(1024)
    }, singleLine = true, secret = true, label = { Text(stringResource(label)) })
    Row {
        TextButton({
            val sealed = runCatching { sealOcrKey(input) }.getOrNull()
            failed = sealed == null
            if (sealed != null) {
                save(sealed)
                input = ""
            }
        }, enabled = enabled && input.isNotBlank()) { Text(stringResource(Res.string.anime_apply)) }
        if (stored.isNotEmpty()) TextButton({ save("") }, enabled = enabled) { Text(stringResource(Res.string.remove)) }
    }
    if (failed) Text(stringResource(Res.string.ocr_key_error))
}
