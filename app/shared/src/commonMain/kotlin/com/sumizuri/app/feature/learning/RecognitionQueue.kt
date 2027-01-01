package com.sumizuri.app.feature.learning

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Rect
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.learning.network.*
import com.sumizuri.app.data.storage.places.PlaceFiles
import com.sumizuri.app.feature.reader.translate.page.ChapterPages
import com.sumizuri.app.feature.reader.translate.page.points.PagePixels
import com.sumizuri.app.feature.reader.translate.page.points.PageSlices
import com.sumizuri.app.feature.reader.translate.page.points.PixelRows
import com.sumizuri.app.feature.reader.translate.page.read.PageSight
import com.sumizuri.app.ui.kit.image.release
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.Path
import kotlin.coroutines.coroutineContext

internal class RecognitionQueue(
    private val store: LearningStore,
    private val title: Long,
    private val chapter: Long,
    private val pages: ChapterPages,
    private val privateMode: Boolean,
    val cropped: Boolean,
    val japanese: Boolean = true,
    config: OcrConfig = OcrConfig(),
    private val archive: Path? = null,
    private val request: VolumeRequest? = null,
    mangaPath: Path? = null,
) {
    val provider = OcrProvider(effectiveOcr(config, privateMode), japanese, mangaPath)
    private val fallbacks = mutableStateMapOf<String, MangaFallback>()
    var visiblePage by mutableIntStateOf(0)
    val fallback get() = pageAt(visiblePage)?.let { fallbacks[it] }
    val total get() = pages.size
    val results = mutableStateMapOf<String, List<Bubble>>()
    var failures by mutableIntStateOf(0)
    var overlay by mutableStateOf(true)
    var requested by mutableIntStateOf(-1)
    var paused by mutableStateOf(false)
    var revision by mutableIntStateOf(0)
    val errors = mutableStateMapOf<String, Boolean>()
    var selecting by mutableStateOf(false)
    var manualBusy by mutableStateOf(false)
    var manualEmpty by mutableStateOf(false)
    var manualFailed by mutableStateOf(false)
    private val lock = Mutex()

    private var prepared = false
    var mapped by mutableStateOf<MappedText?>(null)
        private set
    var volumes by mutableStateOf(emptyList<VolumeInfo>())
        private set
    var pending by mutableStateOf<TextVolume?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var discoveryFailed by mutableStateOf(false)
        private set

    private fun key(page: String): String {
        val config = provider.config
        return recognitionKey(title, chapter, "${provider.cacheEngine}|${config.endpoint}|$japanese|$page")
    }

    fun pageAt(index: Int) = if (index in 0 until total) pages.keyOf(index) else null

    suspend fun region(slices: PageSlices, rect: Rect): Bubble? {
        if (manualBusy) return null
        manualBusy = true
        manualEmpty = false
        manualFailed = false
        try {
            val matches = withContext(Dispatchers.Default) {
                // Use the displayed pixels. The page cache owns these slices.
                provider.region(rect, slices)
            }
            if (matches.isEmpty()) {
                manualEmpty = true
                return null
            }
            val text = matches.joinToString(if (japanese) "" else " ") { it.text }
            return Bubble(rect.left, rect.top, rect.right, rect.bottom, text, rect.height > rect.width)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            manualFailed = true
            return null
        } finally {
            manualBusy = false
        }
    }

    private fun keys(): List<String> {
        val names = (0 until total).map { requireNotNull(pages.keyOf(it)) }
        require(names.distinct().size == total)
        return names
    }

    private fun display(names: List<String>, text: MappedText) {
        fallbacks.clear()
        results.putAll(names.zip(text.pages))
        mapped = text
        pending = null
        discoveryFailed = false
        failures = 0
        errors.clear()
    }

    private suspend fun applyVolume(info: VolumeInfo, first: Int, source: TextVolume?) {
        require(!cropped)
        val names = keys()
        val text = source?.let { MappedText(info.name, first, it.range(first, total)) }
        if (!privateMode) {
            store.mapVolume(title, chapter, info, first, total, source)
            volumes = store.volumes(title)
        }
        display(names, text ?: checkNotNull(store.mappedText(title, chapter, total)))
    }

    private suspend fun offer(volume: TextVolume) {
        require(!cropped && volume.info.count >= total)
        if (volume.info.count == total) applyVolume(volume.info, 1, volume) else pending = volume
    }

    suspend fun import(volume: TextVolume) = lock.withLock {
        offer(volume)
        prepared = true
        revision++
    }

    suspend fun choose(info: VolumeInfo, first: Int) = lock.withLock {
        applyVolume(info, first, pending?.takeIf { it.info == info })
        prepared = true
        revision++
    }

    fun dismissVolume() {
        if (pending == null) return
        pending = null
        revision++
    }

    suspend fun remove(info: VolumeInfo) = lock.withLock {
        check(!privateMode)
        store.removeVolume(title, info)
        volumes = store.volumes(title)
        if (mapped != null) {
            mapped = store.mappedText(title, chapter, total)
            if (mapped == null) results.clear()
        }
        revision++
    }

    private suspend fun prepare() = lock.withLock {
        if (prepared || cropped || privateMode) return@withLock
        loading = true
        try {
            volumes = store.volumes(title)
            val saved = store.mappedText(title, chapter, total)
            if (saved != null) {
                display(keys(), saved)
            } else {
                val volume = archive?.let { withContext(Dispatchers.IO) { PlaceFiles.sidecar(it) } }
                    ?: request?.download()
                if (volume != null) offer(volume)
            }
            prepared = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            discoveryFailed = true
            prepared = true
        } finally {
            loading = false
        }
    }

    // Serialize native inference and close the session on cancellation or idle.
    suspend fun scan(whole: Boolean, open: (() -> PageSight)?, only: Int? = null, current: () -> Int) =
        withContext(Dispatchers.Default) {
            prepare()
            if (mapped != null || pending != null || provider.config.engine == OcrEngine.Mokuro) return@withContext
            if (only != null && only !in 0 until total) return@withContext
            val attempted = mutableSetOf<Int>()
            failures = 0
            errors.clear()
            var sight: PageSight? = null
            val context = coroutineContext
            try {
                while (isActive) {
                    val at = only ?: current()
                    val radius = if (only != null) {
                        0
                    } else if (whole) {
                        pages.size
                    } else {
                        1
                    }
                    val next = (maxOf(0, at - radius)..minOf(pages.size - 1, at + radius))
                        .filter { it !in attempted }
                        .minByOrNull { kotlin.math.abs(it - at) }
                    if (next == null) {
                        if (only != null) return@withContext
                        if (sight != null &&
                            withTimeoutOrNull(15_000L) { snapshotFlow(current).first { it != at } } != null
                        ) {
                            continue
                        }
                        sight?.close()
                        sight = null
                        snapshotFlow(current).first { it != at }
                        continue
                    }
                    attempted += next
                    val page = pages.keyOf(next) ?: continue
                    try {
                        lock.withLock {
                            if (mapped != null || pending != null || page in results) return@withLock
                            val id = key(page)
                            val engine = provider.config.engine
                            val cached = if (privateMode) null else store.cachedPage(id)
                            if (cached != null) {
                                results[page] = cached
                                return@withLock
                            }
                            val native = nativeOcr
                            if (engine == OcrEngine.Local && open == null && native == null) return@withLock
                            val slices = checkNotNull(pages.read(next))
                            var reason: MangaFallback? = null
                            val blocks = try {
                                provider.page(slices, { context.ensureActive() }, { reason = it }) {
                                    if (native != null) {
                                        native.page(slices, japanese) { context.ensureActive() }
                                    } else {
                                        if (open == null && engine == OcrEngine.Automatic &&
                                            mlKitOcr != null
                                        ) {
                                            return@page emptyList()
                                        }
                                        val reader = sight ?: checkNotNull(open).invoke().also { sight = it }
                                        val pixels = PagePixels(slices.map(::PixelRows))
                                        reader.read(pixels) { context.ensureActive() }.mapNotNull { found ->
                                            val rect = found.lifted.box
                                            val w = pixels.width
                                            val h = pixels.height
                                            val l = (rect.left / w).coerceIn(0f, 1f)
                                            val t = (rect.top / h).coerceIn(0f, 1f)
                                            val r = (rect.right / w).coerceIn(0f, 1f)
                                            val b = (rect.bottom / h).coerceIn(0f, 1f)
                                            if (r <= l || b <= t || found.text.isBlank()) {
                                                null
                                            } else {
                                                Bubble(l, t, r, b, found.text, found.lifted.inColumns)
                                            }
                                        }
                                    }
                                }
                            } finally {
                                slices.release()
                            }
                            context.ensureActive()
                            reason?.let { fallbacks[page] = it }
                            if (!privateMode && reason == null) store.cachePages(mapOf(id to blocks))
                            results[page] = blocks
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        errors[page] = true
                        failures++
                    }
                }
            } finally {
                sight?.close()
            }
        }
}
