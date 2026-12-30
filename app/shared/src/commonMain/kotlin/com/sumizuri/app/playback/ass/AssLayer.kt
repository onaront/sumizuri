package com.sumizuri.app.playback.ass

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.rememberTextMeasurer
import com.sumizuri.app.playback.AspectMode

// The lines of a styled subtitle that show now.
class AssNow(val script: AssScript, val events: List<AssEvent>)

// How many measured lines are kept, so a sign that moves is not measured for every frame.
private const val KeptLines = 48

// Draws the styled subtitles over the picture as they were made. Lines that move are drawn for each frame, and the others only when they change. The lift raises the words at the bottom over the controls.
@Composable
fun AssLayer(now: AssNow?, video: Size, aspect: AspectMode, lift: Float, position: () -> Long, modifier: Modifier) {
    val shown = now?.takeIf { it.events.isNotEmpty() } ?: return
    val measurer = rememberTextMeasurer(KeptLines)
    val moves = shown.events.any { it.moves }
    var time by remember(shown) { mutableLongStateOf(position()) }
    LaunchedEffect(shown, moves) {
        while (moves) withFrameMillis { time = position() }
    }
    val still = remember(shown) {
        shown.events.filterNot { it.moves }.associateWith { AssReader(shown.script, it, 0).read() }
    }
    Canvas(modifier) {
        val picture = pictureIn(size, video, aspect)
        val painter = AssPainter(this, measurer, shown.script, picture, lift)
        for (event in shown.events.sortedBy { it.layer }) {
            painter.draw(event, still[event] ?: AssReader(shown.script, event, time - event.startMs).read())
        }
    }
}

// Where the picture is in the space it has, by how it fills it.
internal fun pictureIn(space: Size, video: Size, aspect: AspectMode): Rect {
    if (video.width <= 0 || video.height <= 0 || aspect == AspectMode.Stretch) return Rect(Offset.Zero, space)
    val across = space.width / video.width
    val down = space.height / video.height
    val grow = if (aspect == AspectMode.Fit) minOf(across, down) else maxOf(across, down)
    val size = Size(video.width * grow, video.height * grow)
    return Rect(Offset((space.width - size.width) / 2, (space.height - size.height) / 2), size)
}
