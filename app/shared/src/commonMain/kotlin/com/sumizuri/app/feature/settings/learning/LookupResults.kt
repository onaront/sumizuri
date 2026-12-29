package com.sumizuri.app.feature.settings.learning

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumizuri.app.data.learning.LearningProfile
import com.sumizuri.app.data.learning.Trigger
import com.sumizuri.app.data.learning.Word
import com.sumizuri.app.feature.reader.lookup.WordPick
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.dialog.AppDialog
import com.sumizuri.app.ui.kit.input.rememberCopyText
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.delay

@Composable
internal fun LookupResults(words: List<Word>, profile: LearningProfile, model: LearningViewModel) {
    val copy = rememberCopyText()
    AppDialog(
        onDismissRequest = model::dismiss,
        dismissButton = {
            if (model.canGoBack) TextButton(model::back) { Text(stringResource(Res.string.back)) }
        },
        title = { Text(model.query, maxLines = 2) },
        confirmButton = { TextButton(model::dismiss) { Text(stringResource(Res.string.close)) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (words.isEmpty()) Text(stringResource(Res.string.learn_missing))
                for (word in words) {
                    Text(
                        word.source,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        listOf(word.term, word.reading).distinct().joinToString("  "),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (word.frequency.isNotEmpty()) {
                        Text(stringResource(Res.string.learn_frequency) + " · " + word.frequency.joinToString())
                    }
                    if (word.pitch.isNotEmpty()) {
                        Text(stringResource(Res.string.learn_pitch) + " · " + word.pitch.joinToString())
                    }
                    Definition(word.definition, profile, model)
                    FlowRow {
                        TextButton({ copy(word.term) }) { Text(stringResource(Res.string.learn_copy_word)) }
                        if (word.reading.isNotBlank()) {
                            TextButton({
                                copy(word.reading)
                            }) { Text(stringResource(Res.string.learn_copy_reading)) }
                        }
                        TextButton({ copy(word.definition) }) { Text(stringResource(Res.string.learn_copy_definition)) }
                    }
                    HorizontalDivider()
                }
            }
        },
    )
}

@Composable
private fun Definition(text: String, profile: LearningProfile, model: LearningViewModel) {
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    var hover by remember(text) { mutableStateOf<String?>(null) }
    fun wordAt(position: Offset): String? {
        val lines = layout ?: return null
        val index = lines.getOffsetForPosition(position)
        if (index !in text.indices || !lines.getBoundingBox(index).contains(position)) {
            if (index < 1 || !lines.getBoundingBox(index - 1).contains(position)) return null
            return WordPick.at(text, index - 1)
        }
        return WordPick.at(text, index)
    }
    fun open(word: String?) {
        if (word.isNullOrBlank() || word == model.query || model.busy) return
        model.search(word, nested = true, prefix = WordPick.isCjk(word.first()))
    }
    LaunchedEffect(hover) {
        if (hover != null) {
            delay(450)
            open(hover)
        }
    }
    val size = profile.fontSize
    if (profile.trigger == Trigger.Off) {
        SelectionContainer { Text(text, fontSize = size.sp, lineHeight = (size * 1.5).sp) }
        return
    }
    Text(
        text,
        modifier = Modifier.pointerInput(text, profile.trigger) {
            when (profile.trigger) {
                Trigger.Tap -> detectTapGestures(onTap = { open(wordAt(it)) })

                Trigger.Hold -> detectTapGestures(onLongPress = { open(wordAt(it)) })

                Trigger.Hover, Trigger.ShiftClick -> awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val position = event.changes.firstOrNull()?.position ?: continue
                        if (profile.trigger == Trigger.Hover) {
                            if (event.type == PointerEventType.Move) hover = wordAt(position)
                            if (event.type == PointerEventType.Exit) hover = null
                        } else if (event.type == PointerEventType.Release && event.keyboardModifiers.isShiftPressed) {
                            open(wordAt(position))
                        }
                    }
                }

                Trigger.Off -> Unit
            }
        },
        onTextLayout = { layout = it },
        fontSize = size.sp,
        lineHeight = (size * 1.5).sp,
    )
}
