package com.sumizuri.app.playback

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.media3.common.VideoSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

// The picture a view shows as a PNG in the full size of the video, or null when the system does not give it away.
internal suspend fun pictureOf(view: SurfaceView, size: VideoSize): ByteArray? {
    if (!view.holder.surface.isValid || size.width <= 0 || size.height <= 0) return null
    val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
    val copied = suspendCancellableCoroutine { done ->
        runCatching {
            PixelCopy.request(view, bitmap, { done.resume(it == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
        }.onFailure { done.resume(false) }
    }
    if (!copied) return null
    return withContext(Dispatchers.Default) {
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
