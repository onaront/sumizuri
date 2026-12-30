package com.sumizuri.app.feature.learning

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.kit.image.pictureIn
import com.sumizuri.app.ui.language.stringResource

@Composable
internal fun BoxScope.ScanButton(visible: Boolean, index: Int, hideControls: () -> Unit) {
    val queue = LocalScan.current ?: return
    if (!queue.provider.manual) return
    val page = queue.pageAt(index) ?: return
    LaunchedEffect(page) {
        queue.selecting = false
        queue.manualFailed = false
        queue.manualEmpty = false
    }
    val study = LocalStudy.current
    val blocks = queue.results[page]
    LaunchedEffect(queue.manualFailed, queue.manualEmpty) {
        if (queue.manualFailed || queue.manualEmpty) {
            kotlinx.coroutines.delay(5000)
            queue.manualFailed = false
            queue.manualEmpty = false
        }
    }
    val label = when {
        queue.selecting -> Res.string.learn_region
        queue.manualBusy -> Res.string.learn_scanning
        queue.manualFailed -> Res.string.learn_scan_failed
        queue.manualEmpty -> Res.string.learn_scan_empty
        !visible -> return
        queue.errors[page] == true -> Res.string.learn_scan_failed
        blocks != null && blocks.isEmpty() -> Res.string.learn_scan_empty
        blocks != null -> Res.string.learn_scan_region
        queue.paused -> Res.string.learn_scan_paused
        else -> Res.string.learn_scanning
    }
    val anchor = if (visible) Alignment.CenterEnd else Alignment.TopCenter
    Surface(
        Modifier
            .align(anchor)
            .safeDrawingPadding()
            .padding(8.dp)
            .widthIn(max = 180.dp),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 6.dp,
    ) {
        Column(Modifier.padding(8.dp)) {
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
            if (!queue.manualBusy) {
                TextButton({
                    queue.manualFailed = false
                    queue.manualEmpty = false
                    queue.selecting = !queue.selecting
                    if (queue.selecting) {
                        hideControls()
                        study?.pause()
                    }
                }) {
                    Text(stringResource(if (queue.selecting) Res.string.cancel else Res.string.learn_ocr_button))
                }
            }
        }
    }
}

internal fun Rect.inPicture(image: Rect) = Rect(
    image.left + left * image.width,
    image.top + top * image.height,
    image.left + right * image.width,
    image.top + bottom * image.height,
)

internal fun selection(image: Rect, start: Offset, end: Offset, radius: Float): Rect {
    val box = if ((end - start).getDistance() < radius / 8f) {
        Rect(start, radius)
    } else {
        Rect(minOf(start.x, end.x), minOf(start.y, end.y), maxOf(start.x, end.x), maxOf(start.y, end.y))
    }
    return Rect(
        ((box.left - image.left) / image.width).coerceIn(0f, 1f),
        ((box.top - image.top) / image.height).coerceIn(0f, 1f),
        ((box.right - image.left) / image.width).coerceIn(0f, 1f),
        ((box.bottom - image.top) / image.height).coerceIn(0f, 1f),
    )
}

internal fun Modifier.selectRegion(
    page: String,
    width: Int,
    height: Int,
    bias: Float,
    preview: (Rect) -> Unit,
    scan: (Rect) -> Unit,
) = pointerInput(page, width, height, bias) {
    awaitEachGesture {
        val down = awaitFirstDown(false, PointerEventPass.Initial)
        val image = pictureIn(size.toSize(), width, height, bias)
        if (!image.contains(down.position)) return@awaitEachGesture
        down.consume()
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.singleOrNull() ?: break
            if (change.id != down.id) break
            change.consume()
            val region = selection(image, down.position, change.position, 72.dp.toPx())
            preview(region)
            if (!change.pressed) {
                if (region.width * width >= 4 && region.height * height >= 4) scan(region)
                break
            }
        }
    }
}
