package app.carry.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val TOTAL_STEPS = 5

private val stepTitles = listOf(
    "Find drive",
    "Sign in",
    "Pick folder",
    "What to back up",
    "Done",
)

@Composable
fun OnboardingSteps(current: Int, modifier: Modifier = Modifier) {
    val step = current.coerceIn(1, TOTAL_STEPS)
    val title = stepTitles[step - 1]
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Step $step of $TOTAL_STEPS · $title",
            color = Mist,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        LinearProgressIndicator(
            progress = { step / TOTAL_STEPS.toFloat() },
            modifier = Modifier.fillMaxWidth(),
            color = Sky,
            trackColor = Panel,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(TOTAL_STEPS) { index ->
                val n = index + 1
                val dot = when {
                    n == step -> Sky
                    n < step -> Good
                    else -> Dim.copy(alpha = 0.45f)
                }
                Box(
                    Modifier
                        .size(if (n == step) 9.dp else 7.dp)
                        .clip(CircleShape)
                        .background(dot),
                )
            }
        }
    }
}