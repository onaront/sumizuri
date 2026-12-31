package com.sumizuri.app.feature.learning

import androidx.compose.ui.geometry.Rect
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.learning.network.RemoteOcr
import com.sumizuri.app.data.translate.models.MangaRuntime
import com.sumizuri.app.data.translate.models.openManga
import com.sumizuri.app.feature.reader.translate.page.points.PageSlices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.Path

internal fun effectiveOcr(config: OcrConfig, incognito: Boolean): OcrConfig = if (config.engine == OcrEngine.Mokuro ||
    config.engine == OcrEngine.Manga
) {
    config
} else if (incognito || !config.uploadAllowed) {
    OcrConfig()
} else {
    config
}

internal suspend fun chooseOcr(
    engine: OcrEngine,
    lens: suspend () -> List<Bubble>,
    hayai: suspend () -> List<Bubble>,
    local: suspend () -> List<Bubble>,
): List<Bubble> = when (engine) {
    OcrEngine.Mokuro -> emptyList()

    OcrEngine.Local, OcrEngine.Manga -> local()

    OcrEngine.Hayai -> hayai()

    OcrEngine.Lens -> lens()

    OcrEngine.Automatic -> {
        val first = try {
            lens()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (first.isNullOrEmpty()) local() else first
    }
}

internal enum class MangaFallback { Empty, Load, Scan }

internal class OcrProvider(val config: OcrConfig, private val japanese: Boolean, private val folder: Path? = null) :
    AutoCloseable {
    private val mangaLock = Mutex()
    private var runtime: MangaRuntime? = null
    private suspend fun onDevice(
        slices: PageSlices,
        area: Rect?,
        report: (MangaFallback) -> Unit = {},
        local: suspend () -> List<Bubble>,
    ): List<Bubble> {
        if (config.engine == OcrEngine.Manga) {
            var failure = MangaFallback.Load
            try {
                val result = mangaLock.withLock {
                    val model = runtime ?: openManga(checkNotNull(folder)).also { runtime = it }
                    failure = MangaFallback.Scan
                    model.mangaPage(slices, area)
                }
                if (result.isNotEmpty()) return result
                report(MangaFallback.Empty)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                report(failure)
            }
        }
        return local()
    }

    private val remote = lazy { RemoteOcr(config) }
    val manual get() = config.engine != OcrEngine.Mokuro && (config.engine != OcrEngine.Local || nativeOcr != null)

    private suspend fun lens(rect: Rect, slices: PageSlices): List<Bubble> {
        val w = slices.first().width * rect.width
        val h = slices.sumOf { it.height } * rect.height
        val scale = minOf(1f, 1500f / maxOf(w, h))
        return remote.value.lens(
            captureArea(rect, slices, 1500),
            maxOf(1, (w * scale).toInt()),
            maxOf(1, (h * scale).toInt()),
            japanese,
        )
    }

    private suspend fun hayai(rect: Rect, slices: PageSlices): Bubble? {
        val text = remote.value.hayai(captureArea(rect, slices))
        if (text.isBlank()) return null
        return Bubble(rect.left, rect.top, rect.right, rect.bottom, text, rect.height > rect.width)
    }

    suspend fun region(rect: Rect, slices: PageSlices): List<Bubble> = chooseOcr(
        config.engine,
        { lens(rect, slices) },
        { listOfNotNull(hayai(rect, slices)) },
        { onDevice(slices, rect) { checkNotNull(nativeOcr).recognize(captureArea(rect, slices), japanese) } },
    )

    suspend fun page(
        slices: PageSlices,
        check: () -> Unit,
        report: (MangaFallback) -> Unit,
        local: suspend () -> List<Bubble>,
    ) = chooseOcr(
        config.engine,
        { scanStrips(slices, check) { lens(it, slices) } },
        {
            val boxes = local()
            boxes.mapNotNull { box ->
                check()
                hayai(Rect(box.left, box.top, box.right, box.bottom), slices)
            }
        },
        { onDevice(slices, null, report, local) },
    )

    override fun close() {
        runtime = null
        if (remote.isInitialized()) remote.value.close()
    }
}
