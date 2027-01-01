package com.sumizuri.app.feature.settings.learning

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.learning.LearningSettings
import com.sumizuri.app.data.learning.LearningState
import com.sumizuri.app.data.learning.Trigger
import com.sumizuri.app.feature.learning.LookupPopup
import com.sumizuri.app.feature.settings.JumpSection
import com.sumizuri.app.feature.settings.SettingsPageFrame
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.dialog.AppDialog
import com.sumizuri.app.ui.kit.dialog.ConfirmDialog
import com.sumizuri.app.ui.kit.input.ActionButton
import com.sumizuri.app.ui.kit.input.AppTextField
import com.sumizuri.app.ui.kit.input.rememberFilesImporter
import com.sumizuri.app.ui.kit.setting.ChoiceSetting
import com.sumizuri.app.ui.kit.setting.SettingsSection
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.text.byteSizeText

@Composable
internal fun LanguageLearningRoute(onBack: () -> Unit) {
    val store = LocalAppContainer.current.learning
    val model = viewModel { LearningViewModel(store) }
    val state = model.state
    val sections = listOf(
        Res.string.learn_general,
        Res.string.learn_dictionaries,
        Res.string.learn_lookup,
        Res.string.renshuu,
        Res.string.anime_study,
    ).map { stringResource(it) }
    SettingsPageFrame(
        Res.string.settings_language_learning,
        onBack,
        subtitle = Res.string.settings_language_learning_hint,
        jumps = if (state == null) emptyList() else sections,
    ) {
        if (model.busy && model.progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state != null) {
            JumpSection(sections[0]) { General(state.settings, model) }
            JumpSection(sections[1]) { Dictionaries(state, model) }
            JumpSection(sections[2]) { Lookup(state, model) }
            JumpSection(sections[3]) { RenshuuSettings(state.settings.profile, model) }
            JumpSection(sections[4]) { AnimeSettings(state.settings, model) }
        } else if (!model.busy) {
            ActionButton(Res.string.learn_retry, model::load)
        }
    }
    model.progress?.let { TransferDialog(it, model::cancel) }
    model.error?.let {
        AppDialog(
            onDismissRequest = model::dismiss,
            text = { Text(stringResource(it)) },
            confirmButton = { TextButton(model::dismiss) { Text(stringResource(Res.string.close)) } },
        )
    }
    if (state != null) model.results?.let { words ->
        LookupPopup(
            words, state.settings.forTitle(model.title?.id, model.title?.kind).profile,
            model.query, model.store::image, model::dismiss,
            if (model.canGoBack) model::back else null,
        ) { text, prefix -> model.search(text, nested = true, prefix = prefix) }
    }
}

@Composable
private fun General(settings: LearningSettings, model: LearningViewModel) {
    var name by remember(settings.active) { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    SettingsSection {
        row {
            SwitchSetting(Res.string.learn_enable, settings.enabled, { enabled ->
                model.change { it.copy(enabled = enabled) }
            }, enabled = !model.busy)
        }
        padded {
            ReaderSettings(settings, model)
        }
        padded {
            ChoiceSetting(Res.string.learn_profile, settings.profiles.map { it.name }, settings.active, { it }) { profile ->
                model.change { it.copy(active = profile) }
            }
        }
        padded {
            ChoiceSetting(Res.string.learn_language, listOf("ja", "other"), settings.profile.language, {
                stringResource(if (it == "ja") Res.string.learn_ja else Res.string.learn_other)
            }, hint = Res.string.learn_language_hint) { language -> model.edit { it.copy(language = language) } }
        }
        padded {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(name, { name = it.take(48) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(Res.string.learn_profile_name)) })
                ActionButton(Res.string.learn_create, { model.change { it.create(name.trim()) } }, enabled = !model.busy && name.isNotBlank() && settings.profiles.none { it.name.equals(name.trim(), true) })
                TextButton({
                    model.change { it.rename(name.trim()) }
                }, enabled = !model.busy && name.isNotBlank() && name.trim() != settings.active &&
                    settings.profiles.none { it.name != settings.active && it.name.equals(name.trim(), true) }) {
                    Text(stringResource(Res.string.learn_rename))
                }
                if (settings.profiles.size > 1) {
                    TextButton({ deleting = true }, enabled = !model.busy) { Text(stringResource(Res.string.learn_remove_profile)) }
                }
            }
        }
    }
    TitleProfiles(settings, model)
    if (deleting) ConfirmDialog(
        stringResource(Res.string.learn_remove_profile),
        stringResource(Res.string.learn_remove_hint),
        stringResource(Res.string.remove),
        { deleting = false; model.change { it.removeActive() } },
        { deleting = false },
    )
}

