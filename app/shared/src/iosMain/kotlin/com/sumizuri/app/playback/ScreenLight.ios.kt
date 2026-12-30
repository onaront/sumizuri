package com.sumizuri.app.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import platform.UIKit.UIScreen

@Composable
actual fun rememberScreenLight(): ScreenLight? {
    val light = remember {
        object : ScreenLight {
            override fun now(): Float = UIScreen.mainScreen.brightness.toFloat()

            override fun set(share: Float) {
                UIScreen.mainScreen.brightness = share.coerceIn(0f, 1f).toDouble()
            }
        }
    }
    DisposableEffect(light) {
        val before = light.now()
        onDispose { light.set(before) }
    }
    return light
}
