package com.sumizuri.app.playback

import androidx.compose.runtime.mutableStateOf
import com.sun.jna.Memory
import com.sun.jna.Pointer
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Pixmap
import java.util.concurrent.ConcurrentLinkedDeque

// A video up to this wide is always drawn whole, and a wider one only as far as the window shows it.
private const val UsualWidest = 1920

// The widest frame drawn at all.
private const val MostWide = 3840

// How many frames may wait for the screen before no more are made.
private const val MostWaiting = 3

// The frames of the video, drawn by mpv into memory and handed to the screen as images.
class MpvPicture {
    // The newest frame, which the surface draws.
    val frame = mutableStateOf<Image?>(null)

    @Volatile internal var width = 0

    @Volatile internal var height = 0

    // How wide the picture is on the screen in pixels, and the widest the person wants it drawn, with 0 for as wide as the screen needs.
    @Volatile internal var space = 0

    @Volatile internal var widest = 0

    // The frames made and not yet passed by the screen, the oldest first. The screen frees the ones before the frame it drew, on its own thread, so no frame is freed while it is drawn.
    private val made = ConcurrentLinkedDeque<Image>()
    private var buffer: Memory? = null
    private val target = MpvFrameTarget()

    // Draws the frame mpv has ready and makes an image of it.
    internal fun draw(mpv: MpvApi, context: Pointer) {
        val sourceWidth = width
        val sourceHeight = height
        if (sourceWidth <= 0 || sourceHeight <= 0) return
        val limit = if (widest > 0) widest else space.coerceIn(UsualWidest, MostWide)
        // An even width keeps the rows in step for every way of drawing.
        val wide = (sourceWidth.coerceAtMost(limit) and 1.inv()).coerceAtLeast(2)
        val high = (sourceHeight.toLong() * wide / sourceWidth).toInt().coerceAtLeast(1)
        val bytes = wide * 4L * high
        val memory = buffer?.takeIf { it.size() == bytes } ?: Memory(bytes).also { buffer = it }
        if (target.render(mpv, context, memory, wide, high)) show(memory, wide, high)
    }

    private fun show(memory: Memory, wide: Int, high: Int) {
        // A screen that has fallen behind, or is out of sight, gets no more frames until it catches up.
        if (made.size >= MostWaiting) return
        // The kind of picture with no alpha, as mpv leaves that byte empty and a smooth scaling would turn the whole picture black.
        val info = ImageInfo(wide, high, ColorType.RGB_888X, ColorAlphaType.OPAQUE)
        // The image takes its own copy of the memory, straight from where mpv drew it.
        val image = Pixmap.make(info, Pointer.nativeValue(memory), wide * 4).use { Image.makeFromPixmap(it) }
        made.addLast(image)
        frame.value = image
    }

    // Called by the screen once it has drawn a frame: every frame made before it is freed.
    internal fun drawn(image: Image) {
        while (true) {
            val oldest = made.peekFirst() ?: return
            if (oldest === image) return
            made.pollFirst()?.close()
        }
    }

    // The screen may still be drawing one of these, so they are not freed here. The garbage collector frees each once nothing holds it.
    internal fun clear() {
        frame.value = null
        made.clear()
    }
}
