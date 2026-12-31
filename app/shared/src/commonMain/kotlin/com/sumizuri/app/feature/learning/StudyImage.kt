package com.sumizuri.app.feature.learning

import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.learning.Bubble
import com.sumizuri.app.feature.reader.translate.page.draw.pageWordsPainter
import com.sumizuri.app.feature.reader.translate.page.points.PagePixels
import com.sumizuri.app.feature.reader.translate.page.points.PixelRows
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.image.*
import com.sumizuri.app.ui.kit.input.rememberCopyText
import com.sumizuri.app.ui.kit.input.rememberFileSaver
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.*
import okio.FileSystem
import okio.Path
import kotlin.random.Random

internal fun Bubble.bounds(image: Rect) = Rect(
    image.left + left * image.width,
    image.top + top * image.height,
    image.left + right * image.width,
    image.top + bottom * image.height,
)

@Composable
internal fun StudyImage(
    page: String,
    slices: List<ImageBitmap>,
    modifier: Modifier,
    fit: ImageFit,
    bias: Float,
    visible: (() -> ClosedFloatingPointRange<Float>?)?,
) {
    val study = LocalStudy.current
    val queue = LocalScan.current
    val blocks = if (queue?.overlay == true) queue.results[page].orEmpty() else emptyList()
    if (study == null || queue == null || (blocks.isEmpty() && !queue.selecting && !queue.provider.manual)) {
        SlicedImage(slices, modifier, fit, bias, visible, pageWordsPainter(page))
        return
    }
    var selected by remember(page) { mutableStateOf<Bubble?>(null) }
    val width = slices.first().width
    val height = slices.sumOf { it.height }
    val scope = rememberCoroutineScope()
    var area by remember(page, queue.selecting) { mutableStateOf<Rect?>(null) }
    val window = LocalWindowInfo.current
    val layout = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val pixels = remember(slices) { PagePixels(slices.map(::PixelRows)) }
    val overlays = remember(blocks, pixels) { blocks.associateWith(::WordOverlay) }
    val input = if (queue.selecting) {
        modifier.selectRegion(page, width, height, bias, { area = it }) { rect ->
            queue.selecting = false
            study.pause()
            scope.launch { selected = queue.region(slices, rect) }
        }
    } else if (blocks.isEmpty()) {
        modifier
    } else {
        modifier.onGloballyPositioned { layout.value = it }.pointerInput(page, overlays, bias, study, width, height) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val picture = pictureIn(size.toSize(), width, height, bias)
                val bubble = blocks
                    .filter { it.bounds(picture).contains(down.position) }
                    .minByOrNull { (it.right - it.left) * (it.bottom - it.top) }
                if (bubble == null) return@awaitEachGesture
                down.consume()
                val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    val up = waitForUpOrCancellation() ?: return@withTimeoutOrNull false
                    if ((up.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        return@withTimeoutOrNull false
                    }
                    up.consume()
                    true
                }
                if (released == false) return@awaitEachGesture
                val at = overlays.getValue(bubble).letter(bubble.bounds(picture), down.position, pixels)
                if (released == null || at == null) {
                    study.clearLookup()
                    study.pause()
                    selected = bubble
                } else {
                    val coords = layout.value?.takeIf { it.isAttached }
                    val line = bubble.bounds(picture)
                    val bounds = if (coords == null) {
                        line
                    } else {
                        Rect(
                            coords.localToWindow(line.topLeft),
                            coords.localToWindow(line.bottomRight),
                        )
                    }
                    study.tap(
                        page,
                        bubble,
                        at,
                        bounds.center.y > window.containerSize.height / 2f,
                        LookupAnchor(bounds, bubble.vertical),
                    )
                }
            }
        }
    }
    val highlighted = remember(study.profile, blocks) {
        if (study.profile.highlight) {
            blocks.filter { block -> study.profile.saved.any { it.term in block.text } }.toSet()
        } else {
            emptySet()
        }
    }
    val mastery = remember(study.mastery, blocks) {
        study.mastery?.let { scores -> blocks.associateWith { scores.spans(it.text) } }
    }
    val mark = study.mark?.takeIf { it.page == page }
    SlicedImage(slices, input, fit, bias, visible) { picture ->
        area?.let { region ->
            val box = region.inPicture(picture)
            drawRect(Color(0x55008497), box.topLeft, box.size)
            drawRect(Color.White, box.topLeft, box.size, style = Stroke(2.dp.toPx()))
        }
        for (block in blocks) {
            val box = block.bounds(picture)
            for (span in mastery?.get(block).orEmpty()) {
                for (cell in overlays.getValue(block).boxes(box, span.start, span.end)) {
                    drawRect(span.tint(), cell.topLeft, cell.size)
                }
            }
            if (block in highlighted) drawRect(Color(0x55F2AC00), box.topLeft, box.size)
            if (study.profile.showOutlines) {
                drawRect(Color(0xAA008497), box.topLeft, box.size, style = Stroke(1.5.dp.toPx()))
            }
            if (mark != null && mark.block == block) {
                for (cell in overlays.getValue(block).boxes(box, mark.start, mark.end)) {
                    drawRect(Color(0x8838C6D1), cell.topLeft, cell.size)
                }
            }
        }
    }
    selected?.let { block ->
        BubbleDialog(
            block,
            slices,
            study,
            if (queue.provider.manual) {
                (
                    {
                        selected = null
                        queue.selecting = true
                    }
                    )
            } else {
                null
            },
        ) { selected = null }
    }
}

