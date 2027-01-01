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

internal fun effectiveOcr(config: OcrConfig, incognito: Boolean): OcrConfig = when {
    config.engine == OcrEngine.Automatic && (incognito || !config.lensEnabled) -> OcrConfig(OcrEngine.Automatic)
    config.engine == OcrEngine.MlKit && mlKitOcr == null -> OcrConfig()
    config.engine == OcrEngine.Lens && (incognito || !config.lensEnabled) -> OcrConfig()
    config.engine == OcrEngine.Hayai && (incognito || !config.uploadAllowed) -> OcrConfig()
    else -> config
}

internal suspend fun tryRecognition(read: suspend () -> List<Bubble>): List<Bubble>? = try {
    read().takeIf { it.isNotEmpty() }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

internal suspend fun chooseOcr(
    config: OcrConfig,
    lens: suspend () -> List<Bubble>,
    hayai: suspend () -> List<Bubble>,
    local: suspend () -> List<Bubble>,
): List<Bubble> = when (config.engine) {
    OcrEngine.Mokuro -> emptyList()
    OcrEngine.Local, OcrEngine.Manga, OcrEngine.MlKit -> local()
    OcrEngine.Hayai -> hayai()
    OcrEngine.Lens -> lens()
    OcrEngine.Automatic -> (if (config.lensEnabled) tryRecognition(lens) else null) ?: local()
}

internal enum class MangaFallback { Empty, Load, Scan }

internal class OcrProvider(val config: OcrConfig, private val japanese: Boolean, private val folder: Path? = null) :
    AutoCloseable {
    private val mangaLock = Mutex()
    private var runtime: MangaRuntime? = null
    private suspend fun onDevice(
        slices: PageSlices,
        area: Rect?,
        check: () -> Unit = {},
        report: (MangaFallback) -> Unit = {},
        local: suspend () -> List<Bubble>,
    ): List<Bubble> {
        val automatic = config.engine == OcrEngine.Automatic
        if (automatic || config.engine == OcrEngine.MlKit) {
            val kit = mlKitOcr
            if (kit != null) {
                suspend fun read() = if (area == null) {
                    kit.page(slices, japanese, check)
                } else {
                    kit.recognize(captureArea(area, slices), japanese)
                }
                if (!automatic) return read()
                tryRecognition { read() }?.let { return it }
            }
        }
        if (config.engine == OcrEngine.Manga || (automatic && japanese && folder != null)) {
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
    val cacheEngine get() = if (config.engine == OcrEngine.Automatic) {
        "Automatic2|${config.lensEnabled}|${mlKitOcr != null}|${folder != null}"
    } else {
        config.engine.name
    }
    val manual get() = when (config.engine) {
        OcrEngine.Mokuro -> false
        OcrEngine.Local -> nativeOcr != null
        OcrEngine.Automatic -> config.lensEnabled || nativeOcr != null || mlKitOcr != null
        else -> true
    }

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
        config,
        { lens(rect, slices) },
        { listOfNotNull(hayai(rect, slices)) },
        { onDevice(slices, rect) { nativeOcr?.recognize(captureArea(rect, slices), japanese).orEmpty() } },
    )

    suspend fun page(
        slices: PageSlices,
        check: () -> Unit,
        report: (MangaFallback) -> Unit,
        local: suspend () -> List<Bubble>,
    ) = chooseOcr(
        config,
        { scanStrips(slices, check) { lens(it, slices) } },
        {
            val boxes = local()
            boxes.mapNotNull { box ->
                check()
                hayai(Rect(box.left, box.top, box.right, box.bottom), slices)
            }
        },
        { onDevice(slices, null, check, report, local) },
    )

    override fun close() {
        runtime = null
        if (remote.isInitialized()) remote.value.close()
    }
}
