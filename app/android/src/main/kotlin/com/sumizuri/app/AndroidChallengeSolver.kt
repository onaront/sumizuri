package com.sumizuri.app

import android.content.Context
import android.content.Intent
import com.sumizuri.app.source.browser.ChallengeSolver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Opens the screen with the site in it and waits until the person closes it.
class AndroidChallengeSolver(private val context: Context) : ChallengeSolver {
    // One check is passed at a time, so a second one never takes the place of the screen a person is in.
    private val showing = Mutex()

    override suspend fun solve(url: String) = showing.withLock {
        val done = CompletableDeferred<Unit>()
        ChallengeActivity.waiting = done
        context.startActivity(
            Intent(
                context,
                ChallengeActivity::class.java,
            ).putExtra(ChallengeActivity.EXTRA_URL, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        done.await()
    }
}
