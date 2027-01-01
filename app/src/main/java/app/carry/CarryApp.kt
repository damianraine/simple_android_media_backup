package app.carry

import android.app.Application
import app.carry.data.CarrySchedule
import app.carry.data.Discover
import app.carry.data.MediaIndex
import app.carry.data.ScheduleMirror
import app.carry.data.SettingsStore
import app.carry.data.SmbDestination
import app.carry.data.SyncHistoryStore
import app.carry.data.Syncer
import app.carry.data.VaultStore
import java.security.Security
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.bouncycastle.jce.provider.BouncyCastleProvider

class CarryApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Android does not ship MD4. SMB authentication still asks for it.
        Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
        Security.insertProviderAt(BouncyCastleProvider(), 1)
        container = AppContainer(this)
        CarrySchedule.channels(this)
        container.scope.launch {
            val saved = runCatching { container.settings.read() }.getOrNull()
            if (saved != null) ScheduleMirror.write(this@CarryApp, saved.syncMinutes)
            CarrySchedule.arm(this@CarryApp)
        }
    }
}

class AppContainer(context: android.content.Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    val settings = SettingsStore(context, scope)
    val history = SyncHistoryStore(context, scope)
    val vault = VaultStore(context)
    val smb = SmbDestination()
    val media = MediaIndex(context)
    val discover = Discover()
    val syncer = Syncer(context, settings, history, vault, media, smb)
}
