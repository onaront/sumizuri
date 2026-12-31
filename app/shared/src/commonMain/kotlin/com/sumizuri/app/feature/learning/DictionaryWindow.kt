package com.sumizuri.app.feature.learning

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.learning.LearningProfile
import com.sumizuri.app.shared.resources.*
import com.sumizuri.app.ui.language.stringResource
import kotlin.math.roundToInt

internal data class LookupAnchor(val rect: Rect, val vertical: Boolean)

// Coordinates are relative to the safe drawing area. Use the other axis if a
// centered column would leave a popup too narrow to read.
internal fun dictionaryRect(area: Size, preferred: Size, anchor: LookupAnchor, scale: Float): Rect {
    val rect = anchor.rect
    val gap = 6f * scale
    val left = (rect.left - gap).coerceIn(0f, area.width)
    val right = (area.width - rect.right - gap).coerceIn(0f, area.width)
    val above = (rect.top - gap).coerceIn(0f, area.height)
    val below = (area.height - rect.bottom - gap).coerceIn(0f, area.height)
    val horizontalSpace = maxOf(left, right)
    val verticalSpace = maxOf(above, below)
    var w = minOf(preferred.width, area.width)
    var h = minOf(preferred.height, area.height)
    val side = horizontalSpace >= minOf(w, 220f * scale) && (anchor.vertical || verticalSpace < 150f * scale)
    if (side) {
        w = minOf(w, horizontalSpace)
        val x = if (right >= w) area.width - right else left - w
        return Rect(Offset(x, (rect.center.y - h / 2).coerceIn(0f, area.height - h)), Size(w, h))
    }
    if (verticalSpace >= 130f * scale) h = minOf(h, verticalSpace)
    val y = if (below >=
        h
    ) {
        area.height - below
    } else if (above >= h) {
        above - h
    } else if (below > above) {
        area.height - h
    } else {
        0f
    }
    return Rect(Offset((rect.center.x - w / 2).coerceIn(0f, area.width - w), y), Size(w, h))
}

@Composable
internal fun DictionaryWindow(
    profile: LearningProfile,
    anchor: LookupAnchor,
    level: Int,
    close: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp).onGloballyPositioned {
            origin = it.positionInWindow()
        },
    ) {
        val area = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val density = LocalDensity.current
        val preferred = with(density) { Size(profile.width.dp.toPx(), profile.popupHeight.dp.toPx()) }
        val rect = dictionaryRect(area, preferred, anchor.copy(rect = anchor.rect.translate(-origin)), density.density)
        var drag by remember(anchor, area, level) { mutableStateOf(Offset(0f, level * 34f * density.density)) }
        fun clamp(point: Offset) = Offset(
            point.x.coerceIn(0f, (area.width - rect.width).coerceAtLeast(0f)),
            point.y.coerceIn(0f, (area.height - rect.height).coerceAtLeast(0f)),
        )
        Surface(
            modifier = Modifier
                .offset {
                    val at = clamp(rect.topLeft + drag)
                    IntOffset(at.x.roundToInt(), at.y.roundToInt())
                }.size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() }),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = profile.popupOpacity / 100f),
            shadowElevation = 6.dp,
        ) {
            Column {
                Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(1f).fillMaxHeight().pointerInput(rect) {
                            detectDragGestures { change, delta ->
                                change.consume()
                                drag = clamp(clamp(rect.topLeft + drag) + delta) - rect.topLeft
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.DragHandle, stringResource(Res.string.hoshi_drag))
                    }
                    IconButton(close) { Icon(Icons.Outlined.Close, stringResource(Res.string.close)) }
                }
                HorizontalDivider()
                content()
            }
        }
    }
}
