package app.carry.core

import app.carry.core.history.SyncHistory
import app.carry.core.history.SyncJob
import app.carry.core.history.SyncOutcome
import app.carry.core.history.SyncTrigger
import app.carry.core.store.HistoryCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SyncHistoryTest {
    @Test
    fun appendKeepsNewestFirstAndCapsAtThirty() {
        val existing = List(30) { index ->
            job("old-$index", started = index.toLong())
        }
        val next = job("new", started = 9_999)
        val merged = SyncHistory.append(existing, next)
        assertEquals(30, merged.size)
        assertEquals("new", merged.first().id)
        assertEquals("old-28", merged.last().id)
    }

    @Test
    fun outcomeFromCounts() {
        assertEquals(SyncOutcome.SUCCESS, SyncHistory.outcome(copied = 2, skipped = 1, failed = 0))
        assertEquals(SyncOutcome.PARTIAL, SyncHistory.outcome(copied = 1, skipped = 0, failed = 1))
        assertEquals(SyncOutcome.FAILED, SyncHistory.outcome(copied = 0, skipped = 0, failed = 2))
        assertEquals(
            SyncOutcome.SKIPPED_NO_WIFI,
            SyncHistory.outcome(0, 0, 0, SyncOutcome.SKIPPED_NO_WIFI),
        )
    }

    @Test
    fun historyCodecRoundTrip() {
        val jobs = listOf(
            job("a", trigger = SyncTrigger.BACKSTOP, outcome = SyncOutcome.PARTIAL),
            job("b", trigger = SyncTrigger.MANUAL),
        )
        val raw = HistoryCodec.encode(jobs)
        val decoded = HistoryCodec.decode(raw)
        assertEquals(jobs, decoded)
    }

    @Test
    fun durationLabelReadsCleanly() {
        assertEquals("450 ms", SyncHistory.durationLabel(450))
        assertEquals("12s", SyncHistory.durationLabel(12_000))
        assertTrue(SyncHistory.durationLabel(125_000).contains("m"))
    }

    private fun job(
        id: String,
        started: Long = 1_000,
        trigger: SyncTrigger = SyncTrigger.SCHEDULED,
        outcome: SyncOutcome = SyncOutcome.SUCCESS,
    ) = SyncJob(
        id = id,
        startedAtEpochMs = started,
        finishedAtEpochMs = started + 500,
        trigger = trigger,
        outcome = outcome,
        copied = 1,
        skipped = 0,
        failed = 0,
        bytesCopied = 1024,
    )
}