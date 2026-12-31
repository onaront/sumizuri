package com.sumizuri.app.data.sync

import androidx.compose.runtime.Composable
import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.anilist.AirNotice
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.navigation.AppLinks
import com.sumizuri.app.shared.resources.Res
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import java.util.Collections
import javax.imageio.ImageIO
import kotlin.time.Duration.Companion.milliseconds

// How long the icon that carries a notice stays in the tray, so the notice can be read and clicked away.
private const val TrayMs = 15_000L

// How often the clock is looked at while the app waits for an episode to air, and the ones told since the app started.
private const val LookMs = 30_000L
private val told: MutableSet<AirNotice> = Collections.synchronizedSet(HashSet())

// A computer has no system that runs the app while it is closed. The app checks while it is open and shows a notice of the system itself.
actual object UpdatePlatform {
    actual val runsInBackground: Boolean = false
    actual val noticeFromApp: Boolean = true

    actual fun plan(plan: UpdatePlan) = Unit

    actual suspend fun showNews(news: List<ChapterNews>, hideNames: Boolean) {
        if (news.isEmpty()) return
        val (head, lines) = newsWords(news, hideNames, lines = 3)
        // A click on the notice opens the updates in the window, brought to the front.
        showTrayNotice(head, lines.joinToString("\n")) { AppLinks.open("${AppLinks.Scheme}://updates") }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var planned: List<AirNotice> = emptyList()
    private var waiting: Job? = null

    // The app tells of them itself while it runs. One that airs while the computer sleeps is told when it wakes.
    @Synchronized
    actual fun planAirs(coming: List<AirNotice>) {
        if (coming == planned) return
        val now = nowMillis()
        val due = planned.filter { it.at <= now && it !in told }
        planned = coming
        waiting?.cancel()
        waiting = scope.launch {
            for (airs in (due + coming).sortedBy { it.at }) {
                // Short waits, as a long one does not count the time a computer sleeps.
                while (airs.at > nowMillis()) delay((airs.at - nowMillis()).coerceIn(1, LookMs).milliseconds)
                if (told.add(airs)) scope.launch { tell(airs) }
            }
        }
    }

    private suspend fun tell(airs: AirNotice) {
        val (head, text) = airWords(airs)
        showTrayNotice(head, text) { AppLinks.open(AppLinks.titleLink(airs.titleId, read = false)) }
    }

    // A notice leaves the tray by itself soon after it was shown.
    actual fun clearNews() = planAirs(emptyList())
}

// Shows a notice with an icon put in the tray of the system for a short while, since that is how Java shows one. A click brings the window to the front after doing what it is given.
internal suspend fun showTrayNotice(head: String, text: String, onClick: () -> Unit = {}) {
    if (!SystemTray.isSupported()) return
    val image =
        runCatching { ImageIO.read(Res.readBytes("drawable/app_icon.png").inputStream()) }.getOrNull()
            ?: BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
    withContext(Dispatchers.IO) {
        val tray = SystemTray.getSystemTray()
        val icon = TrayIcon(image, "Sumizuri").apply {
            isImageAutoSize = true
            addActionListener {
                onClick()
                DesktopFront.bring()
            }
        }
        try {
            tray.add(icon)
            icon.displayMessage(head, text, TrayIcon.MessageType.INFO)
            delay(TrayMs.milliseconds)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLog.warn("updates", "the notice could not be shown, ${error.message}")
        } finally {
            quietly { tray.remove(icon) }
        }
    }
}

@Composable
actual fun rememberNoticePermission(): () -> Unit = {}

// Brings the window of the app to the front, set by the window once it is made.
object DesktopFront {
    var bring: () -> Unit = {}
}
