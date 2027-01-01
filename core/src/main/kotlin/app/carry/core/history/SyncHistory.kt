package app.carry.core.history

import kotlinx.serialization.Serializable

@Serializable
enum class SyncTrigger {
    SCHEDULED,
    BACKSTOP,
    MANUAL,
}

@Serializable
enum class SyncOutcome {
    SUCCESS,
    PARTIAL,
    FAILED,
    SKIPPED_NO_WIFI,
    SKIPPED_ALREADY_DONE,
    SKIPPED_NO_DESTINATION,
    SKIPPED_PERMISSION,
    SKIPPED_NOTHING_TO_DO,
}

@Serializable
data class SyncJob(
    val id: String,
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long,
    val trigger: SyncTrigger,
    val outcome: SyncOutcome,
    val copied: Int = 0,
    /** Files already on the drive or skipped by start date. */
    val skipped: Int = 0,
    val failed: Int = 0,
    val bytesCopied: Long = 0,
    val errorMessage: String? = null,
) {
    val durationMs: Long get() = (finishedAtEpochMs - startedAtEpochMs).coerceAtLeast(0)
}

object SyncHistory {
    const val MAX_ENTRIES = 30

    fun append(existing: List<SyncJob>, job: SyncJob): List<SyncJob> =
        (listOf(job) + existing).take(MAX_ENTRIES)

    fun outcome(
        copied: Int,
        skipped: Int,
        failed: Int,
        preflight: SyncOutcome? = null,
    ): SyncOutcome {
        preflight?.let { return it }
        return when {
            failed > 0 && copied > 0 -> SyncOutcome.PARTIAL
            failed > 0 -> SyncOutcome.FAILED
            copied == 0 && skipped == 0 -> SyncOutcome.SKIPPED_NOTHING_TO_DO
            else -> SyncOutcome.SUCCESS
        }
    }

    fun durationLabel(durationMs: Long): String {
        if (durationMs < 1_000) return "${durationMs} ms"
        val seconds = durationMs / 1_000
        if (seconds < 60) return "${seconds}s"
        val minutes = seconds / 60
        val rem = seconds % 60
        return if (rem == 0L) "${minutes}m" else "${minutes}m ${rem}s"
    }

    fun triggerLabel(trigger: SyncTrigger): String = when (trigger) {
        SyncTrigger.SCHEDULED -> "Scheduled"
        SyncTrigger.BACKSTOP -> "Backstop"
        SyncTrigger.MANUAL -> "Back up now"
    }

    fun outcomeLabel(outcome: SyncOutcome): String = when (outcome) {
        SyncOutcome.SUCCESS -> "Success"
        SyncOutcome.PARTIAL -> "Partial"
        SyncOutcome.FAILED -> "Failed"
        SyncOutcome.SKIPPED_NO_WIFI -> "Skipped — not on Wi‑Fi"
        SyncOutcome.SKIPPED_ALREADY_DONE -> "Skipped — already copied this slot"
        SyncOutcome.SKIPPED_NO_DESTINATION -> "Skipped — no destination"
        SyncOutcome.SKIPPED_PERMISSION -> "Skipped — photos access off"
        SyncOutcome.SKIPPED_NOTHING_TO_DO -> "Nothing to copy"
    }
}