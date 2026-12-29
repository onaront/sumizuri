package com.sumizuri.app.feature.settings.learning

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.db.title.TitleRow
import com.sumizuri.app.data.learning.LearningSettings
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.dialog.AppDialog
import com.sumizuri.app.ui.kit.input.ActionButton
import com.sumizuri.app.ui.kit.input.AppTextField
import com.sumizuri.app.ui.kit.setting.ChoiceSetting
import com.sumizuri.app.ui.kit.setting.SettingsSection
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.language.stringResource

@Composable
internal fun TitleProfiles(settings: LearningSettings, model: LearningViewModel) {
    var choosing by remember { mutableStateOf(false) }
    val title = model.title
    SettingsSection(Res.string.learn_titles, Res.string.learn_titles_hint) {
        padded { ActionButton(Res.string.learn_choose_title, { choosing = true }, enabled = !model.busy) }
        if (title != null) {
            padded { Text(title.name) }
            row {
                SwitchSetting(Kind.fromCode(title.kind).label, title.kind in settings.media, { enabled ->
                    model.change { it.copy(media = if (enabled) it.media + title.kind else it.media - title.kind) }
                }, Res.string.learn_for_media, enabled = !model.busy)
            }
            padded {
                ChoiceSetting(
                    Res.string.learn_profile_for,
                    listOf("") + settings.profiles.map { it.name },
                    settings.overrides[title.id].orEmpty(),
                    { if (it.isEmpty()) stringResource(Res.string.learn_default) else it },
                ) { name ->
                    model.change {
                        it.copy(
                            overrides = if (name.isEmpty()) {
                                it.overrides - title.id
                            } else {
                                it.overrides +
                                    (title.id to name)
                            },
                        )
                    }
                }
            }
            padded { ActionButton(Res.string.learn_stop_preview, { model.select(null) }, enabled = !model.busy) }
        }
    }
    if (choosing) {
        TitleChooser({ choosing = false }) {
            model.select(it)
            choosing = false
        }
    }
}

@Composable
private fun TitleChooser(dismiss: () -> Unit, pick: (TitleRow) -> Unit) {
    val database = LocalAppContainer.current.database
    val titles by remember(database) { database.titles().observeLibrary() }.collectAsStateWithLifecycle(emptyList())
    var filter by remember { mutableStateOf("") }
    val matches = remember(titles, filter) { titles.filter { it.name.contains(filter, true) } }
    AppDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(Res.string.learn_choose_title)) },
        confirmButton = { TextButton(dismiss) { Text(stringResource(Res.string.cancel)) } },
        text = {
            Column {
                AppTextField(filter, {
                    filter = it
                }, Modifier.fillMaxWidth(), singleLine = true, label = {
                    Text(
                        stringResource(Res.string.learn_filter),
                    )
                })
                if (matches.isEmpty()) Text(stringResource(Res.string.learn_none))
                LazyColumn {
                    items(matches, key = { it.id }) { item ->
                        TextButton(
                            { pick(item) },
                        ) { Text(item.name + " · " + stringResource(Kind.fromCode(item.kind).label)) }
                    }
                }
            }
        },
    )
}
