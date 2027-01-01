package com.sumizuri.app.feature.learning

import androidx.compose.material3.*
import androidx.compose.runtime.*
import coil3.compose.LocalPlatformContext
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.learning.OcrConfig
import com.sumizuri.app.data.learning.OcrEngine
import com.sumizuri.app.data.learning.network.*
import com.sumizuri.app.data.local.*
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
import okio.Path.Companion.toPath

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
    val request = volumeRequest(study.profile.mokuroServer, state.sourceName, segment?.sourceUrl.orEmpty())
    val wantsManga = study.profile.ocr.engine == OcrEngine.Manga
    val manga = if (wantsManga ||
        study.profile.ocr.engine == OcrEngine.Automatic
    ) {
        LocalAppContainer.current.mangaModels
    } else {
        null
    }
    val readyManga = manga?.state?.collectAsState()?.value == ModelState.Ready
    val queue = remember(pages, study, chapter, state.settings.incognito, crop, request, state.sourceId, readyManga) {
        val archive = if (state.sourceId == LocalSources.MangaId) {
            (localPictureOf(state.pages[start].imageUrl.orEmpty()) as? LocalPicture.Entry)?.archive?.toPath()
        } else {
            null
        }
        RecognitionQueue(
            study.store,
            state.titleId,
            chapter,
            pages,
            state.settings.incognito,
            crop,
            study.profile.language == "ja",
            if (wantsManga && !readyManga) OcrConfig() else study.profile.ocr,
            archive,
            request,
            manga?.folder?.takeIf { readyManga },
        )
    }
    DisposableEffect(queue) { onDispose { queue.provider.close() } }
    val at by rememberUpdatedState(page - start)
    SideEffect { queue.visiblePage = at }
    val models = LocalAppContainer.current.pageModels
    val status by models.state.collectAsState()
    val only = if (study.profile.manualScan) queue.requested else null
    LaunchedEffect(queue, queue.paused, queue.revision, status == ModelState.Ready, only) {
        if (!queue.paused) {
            val ready = CanRunModels && status == ModelState.Ready
            queue.scan(study.profile.scanChapter, if (ready) ({ openPageReader(models.folder) }) else null, only) { at }
        }
    }
    queue.pending?.let { VolumeDialog(queue, it.info, false, queue::dismissVolume) }
    return queue
}

@Composable
internal fun ScanControls(onStartScan: () -> Unit) {
    val queue = LocalScan.current ?: return
    Text(stringResource(Res.string.learn_ocr), style = MaterialTheme.typography.titleMedium)
    ScanActions(queue, onStartScan)
    val scope = rememberCoroutineScope()
    var error by remember(queue) { mutableStateOf(false) }
    val pick = rememberFilesImporter { files ->
        if (files.isNotEmpty()) {
            scope.launch {
                try {
                    require(!queue.cropped)
                    val file = files.single()
                    val volume = withContext(Dispatchers.IO) { FileSystem.SYSTEM.readVolume(file.path, file.name) }
                    queue.import(volume)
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
    val wantsManga = LocalStudy.current
        ?.profile
        ?.ocr
        ?.engine == OcrEngine.Manga
    val missing = wantsManga && queue.provider.config.engine != OcrEngine.Manga
    if (queue.mapped == null && wantsManga) {
        val message = when (queue.fallback) {
            MangaFallback.Empty -> Res.string.manga_ocr_empty
            MangaFallback.Load -> Res.string.manga_ocr_load
            MangaFallback.Scan -> Res.string.manga_ocr_scan
            null -> if (missing) Res.string.manga_ocr_fallback else null
        }
        if (message != null) Text(stringResource(message))
    }
    Text(stringResource(Res.string.learn_scan_count, queue.results.size, queue.total, queue.failures))
    if (LocalStudy.current?.profile?.manualScan != true) {
        TextButton({ queue.paused = !queue.paused }) {
            Text(stringResource(if (queue.paused) Res.string.learn_resume_scan else Res.string.learn_pause_scan))
        }
    }
    if (queue.cropped) {
        Text(stringResource(Res.string.mokuro_crop))
        return
    }
    if (queue.loading) LinearProgressIndicator()
    TextButton(pick, enabled = !queue.loading) { Text(stringResource(Res.string.learn_mokuro)) }
    MokuroControls(queue)
    if (error ||
        queue.discoveryFailed
    ) {
        Text(stringResource(Res.string.learn_mokuro_error), color = MaterialTheme.colorScheme.error)
    }
}
