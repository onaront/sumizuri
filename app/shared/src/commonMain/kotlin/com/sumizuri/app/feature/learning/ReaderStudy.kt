package com.sumizuri.app.feature.learning

import androidx.compose.runtime.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.learning.network.StudyToken
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.feature.reader.ReaderState
import com.sumizuri.app.feature.reader.lookup.WordPick
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.*

internal fun MasterySpan.tint() = androidx.compose.ui.graphics
    .Color(if (known) 0x4936BA77L else 0x55E4784EL)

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
    private var anchor by mutableStateOf<LookupAnchor?>(null)
    var mastery by mutableStateOf<RenshuuVocabulary?>(null)
    private var sentence = ""
    private var stack by mutableStateOf<List<Pair<String, List<Word>>>>(emptyList())
    private var job: Job? = null
    private var failed by mutableStateOf(false)

    var mark by mutableStateOf<WordMark?>(null)
        private set

    var focusDialog = false
    var rememberSearches = true
    var online: (suspend (String) -> List<Word>)? = null
    fun clearLookup() {
        job?.cancel()
        stack = emptyList()
        anchor = null
        mark = null
    }

    fun dismissTop() {
        if (stack.size < 2) clearLookup() else keep(stack.lastIndex)
    }

    private fun keep(count: Int) {
        job?.cancel()
        stack = stack.take(count)
    }

    fun tap(
        page: String,
        block: Bubble,
        at: Int,
        above: Boolean,
        target: LookupAnchor? = null,
        token: StudyToken? = null,
    ) {
        val old = mark
        if (old != null && old.page == page && old.block == block && at in old.start until old.end) {
            clearLookup()
            return
        }
        val start = wordStart(block.text, at)
        clearLookup()
        anchor = target
        mark = WordMark(page, block, start, start + 1, above)
        if (token != null) {
            sentence = block.text
            mark = WordMark(page, block, token.start, token.end, above)
            search(token.word.ifBlank { block.text.substring(token.start, token.end) }, false, preserveMark = true)
        } else if (!pick(block.text, at)) {
            clearLookup()
        }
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

    private fun search(input: String, prefix: Boolean) = search(input, prefix, false)

    private fun search(input: String, prefix: Boolean, preserveMark: Boolean) {
        job?.cancel()
        job = run {
            val result = store.search(input, prefix, title, kind, rememberSearches)
            if (stack.isEmpty() && !preserveMark) {
                mark = mark?.let {
                    it.copy(end = (it.start + result.first.length).coerceAtMost(it.block.text.length))
                }
            }
            stack = stack.takeLast(15) + result
            val extra = online?.invoke(result.first).orEmpty()
            if (extra.isNotEmpty() &&
                stack.lastOrNull() == result
            ) {
                stack = stack.dropLast(1) + (result.first to (result.second + extra))
            }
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
    fun marked(text: String) = remember(text, profile.saved, profile.highlight, mastery) {
        buildAnnotatedString {
            append(text)
            for (range in mastery?.spans(text).orEmpty()) {
                addStyle(SpanStyle(background = range.tint()), range.start, range.end)
            }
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
        val target = anchor
        if (target == null) {
            LookupPopup(
                words, if (focusDialog) profile.copy(hoshi = false) else profile, query, store::image, ::clearLookup,
                if (stack.size >
                    1
                ) {
                    ::dismissTop
                } else {
                    null
                },
                sentence, ::save, if (focusDialog) null else mark?.above, search = ::search,
            )
            return
        }
        NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), isBackEnabled = true) {
            dismissTop()
        }
        // Keep the immediate parents mounted so a child lookup preserves scroll and drag state.
        for (i in maxOf(0, stack.lastIndex - 2)..stack.lastIndex) {
            val item = stack[i]
            key(i) {
                LookupPopup(
                    item.second, profile, item.first, store::image,
                    { if (i == 0) clearLookup() else keep(i) },
                    null, sentence, ::save, mark?.above, target, i,
                    { if (stack.lastIndex > i) keep(i + 1) },
                    stack.getOrNull(i + 1)?.let { child ->
                        if (child.second.isEmpty()) 0 else child.first.length
                    },
                ) { text, prefix ->
                    keep(i + 1)
                    search(text, prefix)
                }
            }
        }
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
                val reader =
                    Study(store, scope, state.titleId, state.kind.code, state.titleName, settings.profile, pause)
                study = reader
                val account = settings.profile.renshuu
                if (account != null && account.cache.isNotEmpty() &&
                    (if (state.kind == Kind.Manga) account.manga else account.novels)
                ) {
                    reader.mastery = store.renshuuVocabulary(account)
                }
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
