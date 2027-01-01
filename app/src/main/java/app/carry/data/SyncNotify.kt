package app.carry.data

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.carry.MainActivity
import app.carry.R
import app.carry.core.history.SyncHistory
import app.carry.core.history.SyncJob
import app.carry.core.history.SyncOutcome

object SyncNotify {
    const val CHANNEL_PROGRESS = CarrySchedule.CHANNEL_PROGRESS
    const val CHANNEL_COMPLETE = CarrySchedule.CHANNEL_COMPLETE
    private const val PROGRESS_ID = 42
    private const val COMPLETE_ID = 43

    fun progress(context: Context, line: String, copied: Int, total: Int): android.app.Notification {
        val open = openApp(context, null)
        val body = if (total > 0) "$line · $copied of $total" else line
        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setContentTitle("Carry")
            .setContentText(body)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    fun completion(context: Context, job: SyncJob) {
        if (!canPost(context)) return
        val open = openApp(context, job.id)
        val title = when (job.outcome) {
            SyncOutcome.SUCCESS, SyncOutcome.SKIPPED_NOTHING_TO_DO -> "Backup finished"
            SyncOutcome.PARTIAL -> "Backup partly finished"
            SyncOutcome.FAILED -> "Backup failed"
            else -> "Backup skipped"
        }
        val text = when (job.outcome) {
            SyncOutcome.SUCCESS ->
                "${job.copied} new · ${job.skipped} skipped"
            SyncOutcome.PARTIAL ->
                "${job.copied} copied · ${job.failed} failed"
            SyncOutcome.FAILED ->
                job.errorMessage ?: "Could not finish the copy."
            SyncOutcome.SKIPPED_NOTHING_TO_DO ->
                job.errorMessage ?: "Nothing new to copy."
            else -> job.errorMessage ?: SyncHistory.outcomeLabel(job.outcome)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSmallIcon(R.drawable.ic_stat)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(job.id.hashCode() and 0x7FFF, notification)
    }

    fun dismissProgress(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(PROGRESS_ID)
    }

    fun progressNotificationId(): Int = PROGRESS_ID

    private fun openApp(context: Context, historyId: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (historyId != null) intent.putExtra(MainActivity.EXTRA_HISTORY_ID, historyId)
        return PendingIntent.getActivity(
            context,
            if (historyId == null) 1 else historyId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
}