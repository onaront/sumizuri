package com.sumizuri.app.playback

import androidx.compose.runtime.Composable

// The brightness of the screen, from 0 to 1, which the player can change while it is open.
interface ScreenLight {
    fun now(): Float

    fun set(share: Float)
}

// The light of this screen, or null where the app cannot set it. It goes back to what it was when the player is left.
@Composable
expect fun rememberScreenLight(): ScreenLight?
