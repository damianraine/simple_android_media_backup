package app.carry.core.store

import app.carry.core.history.SyncJob
import app.carry.core.json.CarryJson
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

object HistoryCodec {
    fun encode(jobs: List<SyncJob>): String = CarryJson.json.encodeToString(jobs)

    fun decode(raw: String?): List<SyncJob> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            CarryJson.json.decodeFromString<List<SyncJob>>(raw)
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }
}