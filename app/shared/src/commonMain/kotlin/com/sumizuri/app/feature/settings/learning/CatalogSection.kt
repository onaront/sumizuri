package com.sumizuri.app.feature.settings.learning

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.learning.Catalog
import com.sumizuri.app.data.learning.LearningState
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.dialog.AppDialog
import com.sumizuri.app.ui.kit.setting.SettingsSection
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.language.stringResource

@Composable
internal fun CatalogSection(state: LearningState, model: LearningViewModel) {
    SettingsSection(Res.string.learn_catalog, Res.string.learn_catalog_hint) {
        for (source in Catalog.entries) {
            val installed = state.books.firstOrNull { it.source == source.file }
            padded {
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(source.label, style = MaterialTheme.typography.titleSmall)
                        if (model.current == source.file) Text(stringResource(Res.string.learn_current))
                    }
                    TextButton({ model.download(source, installed?.revision) }, enabled = !model.busy) {
                        Text(
                            stringResource(
                                if (installed ==
                                    null
                                ) {
                                    Res.string.learn_install
                                } else {
                                    Res.string.learn_update
                                },
                            ),
                        )
                    }
                }
            }
        }
        row {
            SwitchSetting(Res.string.learn_auto, state.settings.autoUpdate, { on ->
                model.change { it.copy(autoUpdate = on) }
            }, Res.string.learn_auto_hint, enabled = !model.busy)
        }
    }
}

@Composable
internal fun categoryNames(categories: String) = categories
    .split(",")
    .mapNotNull { code ->
        when (code) {
            "term" -> stringResource(Res.string.learn_terms)
            "kanji" -> stringResource(Res.string.learn_kanji)
            "freq" -> stringResource(Res.string.learn_frequency)
            "pitch" -> stringResource(Res.string.learn_pitch)
            else -> null
        }
    }.joinToString()

@Composable
internal fun Attribution(text: String) {
    var visible by remember { mutableStateOf(false) }
    TextButton({ visible = !visible }) { Text(stringResource(Res.string.learn_credits)) }
    if (visible) Text(text, style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun TransferDialog(transfer: LearningViewModel.Transfer, cancel: () -> Unit) {
    AppDialog(
        onDismissRequest = cancel,
        title = {
            Text(
                stringResource(
                    if (transfer.importing) Res.string.learn_importing else Res.string.learn_downloading,
                    transfer.name,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (transfer.percent > 0) {
                    LinearProgressIndicator({ transfer.percent / 100f }, Modifier.fillMaxWidth())
                    Text("${transfer.percent}%")
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { TextButton(cancel) { Text(stringResource(Res.string.cancel)) } },
    )
}
