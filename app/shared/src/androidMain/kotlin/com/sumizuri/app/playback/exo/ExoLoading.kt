package com.sumizuri.app.playback.exo

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import com.sumizuri.app.playback.PlayerTuning

// How many seconds are loaded ahead while data is saved and nothing else was picked.
private const val SavingSeconds = 20

// Loading stops at the seconds wanted and goes on once this share of them is left, so the network can rest in between.
private const val AgainAt = 0.8f

// Decides how far ahead a video is loaded, as the person set it, or the usual way when nothing was set. The memory of the app always sets an end.
@OptIn(UnstableApi::class)
internal class SetLoading : DefaultLoadControl() {
    @Volatile var tuning = PlayerTuning()
    private var loading = true

    // A third of the memory the app may use, so pictures and pages keep theirs.
    private val mostBytes = Runtime.getRuntime().maxMemory() / 3

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        val now = tuning
        val seconds = if (now.bufferSeconds == 0 && now.lessData) SavingSeconds else now.bufferSeconds
        if (seconds == 0) return super.shouldContinueLoading(parameters)
        val wanted = seconds * 1_000_000L
        val ahead = parameters.bufferedDurationUs
        if (getAllocator(parameters.playerId).totalBytesAllocated >= mostBytes) return false
        loading = if (loading) ahead < wanted else ahead < (wanted * AgainAt).toLong()
        return loading
    }
}
