package ru.merrcurys.seacard.core.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize

import ru.merrcurys.seacard.core.design.wallet.WalletColorScheme

enum class GradientColorOption(val color: Color) {
    BLUE(BerlinAzure),
    GREEN(GreenGradient),
    PURPLE(PurpleGradient),
    RED(RedGradient),
    ORANGE(OrangeGradient)
}

@Composable
fun SeaCardTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = WalletColorScheme,
        typography = Typography,
        content = content
    )
}

@Composable
fun GradientBackground(
    gradientColor: Color = BerlinAzure,
    content: @Composable () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        val gradient = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to gradientColor,
                0.6f to BlackBackground,
                1.0f to BlackBackground
            )
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(gradient)
        ) {}
        content()
    }
}

@Composable
fun DynamicGradientBackground(
    colors: List<Color>,
    content: @Composable () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        val gradient = if (colors.size > 1) {
            Brush.verticalGradient(colors)
        } else {
            null
        }
        if (gradient != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(gradient)
            ) {}
        } else {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(colors.firstOrNull() ?: Color.White)
            ) {}
        }
        content()
    }
}
