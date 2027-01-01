package com.sumizuri.app.feature.learning

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.feature.reader.lookup.WordPick
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.input.rememberCopyText
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import kotlin.random.Random

internal expect val hoshiAvailable: Boolean
internal expect val hasAnkiMobile: Boolean
internal expect fun openAnkiNote(url: String, failed: () -> Unit)
internal const val HoshiError = """{"action":"error"}"""

@Composable
internal expect fun HoshiView(
    html: String,
    script: String?,
    modifier: Modifier,
    foreground: Boolean,
    receive: (String) -> Unit,
)

@Composable
internal fun ColumnScope.HoshiContent(
    words: List<Word>,
    profile: LearningProfile,
    image: suspend (Long, String) -> ByteArray?,
    sentence: String,
    save: ((Word) -> Unit)?,
    close: () -> Unit,
    clearChildren: () -> Unit,
    childLength: Int?,
    export: ((Word) -> Unit)?,
    search: (String, Boolean) -> Unit,
    fallback: @Composable () -> Unit,
) {
    if (!hoshiAvailable || !profile.hoshi || words.isEmpty()) {
        fallback()
        return
    }
    val scene = LocalSceneCard.current
    val copy = rememberCopyText()
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val labels = HoshiLabels(
        stringResource(Res.string.learn_copy_word),
        if (save != null) stringResource(Res.string.learn_save) else "",
        stringResource(Res.string.learn_saved),
        stringResource(Res.string.learn_pronounce),
        stringResource(Res.string.hoshi_anki),
        stringResource(Res.string.hoshi_average),
        stringResource(Res.string.renshuu_add),
    )
    val groups = remember(words) { words.groupBy { it.term to it.reading }.values.toList() }
    val choices = remember(groups) {
        groups.map { group -> group.first().copy(definition = group.joinToString("\n") { it.definition }) }
    }
    var html by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val token = remember(words, profile, dark, labels) { Random.nextLong().toString() }
    var script by remember(token) { mutableStateOf<String?>(null) }
    var rendered by remember(token) { mutableStateOf(false) }
    var playing by remember(words) { mutableStateOf<String?>(null) }
    var copying by remember(words) { mutableStateOf<Word?>(null) }
    var ankiFailed by remember(words) { mutableStateOf(false) }
    if (failed) {
        fallback()
        return
    }
    val withScene = scene != null
    LaunchedEffect(token, withScene) {
        try {
            html = hoshiDocument()
            script = withContext(Dispatchers.Default) {
                hoshiPayload(token, groups, profile, dark, labels, image, withScene)
            }
            delay(5000)
            if (!rendered) failed = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    if (!rendered) LinearProgressIndicator(Modifier.fillMaxWidth())
    html?.let { document ->
        val command = when {
            !ready -> null
            !rendered -> script
            else -> "window.sumizuriHighlight(${childLength ?: 0})"
        }
        HoshiView(document, command, Modifier.fillMaxWidth().weight(1f), foreground = childLength == null) { raw ->
            if (raw.length > 2048) return@HoshiView
            val message = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return@HoshiView
            val action = message["action"].value
            val value = message["value"].value
            if (action == "ready") ready = true
            if (action == "error") failed = true
            if (message["token"].value != token) return@HoshiView
            when (action) {
                "rendered" -> rendered = true

                "close" -> close()

                "clearChildren" -> clearChildren()

                "lookup" -> {
                    val text = value.trim().take(128)
                    if (text.isNotEmpty()) {
                        val prefix = WordPick.isCjk(text.first())
                        search(if (prefix) text.takeWhile(WordPick::isCjk) else WordPick.at(text, 0) ?: text, prefix)
                    }
                }

                else -> {
                    val word = choices.getOrNull(value.toIntOrNull() ?: return@HoshiView) ?: return@HoshiView
                    when (action) {
                        "copy" -> copying = word

                        "save" -> save?.invoke(word)

                        "renshuu" -> export?.invoke(word)

                        "audio" -> playing = audioAddress(profile.audio, word)?.takeUnless { it == playing }

                        "anki" -> if (scene !=
                            null
                        ) {
                            scene(word, sentence)
                        } else if (hasAnkiMobile && profile.ankiDeck.isNotBlank()) {
                            openAnkiNote(ankiNote(profile.ankiDeck, word, sentence)) { ankiFailed = true }
                        }
                    }
                }
            }
        }
    }
    playing?.let { url -> AudioControl(url, true) { playing = null } }
    if (ankiFailed) Text(stringResource(Res.string.hoshi_anki_error))
    copying?.let { word ->
        AlertDialog(
            onDismissRequest = { copying = null },
            text = {
                Column {
                    for ((label, text) in listOf(
                        Res.string.learn_copy_word to word.term,
                        Res.string.learn_copy_reading to word.reading,
                        Res.string.learn_copy_definition to word.definition,
                        Res.string.hoshi_sentence to sentence,
                    )) {
                        if (text.isNotBlank()) {
                            TextButton({
                                copy(text)
                                copying = null
                            }) { Text(stringResource(label)) }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ copying = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}
