package com.sumizuri.app.feature.learning

import androidx.compose.runtime.*
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.feature.reader.translate.page.ChapterPages
import com.sumizuri.app.feature.reader.translate.page.points.PagePixels
import com.sumizuri.app.feature.reader.translate.page.points.PixelRows
import com.sumizuri.app.feature.reader.translate.page.read.PageSight
import com.sumizuri.app.ui.kit.image.release
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.coroutineContext

internal class RecognitionQueue(
    private val store: LearningStore,
    private val title: Long,
    private val chapter: Long,
    private val pages: ChapterPages,
    private val privateMode: Boolean,
    val cropped: Boolean,
) {
    val total get() = pages.size
    val results = mutableStateMapOf<String, List<Bubble>>()
    var failures by mutableIntStateOf(0)
    var paused by mutableStateOf(false)
    var revision by mutableIntStateOf(0)
    private val lock = Mutex()

    private fun key(page: String) = recognitionKey(title, chapter, page)

    suspend fun import(body: String) = withContext(Dispatchers.Default) {
        val names = (0 until pages.size).map { requireNotNull(pages.keyOf(it)) }
        val imported = mokuroPages(body, names.map(::key))
        lock.withLock {
            if (!privateMode) store.cachePages(imported)
            results.putAll(names.associateWith { imported.getValue(key(it)) })
            failures = 0
            revision++
        }
    }

    // Serialize native inference and close the session on cancellation or idle.
    suspend fun scan(whole: Boolean, open: (() -> PageSight)?, current: () -> Int) = withContext(Dispatchers.Default) {
        val attempted = mutableSetOf<Int>()
        failures = 0
        var sight: PageSight? = null
        val context = coroutineContext
        try {
            while (isActive) {
                val at = current()
                val radius = if (whole) pages.size else 1
                val next = (maxOf(0, at - radius)..minOf(pages.size - 1, at + radius))
                    .filter { it !in attempted }
                    .minByOrNull { kotlin.math.abs(it - at) }
                if (next == null) {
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
                        if (page in results) return@withLock
                        val id = key(page)
                        val cached = if (privateMode) null else store.cachedPage(id)
                        if (cached != null) {
                            results[page] = cached
                            return@withLock
                        }
                        if (open == null) return@withLock
                        val reader = sight ?: open().also { sight = it }
                        val slices = checkNotNull(pages.read(next))
                        val blocks = try {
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
                        } finally {
                            slices.release()
                        }
                        context.ensureActive()
                        if (!privateMode) store.cachePages(mapOf(id to blocks))
                        results[page] = blocks
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failures++
                }
            }
        } finally {
            sight?.close()
        }
    }
}
