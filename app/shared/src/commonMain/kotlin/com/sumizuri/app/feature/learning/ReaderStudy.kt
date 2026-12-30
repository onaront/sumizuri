package com.sumizuri.app.feature.learning

import androidx.compose.runtime.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.feature.reader.ReaderState
import com.sumizuri.app.feature.reader.lookup.WordPick
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.*

internal val LocalStudy = compositionLocalOf<Study?> { null }

internal fun sentenceAt(text: String, index: Int): String {
    val stops = "。！？!?.\n"
    var start = index
    var end = index
    while (start > 0 && text[start - 1] !in stops && index - start < 256) start--
    while (end < text.length && end - index < 256) if (text[end++] in stops) break
    return text.substring(start, end).trim()
}

internal class Study(
    val store: LearningStore,
    private val scope: CoroutineScope,
    private val title: Long,
    private val kind: Int,
    private val source: String,
    initial: LearningProfile,
    val pause: () -> Unit,
) {
    var profile by mutableStateOf(initial)
    private var sentence = ""
    private var stack by mutableStateOf<List<Pair<String, List<Word>>>>(emptyList())
    private var job: Job? = null
    private var failed by mutableStateOf(false)

    var mark by mutableStateOf<WordMark?>(null)
        private set

    fun clearLookup() {
        job?.cancel()
        stack = emptyList()
        mark = null
    }

    fun tap(page: String, block: Bubble, at: Int, above: Boolean) {
        val old = mark
        if (old != null && old.page == page && old.block == block && at in old.start until old.end) {
            clearLookup()
            return
        }
        val start = wordStart(block.text, at)
        clearLookup()
        mark = WordMark(page, block, start, start + 1, above)
        if (!pick(block.text, at)) clearLookup()
    }

    fun pick(text: String, index: Int): Boolean {
        if (index !in text.indices || !text[index].isLetter()) return false
        val cjk = WordPick.isCjk(text[index])
        val word = if (cjk) {
            text.substring(index, minOf(index + 32, text.length)).takeWhile(WordPick::isCjk)
        } else {
            WordPick.at(text, index)
                ?: return false
        }
        sentence = sentenceAt(text, index)
        pause()
        stack = emptyList()
        search(word, cjk)
        return true
    }

    private fun run(action: suspend () -> Unit) = scope.launch {
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    private fun search(input: String, prefix: Boolean) {
        job?.cancel()
        job = run {
            val result = store.search(input, prefix, title, kind)
            if (stack.isEmpty()) mark = mark?.let { it.copy(end = it.start + result.first.length) }
            stack = stack.takeLast(15) + result
        }
    }

    private fun save(word: Word) {
        val entry = SavedWord(word.term, word.reading, sentence, source, word.definition.take(4096))
        run {
            val settings = store
                .change { base ->
                    base.copy(
                        profiles = base.profiles.map { p ->
                            if (p.name != profile.name ||
                                p.saved.any { it.term == entry.term && it.reading == entry.reading }
                            ) {
                                p
                            } else {
                                p.copy(saved = listOf(entry) + p.saved)
                            }
                        },
                    )
                }.settings
            profile = settings.forTitle(title, kind).profile
        }
    }

    @Composable
    fun marked(text: String) = remember(text, profile.saved, profile.highlight) {
        buildAnnotatedString {
            append(text)
            if (profile.highlight) {
                for (word in profile.saved) {
                    if (word.term.isEmpty()) continue
                    var at = text.indexOf(word.term)
                    while (at >= 0) {
                        addStyle(
                            SpanStyle(
                                background = androidx.compose.ui.graphics
                                    .Color(0x55F2AC00),
                            ),
                            at,
                            at + word.term.length,
                        )
                        at = text.indexOf(word.term, at + word.term.length)
                    }
                }
            }
        }
    }

    @Composable
    fun Dialogs() {
        if (failed) {
            androidx.compose.material3.AlertDialog(
                {
                    failed = false
                },
                confirmButton = {
                    androidx.compose.material3.TextButton({
                        failed = false
                    }) { androidx.compose.material3.Text(stringResource(Res.string.close)) }
                },
                text = { androidx.compose.material3.Text(stringResource(Res.string.learn_reader_error)) },
            )
        }
        val (query, words) = stack.lastOrNull() ?: return
        LookupPopup(
            words, profile, query, store::image, ::clearLookup,
            if (stack.size > 1) {
                (
                    {
                        job?.cancel()
                        stack = stack.dropLast(1)
                    }
                    )
            } else {
                null
            },
            sentence, ::save, mark?.above, ::search,
        )
    }
}

@Composable
internal fun rememberStudy(state: ReaderState, pause: () -> Unit): Study? {
    if (state.kind != Kind.Novel && state.kind != Kind.Manga) return null
    val store = LocalAppContainer.current.learning
    return key(store, state.titleId, state.chapterId, state.kind) {
        val scope = rememberCoroutineScope()
        var study by remember { mutableStateOf<Study?>(null) }
        LaunchedEffect(Unit) {
            val settings = runCatching { store.load().settings.forTitle(state.titleId, state.kind.code) }.getOrNull()
            if (settings?.enabled == true) {
                study = Study(store, scope, state.titleId, state.kind.code, state.titleName, settings.profile, pause)
            }
        }
        if (state.kind != Kind.Manga) study?.Dialogs()
        study
    }
}

@Composable
internal fun readingText(state: ReaderState, study: Study?): ReaderState {
    if (study == null || state.kind != Kind.Novel) return state
    return remember(state) {
        if (state.pages.none { it.baseText != null }) {
            state
        } else {
            state.copy(
                pages = state.pages.map { page -> page.baseText?.let { page.copy(text = it) } ?: page },
            )
        }
    }
}