@Composable
private fun Dictionaries(state: LearningState, model: LearningViewModel) {
    val pick = rememberFilesImporter(model::install)
    val profile = state.settings.profile
    SettingsSection {
        padded {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.learn_import_hint), style = MaterialTheme.typography.bodyMedium)
                ActionButton(Res.string.learn_import, pick, enabled = !model.busy)
                if (model.busy && model.progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
    CatalogSection(state, model)
    SettingsSection(Res.string.learn_storage) {
        padded {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.learn_space, byteSizeText(state.bytes), byteSizeText(state.reusable)))
                if (state.reusable > 0) {
                    ActionButton(Res.string.learn_compact, model::compact, enabled = !model.busy)
                }
            }
        }
    }
    state.books.forEachIndexed { index, book ->
        key(book.id) {
            var deleting by remember { mutableStateOf(false) }
            SettingsSection {
                row {
                    SwitchSetting(book.title, book.id !in profile.disabled, { enabled ->
                        model.edit { it.copy(disabled = if (enabled) it.disabled - book.id else it.disabled + book.id) }
                    }, listOf(book.revision, categoryNames(book.categories), stringResource(Res.string.learn_count, book.count.toString())).filter { it.isNotBlank() }.joinToString(" · "), enabled = !model.busy)
                }
                padded {
                    FlowRow {
                        TextButton({ model.move(book.id, -1) }, enabled = !model.busy && index > 0) { Text(stringResource(Res.string.learn_up)) }
                        TextButton({ model.move(book.id, 1) }, enabled = !model.busy && index < state.books.lastIndex) { Text(stringResource(Res.string.learn_down)) }
                        TextButton({ deleting = true }, enabled = !model.busy) { Text(stringResource(Res.string.remove)) }
                    }
                }
            }
            if (book.attribution.isNotBlank()) Attribution(book.attribution)
            if (deleting) ConfirmDialog(
                stringResource(Res.string.learn_remove_book, book.title),
                stringResource(Res.string.learn_remove_book_hint),
                stringResource(Res.string.remove),
                { deleting = false; model.remove(book.id) },
                { deleting = false },
            )
        }
    }
}

