package com.sumizuri.app.feature.learning

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.input.rememberCopyText
import com.sumizuri.app.ui.language.stringResource
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

// Independent of settings navigation. A reader or player supplies results and owns its search stack.
@Composable
internal fun LookupPopup(
    words: List<Word>,
    profile: LearningProfile,
    query: String,
    image: suspend (Long, String) -> ByteArray?,
    dismiss: () -> Unit,
    back: (() -> Unit)?,
    sentence: String = "",
    save: ((Word) -> Unit)? = null,
    above: Boolean? = null,
    anchor: LookupAnchor? = null,
    level: Int = 0,
    clearChildren: () -> Unit = {},
    childLength: Int? = null,
    search: (String, Boolean) -> Unit,
) {
    val alignment = when (
        if (above == null) {
            profile.placement
        } else if (above) {
            Placement.Top
        } else {
            Placement.Bottom
        }
    ) {
        Placement.Top -> Alignment.TopCenter
        Placement.Bottom -> Alignment.BottomCenter
        Placement.Center -> Alignment.Center
    }
    val colors = when (profile.appearance) {
        Appearance.System -> MaterialTheme.colorScheme

        Appearance.Dark -> darkColorScheme()

        Appearance.Light -> lightColorScheme()

        Appearance.Ink -> lightColorScheme(
            surface = Color.White,
            onSurface = Color.Black,
            primary = Color.Black,
            onSurfaceVariant = Color.Black,
            outlineVariant = Color.Black,
        )
    }
    val export = rememberRenshuuExport(profile.renshuu, query)
    val body: @Composable ColumnScope.() -> Unit = {
        HoshiContent(words, profile, image, sentence, save, dismiss, clearChildren, childLength, export, search) {
            NativeEntries(words, profile, query, image, sentence, save, export, search)
        }
    }
    if (anchor != null) {
        MaterialTheme(colorScheme = colors) { DictionaryWindow(profile, anchor, level, dismiss, body) }
        return
    }
    LookupHost(above != null, back ?: dismiss) {
        MaterialTheme(colorScheme = colors) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), contentAlignment = alignment) {
                if (above ==
                    null
                ) {
                    Box(
                        Modifier.matchParentSize().clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = dismiss,
                        ),
                    )
                }
                Surface(
                    modifier = Modifier.widthIn(max = profile.width.dp).fillMaxWidth().fillMaxHeight(
                        if (above ==
                            null
                        ) {
                            0.76f
                        } else {
                            0.43f
                        },
                    ),
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface.copy(alpha = profile.popupOpacity / 100f),
                    shadowElevation = if (profile.appearance == Appearance.Ink) 0.dp else 6.dp,
                ) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (back != null) TextButton(back) { Text(stringResource(Res.string.back)) }
                            Text(query, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2)
                            TextButton(dismiss) { Text(stringResource(Res.string.close)) }
                        }
                        HorizontalDivider()
                        body()
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.NativeEntries(
    words: List<Word>,
    profile: LearningProfile,
    query: String,
    image: suspend (Long, String) -> ByteArray?,
    sentence: String,
    save: ((Word) -> Unit)?,
    export: ((Word) -> Unit)?,
    search: (String, Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val copy = rememberCopyText()
    var playing by remember(query) { mutableStateOf<Int?>(null) }
    key(query) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 18.dp)) {
            if (sentence.isNotEmpty()) item { TextButton({ copy(sentence) }) { Text(sentence) } }
            if (words.isEmpty()) {
                item {
                    Text(
                        stringResource(Res.string.learn_missing),
                        Modifier.padding(vertical = 16.dp),
                    )
                }
            }
            items(words.size) { index ->
                val word = words[index]
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(word.source, style = MaterialTheme.typography.labelMedium, color = colors.primary)
                    Text(
                        listOf(word.term, word.reading).distinct().joinToString("  "),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (word.termTags.isNotBlank()) Text(word.termTags, style = MaterialTheme.typography.labelMedium)
                    Metadata(word, profile)
                    val formatting = remember(word.formatting) {
                        if (word.formatting.isBlank()) null else Json.decodeFromString<Formatting>(word.formatting)
                    }
                    Definition(word.definition, formatting, profile, query, search)
                    for (path in formatting?.images.orEmpty()) {
                        val bytes by produceState<ByteArray?>(null, word.bookId, path) {
                            value = image(word.bookId, path)
                        }
                        bytes?.let {
                            AsyncImage(it, null, Modifier.fillMaxWidth().heightIn(max = 224.dp))
                        }
                    }
                    FlowRow {
                        audioAddress(profile.audio, word)?.let { address ->
                            AudioControl(address, playing == index) { playing = if (it) index else null }
                        }
                        LocalSceneCard.current?.let { card ->
                            TextButton(
                                { card(word, sentence) },
                            ) { Text("AnkiConnect") }
                        }
                        if (save != null) {
                            val saved = profile.saved.any { it.term == word.term && it.reading == word.reading }
                            TextButton({
                                save(word)
                            }, enabled = !saved) {
                                Text(
                                    stringResource(if (saved) Res.string.learn_saved else Res.string.learn_save),
                                )
                            }
                        }
                        if (export !=
                            null
                        ) {
                            TextButton({ export(word) }) { Text(stringResource(Res.string.renshuu_add)) }
                        }
                        TextButton({ copy(word.term) }) { Text(stringResource(Res.string.learn_copy_word)) }
                        if (word.reading.isNotBlank()) {
                            TextButton({
                                copy(word.reading)
                            }) { Text(stringResource(Res.string.learn_copy_reading)) }
                        }
                        TextButton({ copy(word.definition) }) { Text(stringResource(Res.string.learn_copy_definition)) }
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun Metadata(word: Word, profile: LearningProfile) {
    if (word.frequency.isNotEmpty()) {
        Text(
            stringResource(Res.string.learn_frequency) + " · " + word.frequency.joinToString(),
            style = MaterialTheme.typography.bodySmall,
        )
        val ranks = word.frequency.mapNotNull { it.substringAfterLast(" · ").toIntOrNull() }
        if (profile.averageFrequency && ranks.size > 1) {
            Text(stringResource(Res.string.learn_mean_value, ranks.average().roundToInt().toString()))
        }
    }
    for (pitch in word.pitch) {
        Text(stringResource(Res.string.learn_pitch) + " · " + pitch, style = MaterialTheme.typography.bodySmall)
        val accent = pitch.substringAfterLast(" · ").toIntOrNull() ?: continue
        val syllables = morae(word.reading.ifBlank { word.term })
        if (accent !in 0..syllables.size || syllables.size > 48) continue
        val color = MaterialTheme.colorScheme.primary
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            for ((index, kana) in (syllables + "○").withIndex()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(Modifier.width(32.dp).height(18.dp)) {
                        fun height(i: Int) = size.height * if (highPitch(i, accent)) 0.2f else 0.8f
                        val y = height(index)
                        drawLine(color, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                        if (index > 0) drawLine(color, Offset(0f, height(index - 1)), Offset(0f, y), 2.dp.toPx())
                        if (index < syllables.size) drawCircle(color, 3.dp.toPx(), Offset(size.width / 2, y))
                    }
                    Text(kana, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun LookupHost(inReader: Boolean, close: () -> Unit, content: @Composable () -> Unit) {
    if (inReader) {
        content()
    } else {
        Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false), content = content)
    }
}
