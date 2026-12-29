package com.sumizuri.app.feature.settings.learning

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumizuri.app.data.db.title.TitleRow
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.input.PickedFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import org.jetbrains.compose.resources.StringResource

internal class LearningViewModel(private val store: LearningStore) : ViewModel() {
    var title by mutableStateOf<TitleRow?>(null)
        private set

    fun select(row: TitleRow?) {
        title = row
        query = ""
        dismiss()
    }

    var state by mutableStateOf<LearningState?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<StringResource?>(null)
        private set
    var results by mutableStateOf<List<Word>?>(null)
        private set
    var query by mutableStateOf("")
        private set

    init {
        load()
    }

    fun load() = run { store.load() }

    private fun run(failure: StringResource = Res.string.learn_failed, action: suspend () -> LearningState) {
        if (busy) return
        busy = true
        error = null
        results = null
        viewModelScope.launch {
            try {
                state = action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = failure
            } finally {
                busy = false
            }
        }
    }

    fun change(edit: (LearningSettings) -> LearningSettings) = run {
        val next = store.change(edit)
        if (next.settings.active != state?.settings?.active || !next.settings.enabled) query = ""
        next
    }

    fun edit(update: (LearningProfile) -> LearningProfile) = change { it.edit(update) }

    fun move(id: Long, offset: Int) {
        val ids = state?.books?.map { it.id }?.toMutableList() ?: return
        val index = ids.indexOf(id)
        if (index >= 0 && index + offset in ids.indices) {
            ids.removeAt(index)
            ids.add(index + offset, id)
            edit { it.copy(order = ids) }
        }
    }

    fun remove(id: Long) = run { store.remove(id) }

    fun install(files: List<PickedFile>) = run(Res.string.learn_import_failed) {
        try {
            var latest = store.load()
            for (file in files) {
                latest = store.importDictionary(file.path)
                state = latest
            }
            latest
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                files.filter { it.temporary }.forEach {
                    com.sumizuri.app.core.quietly {
                        FileSystem.SYSTEM.delete(
                            it.path,
                        )
                    }
                }
            }
        }
    }

    private var previous = emptyList<Pair<String, List<Word>>>()
    val canGoBack get() = previous.isNotEmpty()

    fun back() {
        val (term, words) = previous.last()
        previous = previous.dropLast(1)
        query = term
        results = words
    }

    fun search(text: String, nested: Boolean = false, prefix: Boolean = false) {
        val parent = results
        if (nested && parent != null) {
            previous = (previous + (query to parent)).takeLast(10)
        } else {
            previous = emptyList()
        }
        run {
            val (term, words) = store.search(text, prefix, title?.id, title?.kind)
            query = term
            val updated = store.load()
            results = words
            updated
        }
    }

    fun dismiss() {
        previous = emptyList()
        results = null
        error = null
    }
}
