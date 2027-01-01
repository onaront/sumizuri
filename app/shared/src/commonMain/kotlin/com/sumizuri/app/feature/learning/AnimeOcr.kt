package com.sumizuri.app.feature.learning

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.*
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.learning.*
import com.sumizuri.app.data.translate.models.*
import com.sumizuri.app.feature.reader.translate.page.points.*
import com.sumizuri.app.feature.reader.translate.page.read.openPageReader
import com.sumizuri.app.playback.AspectMode
import com.sumizuri.app.playback.ass.pictureIn
import com.sumizuri.app.shared.resources.*
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.math.roundToInt

internal class StudyFrame(val bytes: ByteArray, val image: ImageBitmap, val at: Long, val blocks: List<Bubble>)

@Composable
internal fun VideoScan(a: AnimeStudy, aspect: AspectMode) {
    val models = LocalAppContainer.current.pageModels
    val manga = LocalAppContainer.current.mangaModels
    val profile = a.study.profile
    val japanese = profile.language == "ja"
    val config = effectiveOcr(profile.ocr, a.privateMode)
    LaunchedEffect(a.scan) {
        if (a.scan == 0) return@LaunchedEffect
        val folder = manga?.folder?.takeIf { manga.state.value == ModelState.Ready }
        val provider = OcrProvider(config, japanese, folder)
        try {
            do {
                if (a.live && (a.panel || a.study.mark != null || (a.frame != null && !a.player.playing))) {
                    delay(200)
                    continue
                }
                val at = a.player.positionMs
                val bytes = checkNotNull(a.engine.snapshot())
                val frame = withContext(Dispatchers.Default) {
                    val image = bytes.decodeToImageBitmap()
                    val slices = listOf(image)
                    val context = currentCoroutineContext()
                    val blocks = provider.page(slices, { context.ensureActive() }, {}) {
                        val native = nativeOcr
                        if (native != null) {
                            native.page(slices, japanese) { context.ensureActive() }
                        } else if (CanRunModels && models.state.value == ModelState.Ready) {
                            val page = PagePixels(slices.map(::PixelRows))
                            openPageReader(models.folder).use { reader ->
                                reader.read(page) { context.ensureActive() }.mapNotNull { found ->
                                    val r = found.lifted.box
                                    mlKitLine(
                                        found.text,
                                        r.left.toFloat(),
                                        r.top.toFloat(),
                                        r.right.toFloat(),
                                        r.bottom.toFloat(),
                                        image.width,
                                        image.height,
                                    )
                                }
                            }
                        } else if (config.engine == OcrEngine.Automatic && mlKitOcr != null) {
                            emptyList()
                        } else {
                            error("OCR unavailable")
                        }
                    }
                    StudyFrame(bytes, image, at, blocks)
                }
                if (a.study.mark == null && !a.panel) a.frame = frame
                a.scanning = false
                if (!a.live) {
                    if (frame.blocks.isEmpty()) a.status = Res.string.anime_no_text
                    break
                }
                delay(2200)
            } while (a.live)
        } catch (
            e: CancellationException,
        ) {
            throw e
        } catch (
            _: Exception,
        ) {
            a.stopScan()
            a.status = Res.string.anime_scan_error
        } finally {
            provider.close()
        }
    }
    val frame = a.frame ?: return
    var colors by remember(frame) {
        mutableStateOf(emptyMap<String, List<com.sumizuri.app.data.learning.network.StudyToken>>())
    }
    LaunchedEffect(frame, a.study.mastery) { colors = a.tokens(frame.blocks.take(100).map { it.text }) }
    val frozen = !a.live || a.study.mark != null
    if (frozen) {
        Image(
            frame.image,
            null,
            Modifier.fillMaxSize().background(Color.Black).clickable { a.stopScan() },
            contentScale = when (aspect) {
                AspectMode.Fit -> ContentScale.Fit
                AspectMode.Fill -> ContentScale.Crop
                AspectMode.Stretch -> ContentScale.FillBounds
            },
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val picture =
            pictureIn(
                Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()),
                Size(frame.image.width.toFloat(), frame.image.height.toFloat()),
                aspect,
            )
        for (block in frame.blocks.take(100)) {
            val rect = block.bounds(picture)
            val overlay = remember(block) { WordOverlay(block) }
            var origin by remember { mutableStateOf(Offset.Zero) }
            val tokens = colors[block.text].orEmpty()
            val scores = remember(a.study.mastery, block.text) {
                a.study.mastery
                    ?.spans(block.text)
                    .orEmpty()
            }
            val density = androidx.compose.ui.platform.LocalDensity.current
            Canvas(
                Modifier
                    .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                    .requiredSize(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
                    .onGloballyPositioned { origin = it.positionInWindow() }
                    .pointerInput(frame, block, tokens) {
                        detectTapGestures { point ->
                            val at = overlay.letter(Rect(Offset.Zero, size.toSize()), point) ?: return@detectTapGestures
                            a.lookup(
                                block,
                                at,
                                LookupAnchor(Rect(origin, size.toSize()), block.vertical),
                                image = frame,
                                token = tokens.find {
                                    at in
                                        it.start until it.end
                                },
                            )
                        }
                    },
            ) {
                val box = Rect(Offset.Zero, size)
                fun fill(start: Int, end: Int, color: Color) {
                    for (cell in overlay.boxes(box, start, end)) drawRect(color, cell.topLeft, cell.size)
                }
                if (tokens.isNotEmpty()) {
                    for (word in tokens) fill(word.start, word.end, word.tint(a.jiten))
                } else {
                    for (score in scores) fill(score.start, score.end, score.tint())
                }
                val mark = a.study.mark
                if (mark?.block == block) fill(mark.start, mark.end, Color(0x8842DCC2))
                drawRect(Color(0xBB54E3D4), style = Stroke(1.dp.toPx()))
            }
        }
    }
}
