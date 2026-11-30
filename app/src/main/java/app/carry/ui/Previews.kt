package app.carry.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

@Preview(showBackground = true, backgroundColor = 0xFF07111C, widthDp = 360)
@Composable
private fun PreviewOnboardingSteps() {
    CarryTheme { OnboardingSteps(current = 3) }
}

@Preview(showBackground = true, backgroundColor = 0xFF07111C)
@Composable
private fun PreviewLayoutPick() {
    CarryTheme {
        OnboardingSteps(current = 4)
    }
}