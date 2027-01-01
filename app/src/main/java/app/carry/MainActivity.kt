package app.carry

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.carry.ui.CarryRoot
import app.carry.ui.CarryTheme

class MainActivity : ComponentActivity() {
    private var pendingHistoryId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0xFF07111C.toInt()),
            navigationBarStyle = SystemBarStyle.dark(0xFF07111C.toInt()),
        )
        pendingHistoryId = intent.getStringExtra(EXTRA_HISTORY_ID)
        val app = application as CarryApp
        setContent {
            CarryTheme {
                CarryRoot(
                    container = app.container,
                    pendingHistoryId = pendingHistoryId,
                    onPendingHistoryConsumed = { pendingHistoryId = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_HISTORY_ID)?.let { pendingHistoryId = it }
    }

    companion object {
        const val EXTRA_HISTORY_ID = "history_id"
    }
}