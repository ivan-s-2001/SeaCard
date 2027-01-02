package ru.merrcurys.seacard.core.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.lerp
import ru.merrcurys.seacard.core.design.wallet.WalletShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import android.content.ContextWrapper
import ru.merrcurys.seacard.core.design.wallet.WalletPalette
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
    transparent: Boolean = false,
    content: @Composable () -> Unit
) {
    val context=LocalContext.current
    val dark=WalletPalette.isDark
    LaunchedEffect(context,dark){
        var c=context
        while(c is ContextWrapper&&c !is ComponentActivity&&c.baseContext!==c)c=c.baseContext
        (c as? ComponentActivity)?.applySeaCardSystemBarColors()
    }
    MaterialTheme(
        colorScheme = WalletColorScheme,
        typography = Typography,
        shapes = WalletShapes,
        content = { Surface(Modifier.fillMaxSize(),color=if (transparent) Color.Transparent else MaterialTheme.colorScheme.background,content=content) }
    )
}

@Composable
fun GradientBackground(
    gradientColor: Color = BerlinAzure,
    content: @Composable () -> Unit
) {
    val base=MaterialTheme.colorScheme.background
    // Older per-user gradient preferences must not recolour new neutral chrome.
    Box(Modifier.fillMaxSize().background(base)){content()}
}

@Composable
fun DynamicGradientBackground(
    colors: List<Color>,
    content: @Composable () -> Unit
) {
    // Card colours belong to the card, not to the app chrome or controls.
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)){content()}
}