internal fun TextLayoutResult.letterAt(point: Offset): Int? {
    val index = getOffsetForPosition(point)
    val length = layoutInput.text.length
    return listOf(index, index - 1).firstOrNull { it in 0 until length && getBoundingBox(it).contains(point) }
}

@Composable
private fun BubbleDialog(
    block: Bubble,
    slices: List<ImageBitmap>,
    study: Study,
    scan: (() -> Unit)?,
    dismiss: () -> Unit,
) {
    val copy = rememberCopyText()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    AlertDialog(
        dismiss,
        title = { Text(stringResource(Res.string.learn_bubble)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    study.marked(block.text),
                    Modifier.pointerInput(block) {
                        detectTapGestures { point ->
                            layout
                                ?.letterAt(
                                    point,
                                )?.let { if (study.pick(block.text, it)) dismiss() }
                        }
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    onTextLayout = { layout = it },
                )
                TextButton({ copy(block.text) }) { Text(stringResource(Res.string.learn_copy_bubble)) }
                Capture(block, slices)
                if (scan != null) TextButton(scan) { Text(stringResource(Res.string.ocr_area)) }
            }
        },
        confirmButton = { TextButton(dismiss) { Text(stringResource(Res.string.close)) } },
    )
}

@Composable
private fun Capture(block: Bubble, slices: List<ImageBitmap>) {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Path?>(null) }
    var failed by remember { mutableStateOf(false) }
    val save = rememberFileSaver { ok ->
        pending?.let { quietly { FileSystem.SYSTEM.delete(it) } }
        pending = null
        failed = !ok
    }
    TextButton({
        val file = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "bubble-${Random.nextLong()}.jpg"
        pending = file
        scope.launch {
            try {
                val bytes =
                    withContext(
                        Dispatchers.Default,
                    ) { captureArea(Rect(block.left, block.top, block.right, block.bottom), slices) }
                withContext(Dispatchers.IO) { FileSystem.SYSTEM.write(file) { write(bytes) } }
                save("bubble.jpg", file)
            } catch (e: Exception) {
                quietly { FileSystem.SYSTEM.delete(file) }
                pending = null
                if (e is CancellationException) throw e
                failed = true
            }
        }
    }, enabled = pending == null) { Text(stringResource(Res.string.learn_capture)) }
    if (failed) Text(stringResource(Res.string.learn_capture_error), color = MaterialTheme.colorScheme.error)
}

internal fun captureArea(block: Rect, slices: List<ImageBitmap>, limit: Int = 2048): ByteArray {
    val box = block.inPicture(Rect(0f, 0f, slices.first().width.toFloat(), slices.sumOf { it.height }.toFloat()))
    val scale = minOf(1f, limit.toFloat() / maxOf(box.width, box.height))
    val image = ImageBitmap(maxOf(1, (box.width * scale).toInt()), maxOf(1, (box.height * scale).toInt()))
    val canvas = Canvas(image)
    canvas.scale(scale, scale)
    var y = 0f
    for (slice in slices) {
        if (y < box.bottom &&
            y + slice.height > box.top
        ) {
            canvas.drawImage(slice, Offset(-box.left, y - box.top), Paint())
        }
        y += slice.height
    }
    return try {
        checkNotNull(encodePicture(image))
    } finally {
        listOf(image).release()
    }
}
