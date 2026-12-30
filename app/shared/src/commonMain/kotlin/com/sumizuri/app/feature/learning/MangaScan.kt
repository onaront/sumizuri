package com.sumizuri.app.feature.learning

import androidx.compose.material3.*
import androidx.compose.runtime.*
import coil3.compose.LocalPlatformContext
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.data.model.reader.ReaderMode
import com.sumizuri.app.data.translate.models.CanRunModels
import com.sumizuri.app.data.translate.models.ModelState
import com.sumizuri.app.feature.reader.ReaderState
import com.sumizuri.app.feature.reader.at
import com.sumizuri.app.feature.reader.translate.page.read.openPageReader
import com.sumizuri.app.feature.reader.translate.page.shownPages
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.input.rememberFilesImporter
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.*
import okio.FileSystem

internal val LocalScan = compositionLocalOf<RecognitionQueue?> { null }

@Composable
internal fun rememberScan(state: ReaderState, page: Int, study: Study?, translating: Boolean): RecognitionQueue? {
    if (study == null || state.kind != Kind.Manga || translating || state.isText) return null
    val segment = state.segments.at(page)
    val start = segment?.start ?: 0
    val end = minOf(state.pages.size, start + (segment?.count ?: state.pages.size))
    if (end <= start) return null
    val context = LocalPlatformContext.current
    val pages = remember(state.pages, start, end, state.imageHeaders, state.settings, context) {
        state.copy(pages = state.pages.subList(start, end)).shownPages(context)
    }
    val chapter = segment?.chapterId ?: state.chapterId
    val crop = state.settings.cropBorders && state.mode != ReaderMode.Continuous
    val queue = remember(pages, study, chapter, state.settings.incognito) {
        RecognitionQueue(
            study.store,
            state.titleId,
            chapter,
            pages,
            state.settings.incognito,
            crop,
            study.profile.language == "ja",
            study.profile.ocr,
        )
    }
    DisposableEffect(queue) { onDispose { queue.provider.close() } }
    val at by rememberUpdatedState(page - start)
    val models = LocalAppContainer.current.pageModels
    val status by models.state.collectAsState()
    LaunchedEffect(queue, queue.paused, queue.revision, status == ModelState.Ready) {
        if (!queue.paused) {
            val ready = CanRunModels && status == ModelState.Ready
            queue.scan(study.profile.scanChapter, if (ready) ({ openPageReader(models.folder) }) else null) { at }
        }
    }
    return queue
}

@Composable
internal fun ScanControls() {
    val queue = LocalScan.current ?: return
    val scope = rememberCoroutineScope()
    var error by remember(queue) { mutableStateOf(false) }
    val pick = rememberFilesImporter { files ->
        if (files.isNotEmpty()) {
            scope.launch {
                try {
                    require(!queue.cropped)
                    val path = files.single().path
                    val body = withContext(Dispatchers.IO) {
                        require((FileSystem.SYSTEM.metadata(path).size ?: 0L) in 1L..16_777_216L)
                        FileSystem.SYSTEM.read(path) { readUtf8() }
                    }
                    queue.import(body)
                    error = false
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = true
                } finally {
                    withContext(NonCancellable + Dispatchers.IO) {
                        files.filter { it.temporary }.forEach { quietly { FileSystem.SYSTEM.delete(it.path) } }
                    }
                }
            }
        }
    }
    Text(stringResource(Res.string.learn_scan_count, queue.results.size, queue.total, queue.failures))
    TextButton({ queue.paused = !queue.paused }) {
        Text(stringResource(if (queue.paused) Res.string.learn_resume_scan else Res.string.learn_pause_scan))
    }
    TextButton(pick) { Text(stringResource(Res.string.learn_mokuro)) }
    if (error) Text(stringResource(Res.string.learn_mokuro_error), color = MaterialTheme.colorScheme.error)
}
