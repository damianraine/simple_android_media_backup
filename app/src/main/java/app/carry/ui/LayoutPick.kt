package app.carry.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carry.AppContainer
import app.carry.core.model.Layout
import kotlinx.coroutines.launch

@Composable
fun LayoutPickScreen(container: AppContainer, navigator: Navigator) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    Column(
        Modifier
            .fillMaxSize()
            .background(Ink)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        OnboardingSteps(current = 4)
        Wordmark(40.sp)
        Text("Choose what to back up", color = Mist, fontSize = 28.sp, fontWeight = FontWeight.Black)
        Text(
            "This only changes how files are arranged on the drive. Carry still copies camera, WhatsApp, and album photos — never overwrites.",
            color = Dim,
            fontSize = 16.sp,
        )
        FocusCard(
            onClick = {
                scope.launch { container.settings.update { it.copy(layout = Layout.YEAR_MONTH) } }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Year and month", color = Mist, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("2026/03/photo.jpg — easy to browse by date.", color = Dim, fontSize = 15.sp)
                if (settings.layout == Layout.YEAR_MONTH) Text("Selected", color = Good, fontSize = 14.sp)
            }
        }
        FocusCard(
            onClick = {
                scope.launch { container.settings.update { it.copy(layout = Layout.SOURCE_FOLDER) } }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Phone album folders", color = Mist, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Camera/photo.jpg — mirrors where the file lives on the phone.", color = Dim, fontSize = 15.sp)
                if (settings.layout == Layout.SOURCE_FOLDER) Text("Selected", color = Good, fontSize = 14.sp)
            }
        }
        ActionButton("Done", primary = true, modifier = Modifier.fillMaxWidth()) {
            if (Build.VERSION.SDK_INT >= 33) {
                notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            navigator.replace(Route.Home)
        }
    }
}