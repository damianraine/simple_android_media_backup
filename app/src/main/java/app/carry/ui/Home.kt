package app.carry.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.carry.AppContainer
import app.carry.BuildConfig
import app.carry.data.BatteryHints
import app.carry.data.CarrySchedule
import app.carry.data.MediaAccess
import app.carry.data.SyncNotify
import app.carry.core.sync.SyncClock
import app.carry.core.text.WhenText
import java.time.ZoneId

@Composable
fun HomeScreen(container: AppContainer, navigator: Navigator) {
    val context = LocalContext.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val live by container.syncer.live.collectAsStateWithLifecycle()
    val work by WorkManager.getInstance(context)
        .getWorkInfosForUniqueWorkFlow("carry-sync")
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val destination = settings.active()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val notificationsGranted = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    val batteryRestricted = !BatteryHints.isIgnoringOptimizations(context)
    val waiting = work.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
    val running = live.running || work.any { it.state == WorkInfo.State.RUNNING }
    val zone = ZoneId.systemDefault()
    val nextRun = SyncClock.nextAlarm(java.time.ZonedDateTime.now(zone), settings.syncMinutes)
    Column(
        Modifier
            .fillMaxSize()
            .background(Ink)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        OnboardingSteps(current = 5)
        Wordmark(48.sp)
        Text("Copy photos and videos to your drive — one way, Wi-Fi only.", color = Dim, fontSize = 16.sp)
        if (destination == null) {
            Text("No destination yet", color = Mist, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Pick a folder on your home network to get started.", color = Dim, fontSize = 16.sp)
            ActionButton("Find your drive", primary = true, modifier = Modifier.fillMaxWidth()) {
                navigator.push(Route.Find)
            }
        } else {
            Text(destination.label, color = Mist, fontSize = 28.sp, fontWeight = FontWeight.Black)
            Text(
                "${destination.host} · ${destination.share}" +
                    if (destination.folder.isBlank()) "" else "/${destination.folder}",
                color = Dim,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
            )
            val schedule = SyncClock.normalize(settings.syncMinutes)
            if (schedule.isEmpty()) {
                Text("Scheduled copies are off. Use Back up now when you are ready.", color = Dim, fontSize = 16.sp)
            } else {
                Text(
                    "Scheduled at ${SyncClock.label(settings.syncMinutes)}, on Wi-Fi only. Existing files are never overwritten.",
                    color = Dim,
                    fontSize = 16.sp,
                )
                nextRun?.let { slot ->
                    Text(
                        "Next scheduled copy · ${WhenText.moment(slot.toInstant().toEpochMilli(), zone)}",
                        color = Sky,
                        fontSize = 15.sp,
                    )
                }
            }
        }
        if (!MediaAccess.granted(context)) {
            Text("Allow photo and video access so Carry can see what to copy.", color = Gold, fontSize = 16.sp)
            Pill("Allow access") { permission.launch(MediaAccess.permissions()) }
        }
        if (destination != null && !notificationsGranted) {
            Text(
                "Allow notifications so Carry can tell you when a background copy finishes.",
                color = Gold,
                fontSize = 16.sp,
            )
            Pill("Allow notifications") { notifications.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        if (destination != null && batteryRestricted) {
            Text(
                "Battery optimisation may delay scheduled copies on Samsung and other phones. " +
                    "Allow Carry to run in the background for reliable backups.",
                color = Gold,
                fontSize = 16.sp,
            )
            Pill("Allow unrestricted battery") { BatteryHints.requestIgnoreOptimizations(context) }
        }
        if (destination != null) {
            ActionButton(
                label = if (running) "Backing up…" else "Back up now",
                primary = true,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (running) return@ActionButton
                if (!MediaAccess.granted(context)) {
                    permission.launch(MediaAccess.permissions())
                    return@ActionButton
                }
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                CarrySchedule.enqueue(context, manual = true)
            }
        }
        when {
            running && live.total > 0 -> {
                LinearProgressIndicator(
                    progress = { live.copied.toFloat() / live.total.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth(),
                    color = Sky,
                    trackColor = Panel,
                )
                Text(
                    "${live.line} · ${live.copied} of ${live.total}",
                    color = Sky,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                )
            }
            running -> Text(live.line, color = Sky, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
            waiting -> Text("Queued — will run when Wi-Fi is available.", color = Sky, fontSize = 15.sp)
        }
        settings.lastSync?.let { report ->
            Text(
                "Last backup · ${WhenText.moment(report.atEpochMs, zone)}",
                color = Mist,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(report.note, color = Dim, fontSize = 16.sp)
            if (report.copied > 0 || report.alreadyThere > 0 || report.older > 0) {
                Text(
                    "${report.copied} new · ${report.alreadyThere} already there · ${report.older} skipped (before start date)",
                    color = Dim,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                )
            }
        }
        if (destination != null) {
            Pill("Sync history") { navigator.push(Route.History) }
        }
        Pill("Settings") { navigator.push(Route.Settings) }
        Text(
            "Carry ${BuildConfig.VERSION_NAME}",
            color = Dim,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
        )
    }
}