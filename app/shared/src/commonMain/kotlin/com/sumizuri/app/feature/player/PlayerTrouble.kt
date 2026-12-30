package com.sumizuri.app.feature.player

import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.playback.PlayerEngine
import com.sumizuri.app.playback.PlayerProblem

// Decides what follows when a video stops by itself: starting again from the same place while that may help, or the failure.
internal class PlayerTrouble(
    private val engine: PlayerEngine,
    private val log: PlaybackLog,
    private val recover: (at: Long) -> Unit,
    private val fail: (PlayerFailure) -> Unit,
) {
    private val retries = RetryBudget()

    fun reset() = retries.reset()

    fun onError(problem: PlayerProblem, message: String) {
        log.add("Engine error: $message", problem = true)
        val position = engine.state.value.positionMs
        val network = PlayerErrors.isNetwork(message)
        if ((network || PlayerErrors.isGlitch(message)) && retries.take(position)) {
            val why = if (network) "Connection dropped" else "Playback stopped after a damaged piece"
            log.add("$why at ${formatTime(position)}: starting again from there", problem = true)
            recover(position)
        } else {
            fail(failureOf(problem, message))
        }
    }

    // Whether the video ended before its end, which is taken care of here.
    fun stoppedEarly(): Boolean {
        val now = engine.state.value
        AppLog.info("player", "the video ended at ${now.positionMs} ms of ${now.durationMs} ms")
        if (!brokeOff(now, log)) return false
        // A stream no player can read is not tried again, since another start breaks the same way.
        val unreadable = now.message?.takeIf(PlayerErrors::isUnreadable)
        if (unreadable == null && retries.take(now.positionMs)) {
            recover(now.positionMs)
        } else {
            fail(failureOf(PlayerProblem.Failed, unreadable ?: StoppedEarly))
        }
        return true
    }
}
