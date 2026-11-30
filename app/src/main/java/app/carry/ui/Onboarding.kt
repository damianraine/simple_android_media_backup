package app.carry.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val steps = listOf(
    "Find drive",
    "Sign in",
    "Pick folder",
    "What to back up",
    "Done",
)

@Composable
fun OnboardingSteps(current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        steps.forEachIndexed { index, label ->
            val step = index + 1
            val active = step == current
            val past = step < current
            Text(
                label,
                color = when {
                    active -> Sky
                    past -> Good
                    else -> Dim
                },
                fontSize = if (active) 13.sp else 12.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}