package app.carry.data

import android.content.Context
import app.carry.core.history.SyncHistory
import app.carry.core.history.SyncJob
import app.carry.core.history.SyncOutcome
import app.carry.core.history.SyncTrigger
import app.carry.core.model.SyncReport
import app.carry.core.sync.BackupPaths
import app.carry.core.sync.BackupPlan
import app.carry.core.sync.MediaFilter
import app.carry.core.sync.SyncClock
import app.carry.core.text.Quiet
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SyncLive(
    val running: Boolean = false,
    val line: String = "",
    val copied: Int = 0,
    val total: Int = 0,
)

class Syncer(
    private val context: Context,
    private val settingsStore: SettingsStore,
    private val historyStore: SyncHistoryStore,
    private val vault: VaultStore,
    private val media: MediaIndex,
    private val smb: SmbDestination,
) {
    private val gate = Mutex()
    private val liveState = MutableStateFlow(SyncLive())
    val live: StateFlow<SyncLive> = liveState.asStateFlow()

    /** @return true when WorkManager should retry this job. */
    suspend fun run(manual: Boolean, trigger: SyncTrigger): Boolean = gate.withLock {
        withContext(Dispatchers.IO) {
            val startedAt = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            val now = ZonedDateTime.now(zone)
            val settings = settingsStore.read()
            val slot = SyncClock.slotId(now, settings.syncMinutes)
            if (!manual && SyncClock.normalize(settings.syncMinutes).isEmpty()) {
                return@withContext false
            }
            if (slot != null && SyncClock.alreadyDone(settings.completedSlot, slot, manual)) {
                finishBackground(settings.notifyOnComplete, manual, trigger, startedAt,
                    SyncOutcome.SKIPPED_ALREADY_DONE, 0, 0, 0, 0,
                    "This time slot already finished.",)
                return@withContext false
            }
            val destination = settings.active()
            if (destination == null) {
                finishBackground(settings.notifyOnComplete, manual, trigger, startedAt,
                    SyncOutcome.SKIPPED_NO_DESTINATION, 0, 0, 0, 0, null)
                return@withContext false
            }
            if (!MediaAccess.granted(context)) {
                val note = "Photos permission is off."
                remember(settingsStore, slot, report(startedAt, 0, 0, 0, 0, note), markSlot = false)
                finishBackground(settings.notifyOnComplete, manual, trigger, startedAt,
                    SyncOutcome.SKIPPED_PERMISSION, 0, 0, 0, 0, note)
                return@withContext false
            }
            val password = vault.password(destination.id)
            liveState.value = SyncLive(running = true, line = "Reading this phone")
            try {
                val scanned = media.scan()
                val keep = scanned.filter { MediaFilter.kept(it.takenEpochMs, settings.startFromEpochDay, zone) }
                val older = scanned.size - keep.size
                if (keep.isEmpty()) {
                    val note = if (older > 0) "Nothing on or after the start date." else "Nothing new."
                    remember(settingsStore, slot, report(startedAt, 0, 0, older, 0, note), markSlot = !manual)
                    finishBackground(settings.notifyOnComplete, manual, trigger, startedAt,
                        SyncOutcome.SKIPPED_NOTHING_TO_DO, 0, older, 0, 0, note)
                    return@withContext false
                }
                val wanted = keep.map { BackupPaths.relative(it, settings.layout, zone) }
                liveState.value = SyncLive(running = true, line = "Checking the drive", total = keep.size)
                var copied = 0
                var failed = 0
                var already = 0
                var bytesCopied = 0L
                var lastError: String? = null
                smb.session(destination, password) { io ->
                    val remote = io.list(BackupPaths.parentsOf(wanted))
                    val plan = BackupPlan.plan(keep, remote, settings.layout, zone)
                    already = plan.alreadyThere
                    liveState.value = liveState.value.copy(total = plan.copies.size, line = "Copying")
                    plan.copies.forEachIndexed { index, item ->
                        liveState.value = liveState.value.copy(
                            line = item.media.name,
                            copied = copied,
                            total = plan.copies.size,
                        )
                        val stream = media.open(item.media.key)
                        if (stream == null) {
                            failed++
                            lastError = "Could not read ${item.media.name}."
                            return@forEachIndexed
                        }
                        try {
                            io.put(item.relativePath, stream)
                            copied++
                            bytesCopied += item.media.size
                        } catch (_: AlreadyThere) {
                            already++
                        } catch (error: Exception) {
                            failed++
                            lastError = explain(error, listOfNotNull(password))
                        }
                        if (index % 5 == 0) {
                            liveState.value = liveState.value.copy(copied = copied)
                        }
                    }
                }
                val skipped = already + older
                val note = when {
                    failed > 0 && copied == 0 -> lastError ?: "The copy did not finish."
                    failed > 0 -> "Copied $copied. $failed did not finish."
                    copied == 0 -> "Nothing new."
                    else -> "Copied $copied."
                }
                val finished = failed == 0 || copied > 0
                val outcome = SyncHistory.outcome(copied, skipped, failed)
                remember(
                    settingsStore,
                    slot,
                    report(startedAt, copied, already, older, failed, note),
                    markSlot = finished && !manual,
                )
                finishBackground(
                    settings.notifyOnComplete,
                    manual,
                    trigger,
                    startedAt,
                    outcome,
                    copied,
                    skipped,
                    failed,
                    bytesCopied,
                    if (outcome == SyncOutcome.FAILED || outcome == SyncOutcome.PARTIAL) lastError ?: note else null,
                )
                !finished
            } catch (error: Exception) {
                val note = explain(error, listOfNotNull(password))
                remember(settingsStore, slot, report(startedAt, 0, 0, 0, 1, note), markSlot = false)
                finishBackground(settings.notifyOnComplete, manual, trigger, startedAt,
                    SyncOutcome.FAILED, 0, 0, 1, 0, note)
                true
            } finally {
                liveState.value = SyncLive()
                SyncNotify.dismissProgress(context)
            }
        }
    }

    /** Called when WorkManager never started the worker because Wi‑Fi was missing. */
    suspend fun recordSkippedNoWifi(trigger: SyncTrigger, manual: Boolean) {
        val settings = settingsStore.read()
        val startedAt = System.currentTimeMillis()
        finishBackground(
            settings.notifyOnComplete,
            manual,
            trigger,
            startedAt,
            SyncOutcome.SKIPPED_NO_WIFI,
            0,
            0,
            0,
            0,
            "Not on Wi‑Fi yet. Carry will run when the phone joins your home network.",
        )
    }

    suspend fun recordRetriesExhausted(trigger: SyncTrigger, manual: Boolean) {
        val settings = settingsStore.read()
        val startedAt = System.currentTimeMillis()
        finishBackground(
            settings.notifyOnComplete,
            manual,
            trigger,
            startedAt,
            SyncOutcome.FAILED,
            0,
            0,
            0,
            0,
            "Gave up after several tries. Open Carry to see details.",
        )
    }

    private suspend fun finishBackground(
        notify: Boolean,
        manual: Boolean,
        trigger: SyncTrigger,
        startedAt: Long,
        outcome: SyncOutcome,
        copied: Int,
        skipped: Int,
        failed: Int,
        bytesCopied: Long,
        errorMessage: String?,
    ) {
        val job = SyncJob(
            id = UUID.randomUUID().toString(),
            startedAtEpochMs = startedAt,
            finishedAtEpochMs = System.currentTimeMillis(),
            trigger = if (manual) SyncTrigger.MANUAL else trigger,
            outcome = outcome,
            copied = copied,
            skipped = skipped,
            failed = failed,
            bytesCopied = bytesCopied,
            errorMessage = errorMessage,
        )
        historyStore.append(job)
        if (notify && !manual) {
            SyncNotify.completion(context, job)
        }
    }
}

