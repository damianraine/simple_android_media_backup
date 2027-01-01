package app.carry.ui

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carry.AppContainer
import app.carry.core.history.SyncHistory
import app.carry.core.history.SyncJob
import app.carry.core.history.SyncOutcome
import app.carry.core.text.WhenText
import java.time.ZoneId
import java.util.Locale

@Composable
fun HistoryScreen(container: AppContainer, navigator: Navigator, openJobId: String? = null) {
    val jobs by container.history.jobs.collectAsStateWithLifecycle()
    val zone = ZoneId.systemDefault()
    val selected = openJobId?.let { id -> jobs.firstOrNull { it.id == id } }
    if (selected != null) {
        HistoryDetailScreen(job = selected, zone = zone) { navigator.back() }
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(Ink)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Wordmark(40.sp)
        Text("Sync history", color = Mist, fontSize = 32.sp, fontWeight = FontWeight.Black)
        Text("Last ${SyncHistory.MAX_ENTRIES} jobs, newest first.", color = Dim, fontSize = 16.sp)
        if (jobs.isEmpty()) {
            Text("No copies recorded yet.", color = Dim, fontSize = 16.sp)
        }
        jobs.forEach { job ->
            FocusCard(onClick = { navigator.push(Route.HistoryDetail(job.id)) }, modifier = Modifier.fillMaxWidth()) {
                HistoryRow(job, zone)
            }
        }
        Pill("Back") { navigator.back() }
    }
}

@Composable
private fun HistoryRow(job: SyncJob, zone: ZoneId) {
    val outcomeColor = when (job.outcome) {
        SyncOutcome.SUCCESS, SyncOutcome.SKIPPED_NOTHING_TO_DO -> Good
        SyncOutcome.PARTIAL -> Gold
        SyncOutcome.FAILED -> Coral
        else -> Dim
    }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(WhenText.moment(job.startedAtEpochMs, zone), color = Mist, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(
            "${SyncHistory.outcomeLabel(job.outcome)} · ${SyncHistory.triggerLabel(job.trigger)} · ${SyncHistory.durationLabel(job.durationMs)}",
            color = outcomeColor,
            fontSize = 15.sp,
        )
        if (job.copied > 0 || job.skipped > 0 || job.failed > 0) {
            Text(
                "${job.copied} copied · ${job.skipped} skipped" +
                    if (job.failed > 0) " · ${job.failed} failed" else "",
                color = Dim,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
            )
        }
        job.errorMessage?.let { Text(it, color = Dim, fontSize = 14.sp, maxLines = 2) }
    }
}

@Composable
private fun HistoryDetailScreen(job: SyncJob, zone: ZoneId, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Ink)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Wordmark(36.sp)
        Text("Sync details", color = Mist, fontSize = 28.sp, fontWeight = FontWeight.Black)
        DetailLine("Started", WhenText.moment(job.startedAtEpochMs, zone))
        DetailLine("Duration", SyncHistory.durationLabel(job.durationMs))
        DetailLine("Trigger", SyncHistory.triggerLabel(job.trigger))
        DetailLine("Result", SyncHistory.outcomeLabel(job.outcome))
        DetailLine("Files copied", job.copied.toString())
        DetailLine("Files skipped", job.skipped.toString())
        if (job.failed > 0) DetailLine("Files failed", job.failed.toString())
        DetailLine("Data copied", formatBytes(job.bytesCopied))
        job.errorMessage?.let { DetailLine("Message", it) }
        Pill("Back") { onBack() }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Dim, fontSize = 14.sp)
        Text(value, color = Mist, fontSize = 17.sp)
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
  var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return String.format(Locale.UK, "%.1f %s", value, units[unit])
}