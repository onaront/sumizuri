package com.sumizuri.app.playback

import android.provider.Settings
import android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import com.sumizuri.app.activity

// The darkest the app makes the screen, so it never goes black.
private const val Darkest = 0.01f

@Composable
actual fun rememberScreenLight(): ScreenLight? {
    val view = LocalView.current
    val window = remember(view) { view.context.activity()?.window } ?: return null
    val light = remember(window) {
        object : ScreenLight {
            // The window says nothing until the app set it, and then the setting of the system tells how bright it is.
            override fun now(): Float = window.attributes.screenBrightness.takeIf { it >= 0f }
                ?: (
                    Settings.System.getInt(window.context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) /
                        255f
                    )

            override fun set(share: Float) {
                window.attributes = window.attributes.apply { screenBrightness = share.coerceIn(Darkest, 1f) }
            }
        }
    }
    DisposableEffect(window) {
        onDispose { window.attributes = window.attributes.apply { screenBrightness = BRIGHTNESS_OVERRIDE_NONE } }
    }
    return light
}