private suspend fun remember(store: SettingsStore, slot: String?, report: SyncReport, markSlot: Boolean) {
    store.update { current ->
        current.copy(
            lastSync = report,
            completedSlot = if (markSlot && slot != null) slot else current.completedSlot,
        )
    }
}

private fun report(
    atEpochMs: Long,
    copied: Int,
    already: Int,
    older: Int,
    failed: Int,
    note: String,
) = SyncReport(
    atEpochMs = atEpochMs,
    copied = copied,
    alreadyThere = already,
    older = older,
    failed = failed,
    note = note,
)

fun explain(error: Throwable, secrets: Collection<String> = emptyList()): String {
    val raw = generateSequence(error) { it.cause }.mapNotNull { it.message }.firstOrNull { it.isNotBlank() }.orEmpty()
    val message = Quiet.redact(raw, secrets)
    return when {
        error is CarryException -> message.ifBlank { "Something went wrong." }
        message.contains("LOGON_FAILURE", true) -> "That name or password was refused."
        message.contains("STATUS_ACCESS_DENIED", true) -> "This account cannot open that folder."
        message.contains("BAD_NETWORK_NAME", true) -> "That share name is not on this drive."
        message.contains("timed out", true) || message.contains("timeout", true) -> "The drive did not answer in time."
        message.contains("Connection refused", true) || message.contains("ECONNREFUSED", true) ->
            "Nothing is sharing files at that address."
        message.contains("UnknownHost", true) || message.contains("unreachable", true) ->
            "That address could not be found."
        message.isBlank() -> "Something went wrong."
        else -> message.lineSequence().first().take(220)
    }
}