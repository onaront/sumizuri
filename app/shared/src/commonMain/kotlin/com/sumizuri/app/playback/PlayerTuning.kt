package com.sumizuri.app.playback

import com.sumizuri.app.data.model.player.Sharpness

// How an engine works, as the person set it: the seconds loaded ahead with 0 for the usual, whether to use less data, whether loud and quiet parts are brought together, and on a computer how sharp and how wide the picture is drawn.
data class PlayerTuning(
    val bufferSeconds: Int = 0,
    val lessData: Boolean = false,
    val evenSound: Boolean = false,
    val sharpness: Sharpness = Sharpness.Off,
    val widest: Int = 0,
)