@Composable
private fun Lookup(state: LearningState, model: LearningViewModel) {
    val title = model.title
    val settings = state.settings.forTitle(title?.id, title?.kind)
    val profile = settings.profile
    if (title != null) Text(stringResource(Res.string.learn_preview, title.name) + " · " + profile.name)
    var text by remember(title?.id, profile.name, settings.enabled) { mutableStateOf(model.query) }
    SettingsSection {
        padded {
            when {
                !state.settings.enabled -> Text(stringResource(Res.string.learn_disabled))
                !settings.enabled -> Text(stringResource(Res.string.learn_for_media))
                state.books.none { it.id !in profile.disabled } -> Text(stringResource(Res.string.learn_empty))
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(text, { text = it.take(128) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(Res.string.learn_query)) })
                    ActionButton(Res.string.learn_find, { model.search(text) }, enabled = text.isNotBlank() && !model.busy)
                }
            }
        }
        if (title != null) return@SettingsSection
        if (profile.language == "ja") row {
            SwitchSetting(Res.string.learn_deinflect, profile.deinflect, { value -> model.edit { it.copy(deinflect = value) } }, enabled = !model.busy)
        }
        padded {
            ChoiceSetting(Res.string.learn_trigger, Trigger.entries, profile.trigger, {
                stringResource(when (it) {
                    Trigger.Tap -> Res.string.learn_tap
                    Trigger.Hold -> Res.string.learn_hold
                    Trigger.Hover -> Res.string.learn_hover
                    Trigger.ShiftClick -> Res.string.learn_shift
                    Trigger.Off -> Res.string.learn_off
                })
            }) { value -> model.edit { it.copy(trigger = value) } }
        }
        row { SwitchSetting(Res.string.learn_frequency, profile.frequency, { value -> model.edit { it.copy(frequency = value) } }, enabled = !model.busy) }
        row { SwitchSetting(Res.string.learn_pitch, profile.pitch, { value -> model.edit { it.copy(pitch = value) } }, enabled = !model.busy) }
        padded { ChoiceSetting(Res.string.learn_limit, listOf(5, 10, 20), profile.limit, { it.toString() }) { value -> model.edit { it.copy(limit = value) } } }
        padded { ChoiceSetting(Res.string.learn_size, listOf(14, 16, 18, 22), profile.fontSize, { it.toString() }) { value -> model.edit { it.copy(fontSize = value) } } }
        row {
            SwitchSetting(Res.string.learn_history, profile.remember, { value -> model.edit { it.copy(remember = value) } }, Res.string.learn_history_hint, enabled = !model.busy)
        }
    }
    if (title == null) PopupSettings(profile, model)
    if (title == null && profile.history.isNotEmpty()) SettingsSection(Res.string.learn_recent) {
        padded {
            Column {
                if (profile.remember && state.settings.enabled) FlowRow {
                    for (word in profile.history) {
                        TextButton({ text = word; model.search(word) }, enabled = !model.busy) { Text(word) }
                    }
                }
                ActionButton(Res.string.clear, { model.edit { it.copy(history = emptyList()) } }, enabled = !model.busy)
            }
        }
    }
}

@Composable
private fun ReaderSettings(settings: LearningSettings, model: LearningViewModel) {
    val copy = com.sumizuri.app.ui.kit.input.rememberCopyText()
    var count by remember(settings.active) { mutableIntStateOf(5) }
    Column {
        val manga = com.sumizuri.app.data.model.Kind.Manga.code
        SwitchSetting(Res.string.learn_manga, manga in settings.media, { on ->
            model.change { it.copy(media = if (on) it.media + manga else it.media - manga) }
        }, enabled = !model.busy)
        val novel = com.sumizuri.app.data.model.Kind.Novel.code
        SwitchSetting(Res.string.learn_novels, novel in settings.media, { on ->
            model.change { it.copy(media = if (on) it.media + novel else it.media - novel) }
        }, enabled = !model.busy)
        SwitchSetting(Res.string.learn_highlight, settings.profile.highlight, { on ->
            model.edit { it.copy(highlight = on) }
        }, enabled = !model.busy)
        RecognitionSettings(settings, model)
        val words = settings.profile.saved
        if (words.isNotEmpty()) Text(stringResource(Res.string.learn_saved), style = MaterialTheme.typography.titleMedium)
        for (word in words.take(count)) {
            Text(listOf(word.term, word.reading, word.title).filter(String::isNotBlank).distinct().joinToString("  "))
            Text(word.sentence)
            Text(word.definition, maxLines = 3)
            Row {
                TextButton({ copy(listOf(word.term, word.reading, word.sentence, word.definition, word.title).joinToString("\n")) }) { Text(stringResource(Res.string.learn_copy_card)) }
                TextButton({ model.edit { it.copy(saved = it.saved - word) } }, enabled = !model.busy) { Text(stringResource(Res.string.remove)) }
            }
        }
        if (words.size > count) TextButton({ count += 10 }) { Text(stringResource(Res.string.learn_more_cards)) }
    }
}
