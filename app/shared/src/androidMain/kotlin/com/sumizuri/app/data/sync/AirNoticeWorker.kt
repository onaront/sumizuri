package com.sumizuri.app.data.sync

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.sumizuri.app.AndroidApp
import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.core.log.StartGuard
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.anilist.AirNotice
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.navigation.AppLinks
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.notice_channel_air
import org.jetbrains.compose.resources.getString
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val AirChannel = "episodes_airing"
private const val AirWork = "air-notice"

// How many are planned at once. The next ones are planned when one of these was told.
private const val PlannedAtOnce = 12

// An episode told this long after it aired is no news any more, as when the phone was off.
private const val TooLateMs = 24 * 3_600_000L

// How late an alarm may come, which is the least Android allows without asking the person.
private const val AlarmWindowMs = 10 * 60_000L

private const val TitleKey = "title"
private const val NameKey = "name"
private const val EpisodeKey = "episode"
private const val AtKey = "at"

private val AirNotice.work: String get() = "$AirWork-$key"

private fun airRequest(one: AirNotice): OneTimeWorkRequest.Builder = OneTimeWorkRequestBuilder<AirNoticeWorker>()
    .setInputData(
        workDataOf(TitleKey to one.titleId, NameKey to one.name, EpisodeKey to one.episode, AtKey to one.at),
    ).addTag(AirWork)

// Wakes the planned work of an episode close to its hour. Android may hold back the work of a closed app for half an hour, while an alarm comes within minutes. The work alone still tells after a restart, which drops alarms.
class AirAlarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val one = AirNotice(
            intent.getLongExtra(TitleKey, 0),
            intent.getStringExtra(NameKey).orEmpty(),
            intent.getIntExtra(EpisodeKey, 0),
            intent.getLongExtra(AtKey, 0),
        )
        val work = WorkManager.getInstance(context)
        val done = goAsync()
        thread {
            quietly {
                // An episode that was told, or is not wanted any more, has no work waiting.
                val waits = work.getWorkInfosForUniqueWork(one.work).get().any { it.state == WorkInfo.State.ENQUEUED }
                val now = airRequest(one)
                if (Build.VERSION.SDK_INT >= 31) now.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                if (waits) work.enqueueUniqueWork(one.work, ExistingWorkPolicy.REPLACE, now.build()).result.get()
            }
            done.finish()
        }
    }

    companion object {
        internal fun set(one: AirNotice) {
            val context = AndroidApp.context
            val intent = Intent(context, AirAlarm::class.java)
                .setAction(one.work)
                .putExtra(TitleKey, one.titleId)
                .putExtra(NameKey, one.name)
                .putExtra(EpisodeKey, one.episode)
                .putExtra(AtKey, one.at)
            val fire = PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            context
                .getSystemService(AlarmManager::class.java)
                ?.setWindow(AlarmManager.RTC_WAKEUP, one.at, AlarmWindowMs, fire)
        }
    }
}

// Plans a notice for each of the next episodes. One that airs at this moment is left alone, as it may be telling right now.
internal object AirPlan {
    private var planned: List<AirNotice>? = null

    @Synchronized
    fun set(coming: List<AirNotice>) {
        val work = WorkManager.getInstance(AndroidApp.context)
        val next = coming.take(PlannedAtOnce)
        val before = planned ?: emptyList<AirNotice>().also { work.cancelAllWorkByTag(AirWork) }
        val now = nowMillis()
        before.filter { it.at > now && it !in next }.forEach { work.cancelUniqueWork(it.work) }
        for (one in next.filter { it !in before }) {
            val request = airRequest(one).setInitialDelay((one.at - now).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            work.enqueueUniqueWork(one.work, ExistingWorkPolicy.REPLACE, request.build())
            AirAlarm.set(one)
        }
        if (next != before) AppLog.info("updates", "${next.size} notices of episodes that air are planned")
        planned = next
    }
}

// Tells of an episode at the hour it airs, and plans the ones after it, so they come with the app closed too.
class AirNoticeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (StartGuard.holding.value) return Result.success()
        val container = AndroidApp.profiles().container.value
        val hidden = container.lock.hidesNames
        val airs = AirNotice(
            inputData.getLong(TitleKey, 0),
            inputData
                .getString(NameKey)
                .orEmpty()
                .takeUnless { hidden }
                .orEmpty(),
            inputData.getInt(EpisodeKey, 0),
            inputData.getLong(AtKey, 0),
        )
        if (container.airNotices.on() && nowMillis() - airs.at < TooLateMs) show(airs)
        AirPlan.set(container.airNotices.coming(hidden, fresh = false))
        return Result.success()
    }

    private suspend fun show(airs: AirNotice) {
        val context = applicationContext
        if (!canNotify(context)) return
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(
                    AirChannel,
                    getString(Res.string.notice_channel_air),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }
        val (head, text) = airWords(airs)
        val link = openLink(context, AppLinks.titleLink(airs.titleId, read = false), airs.titleId * 2)
        val notice = NotificationCompat
            .Builder(context, AirChannel)
            .setSmallIcon(noticeIcon(context))
            .setContentTitle(head)
            .setContentText(text)
            .setGroup(NewsGroup)
            .setContentIntent(link)
            .setAutoCancel(true)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(AirWork, noticeIdOf(airs.titleId), notice)
        AppLog.info("updates", "told of an episode that airs")
    }
}
