package com.sumizuri.app.playback.cast

import com.sumizuri.app.playback.PlayerMedia
import com.sumizuri.app.playback.PlayerState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

// A TV or a speaker on the home network that can play a video sent to it.
data class CastDevice(val id: String, val name: String, val model: String?, val host: String, val port: Int)

// Whether this system can send a video to a TV by itself. An iPhone has a button of its own for that.
expect val castInside: Boolean

// The devices on the home network, more of them as they answer, for as long as somebody looks.
expect fun findCastDevices(): Flow<List<CastDevice>>

// Connects to a device, or fails when it does not answer.
expect suspend fun connectCast(device: CastDevice): CastLink

// A device that plays what this one tells it to. It fetches the video through this device, so the app has to stay open.
interface CastLink {
    val device: CastDevice
    val state: StateFlow<PlayerState>

    // False once the device ended it, was taken by another app or cannot be reached.
    val connected: StateFlow<Boolean>

    fun open(media: PlayerMedia, startMs: Long, play: Boolean)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    fun setSpeed(speed: Float)

    fun setVolume(percent: Int)

    fun selectSubtitle(id: String?)

    fun selectAudio(id: String)

    // Stops the video on the device and lets go of it.
    fun close()
}
