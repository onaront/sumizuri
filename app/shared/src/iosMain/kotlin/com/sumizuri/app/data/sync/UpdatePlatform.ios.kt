package com.sumizuri.app.data.sync

import androidx.compose.runtime.Composable
import com.sumizuri.app.data.anilist.AirNotice
import com.sumizuri.app.data.text.nowMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import platform.UserNotifications.*
import platform.UserNotifications.UNTimeIntervalNotificationTrigger

// The one notice about new chapters, which a newer one replaces.
private const val NewsNotice = "sumizuri-news"

// The start of the name of each notice about an episode that airs.
private const val AirPrefix = "air-"

private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

// The check of the library while the app is closed needs a task the system schedules, which is not written yet. The app checks while it is open and shows the notice itself.
actual object UpdatePlatform {
    actual val runsInBackground: Boolean = false

    actual val noticeFromApp: Boolean = true

    actual fun plan(plan: UpdatePlan) = Unit

    actual suspend fun showNews(news: List<ChapterNews>, hideNames: Boolean) {
        if (news.isEmpty()) return
        val (head, lines) = newsWords(news, hideNames, lines = 3)
        val content = UNMutableNotificationContent()
        content.setTitle(head)
        content.setBody(lines.joinToString("\n"))
        val request = UNNotificationRequest.requestWithIdentifier(NewsNotice, content, trigger = null)
        UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(
            request,
            withCompletionHandler = null,
        )
    }

    // The episodes the system was asked to tell of, or null before the first time since the app started.
    private var planned: List<AirNotice>? = null

    actual fun planAirs(coming: List<AirNotice>) {
        if (coming == planned) return
        val center = UNUserNotificationCenter.currentNotificationCenter()
        planned = coming
        center.getPendingNotificationRequestsWithCompletionHandler { waiting ->
            val old = waiting.orEmpty().filterIsInstance<UNNotificationRequest>().map { it.identifier }
            center.removePendingNotificationRequestsWithIdentifiers(old.filter { it.startsWith(AirPrefix) })
            scope.launch { coming.forEach { ask(center, it) } }
        }
    }

    private suspend fun ask(center: UNUserNotificationCenter, airs: AirNotice) {
        val wait = (airs.at - nowMillis()) / 1000.0
        if (wait < 1) return
        val (head, text) = airWords(airs)
        val content = UNMutableNotificationContent()
        content.setTitle(head)
        content.setBody(text)
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(wait, repeats = false)
        val request = UNNotificationRequest.requestWithIdentifier(AirPrefix + airs.key, content, trigger)
        center.addNotificationRequest(request, withCompletionHandler = null)
    }

    actual fun clearNews() {
        planAirs(emptyList())
        UNUserNotificationCenter
            .currentNotificationCenter()
            .removeDeliveredNotificationsWithIdentifiers(listOf(NewsNotice))
    }
}

// Notices have to be allowed by the person once, and the system asks only the first time.
@Composable
actual fun rememberNoticePermission(): () -> Unit = {
    UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(
        UNAuthorizationOptionAlert or UNAuthorizationOptionBadge,
    ) { _, _ -> }
}
