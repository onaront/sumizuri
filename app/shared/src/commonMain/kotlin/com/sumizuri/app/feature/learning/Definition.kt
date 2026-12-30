package com.sumizuri.app.feature.learning

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.sumizuri.app.data.learning.Formatting
import com.sumizuri.app.data.learning.LearningProfile
import com.sumizuri.app.data.learning.Trigger
import com.sumizuri.app.feature.reader.lookup.WordPick
import kotlinx.coroutines.delay

@Composable
internal fun Definition(
    text: String,
    formatting: Formatting?,
    profile: LearningProfile,
    query: String,
    search: (String, Boolean) -> Unit,
) {
    val color = MaterialTheme.colorScheme.primary
    val styled = remember(text, formatting, color) {
        buildAnnotatedString {
            append(text)
            for (mark in formatting?.marks.orEmpty()) {
                val style = when (mark.style) {
                    "bold" -> SpanStyle(fontWeight = FontWeight.Bold)
                    "italic" -> SpanStyle(fontStyle = FontStyle.Italic)
                    "link" -> SpanStyle(color = color, textDecoration = TextDecoration.Underline)
                    else -> SpanStyle(fontSize = 0.8.em)
                }
                if (mark.start < length) addStyle(style, mark.start, mark.end.coerceAtMost(length))
            }
        }
    }
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    var hover by remember(text) { mutableStateOf<String?>(null) }
    fun selected(offset: Int): String? {
        val ch = text.getOrNull(offset) ?: return null
        if (!WordPick.isCjk(ch)) return WordPick.at(text, offset)
        // Longer phrases can contain several endings, like 食べさせられませんでした.
        return text.substring(offset, minOf(text.length, offset + 20)).takeWhile(WordPick::isCjk)
    }
    fun wordAt(position: Offset): String? {
        val lines = layout ?: return null
        val index = lines.getOffsetForPosition(position)
        if (index !in text.indices || !lines.getBoundingBox(index).contains(position)) {
            if (index < 1 || !lines.getBoundingBox(index - 1).contains(position)) return null
            return selected(index - 1)
        }
        return selected(index)
    }
    fun open(word: String?) {
        if (word.isNullOrBlank() || word == query) return
        search(word, WordPick.isCjk(word.first()))
    }
    LaunchedEffect(hover) {
        if (hover != null) {
            delay(450)
            open(hover)
        }
    }
    val size = profile.fontSize
    if (profile.trigger == Trigger.Off) {
        SelectionContainer { Text(styled, fontSize = size.sp, lineHeight = (size * 1.5).sp) }
        return
    }
    Text(
        styled,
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
