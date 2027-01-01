package app.carry.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.carry.CarryApp
import app.carry.core.history.SyncTrigger
import app.carry.core.sync.SyncClock
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** The saved copy times, readable from an alarm without opening the settings store. */
object ScheduleMirror {
    private const val FILE = "carry_schedule"
    private const val KEY = "sync_minutes"

    fun read(context: Context): List<Int> {
        val prefs = prefs(context)
        if (!prefs.contains(KEY)) return SyncClock.usual
        val raw = prefs.getString(KEY, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return SyncClock.normalize(raw.split(',').mapNotNull { it.toIntOrNull() })
    }

    fun write(context: Context, minutes: List<Int>) {
        val clean = SyncClock.normalize(minutes)
        prefs(context).edit().putString(KEY, clean.joinToString(",")).apply()
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

/**
 * One alarm for the next saved time, plus a quiet WorkManager backstop.
 * The backstop does nothing when that slot already finished, so a phone that slept through
 * the alarm still copies once, and a phone that did not does not copy twice.
 */
object CarrySchedule {
    private const val WORK = "carry-sync"
    private const val BACKSTOP = "carry-sync-backstop"
    const val CHANNEL_PROGRESS = "carry-sync-progress"
    const val CHANNEL_COMPLETE = "carry-sync-complete"
    const val KEY_MANUAL = "manual"
    const val KEY_TRIGGER = "trigger"
    const val MAX_ATTEMPTS = 5

    fun arm(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = pending(context)
        val next = SyncClock.nextAlarm(ZonedDateTime.now(), ScheduleMirror.read(context))
        if (next == null) {
            alarms.cancel(pending)
            WorkManager.getInstance(context).cancelUniqueWork(BACKSTOP)
            return
        }
        val at = next.toInstant().toEpochMilli()
        val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
        if (exact) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
        ensureBackstop(context)
    }

    fun enqueue(context: Context, manual: Boolean) {
        val trigger = if (manual) SyncTrigger.MANUAL else SyncTrigger.SCHEDULED
        val builder = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(wifiConstraints())
            .setInputData(
                workDataOf(
                    KEY_MANUAL to manual,
                    KEY_TRIGGER to trigger.name,
                ),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
        if (manual) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        val request = builder.build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK,
            if (manual) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun channels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val progress = NotificationChannel(
            CHANNEL_PROGRESS,
            "Copy in progress",
            NotificationManager.IMPORTANCE_LOW,
        )
        progress.description = "Shows while Carry is copying photos and videos."
        val complete = NotificationChannel(
            CHANNEL_COMPLETE,
            "Copy finished",
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        complete.description = "When a scheduled or background copy finishes."
        manager.createNotificationChannel(progress)
        manager.createNotificationChannel(complete)
    }

    private fun ensureBackstop(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(wifiConstraints())
            .setInputData(
                workDataOf(
                    KEY_MANUAL to false,
                    KEY_TRIGGER to SyncTrigger.BACKSTOP.name,
                ),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            BACKSTOP,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    private fun wifiConstraints(): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .build()

    private fun pending(context: Context): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, 18, intent, flags)
    }

    fun parseTrigger(data: androidx.work.Data): SyncTrigger {
        val raw = data.getString(KEY_TRIGGER)
        return runCatching { SyncTrigger.valueOf(raw ?: "") }.getOrElse {
            if (data.getBoolean(KEY_MANUAL, false)) SyncTrigger.MANUAL else SyncTrigger.SCHEDULED
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        CarrySchedule.enqueue(context, manual = false)
        CarrySchedule.arm(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        CarrySchedule.channels(context)
        CarrySchedule.arm(context)
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = SyncNotify.progress(applicationContext, "Copying photos and videos", 0, 0)
        return foregroundInfo(notification)
    }

    override suspend fun doWork(): Result {
        if (!NetworkCheck.onUnmeteredWifi(applicationContext)) {
            val app = applicationContext as CarryApp
            val trigger = CarrySchedule.parseTrigger(inputData)
            val manual = inputData.getBoolean(CarrySchedule.KEY_MANUAL, false)
            app.container.syncer.recordSkippedNoWifi(trigger, manual)
            return Result.success()
        }
        runCatching { setForeground(getForegroundInfo()) }
        val manual = inputData.getBoolean(CarrySchedule.KEY_MANUAL, false)
        val trigger = CarrySchedule.parseTrigger(inputData)
        val app = applicationContext as CarryApp
        val retry = app.container.syncer.run(manual, trigger)
        if (retry && runAttemptCount >= CarrySchedule.MAX_ATTEMPTS - 1) {
            app.container.syncer.recordRetriesExhausted(trigger, manual)
            return Result.failure()
        }
        return if (retry) Result.retry() else Result.success()
    }

    private fun foregroundInfo(notification: android.app.Notification): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= 34) {
            ForegroundInfo(
                SyncNotify.progressNotificationId(),
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(SyncNotify.progressNotificationId(), notification)
        }
}