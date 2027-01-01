package app.carry.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carry.core.history.SyncJob
import app.carry.core.store.HistoryCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import app.carry.core.history.SyncHistory

private val Context.historyDataStore by preferencesDataStore("carry_history")

class SyncHistoryStore(context: Context, scope: CoroutineScope) {
    private val data = context.applicationContext.historyDataStore
    private val key = stringPreferencesKey("jobs")

    val jobs: StateFlow<List<SyncJob>> = data.data
        .map { HistoryCodec.decode(it[key]) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    suspend fun read(): List<SyncJob> = HistoryCodec.decode(data.data.first()[key])

    suspend fun append(job: SyncJob) {
        data.edit { prefs ->
            val next = SyncHistory.append(HistoryCodec.decode(prefs[key]), job)
            prefs[key] = HistoryCodec.encode(next)
        }
    }
}