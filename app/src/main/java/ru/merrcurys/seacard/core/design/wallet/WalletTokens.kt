package ru.merrcurys.seacard.core.design.wallet

import androidx.compose.ui.graphics.Color
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.unit.dp

/** Shared checkout palette. Native Views use the same integer ARGB constants. */
object WalletPalette {
    const val BG = -15657189
    const val PANEL = -14669522
    const val BORDER = -13616576
    const val INK = -722954
    const val MUTED = -4931388
    const val ACCENT = -7216952
    const val ACCENT_INK = -15387092
}
internal val Bg = Color(WalletPalette.BG)
internal val Panel = Color(WalletPalette.PANEL)
internal val Border = Color(WalletPalette.BORDER)
internal val Ink = Color(WalletPalette.INK)
internal val Muted = Color(WalletPalette.MUTED)
internal val Accent = Color(WalletPalette.ACCENT)
internal val AccentInk = Color(WalletPalette.ACCENT_INK)

/** Four-dp base grid; one shared left edge and measured row sizes. */
object WalletGrid {
    val XS = 4.dp
    val S = 8.dp
    val M = 12.dp
    val Edge = 16.dp
    val L = 24.dp
    val XL = 32.dp
    val Touch = 48.dp
    val Row = 64.dp
    val LogoWidth = 56.dp
    val LogoHeight = 40.dp
    val Radius = 14.dp
    val CardRadius = 16.dp
    val PrimaryAction = 56.dp
    val MaxContent = 560.dp
    val RowTextInset = LogoWidth + M
}

internal val WalletColorScheme = darkColorScheme(
    primary=Accent, onPrimary=AccentInk, secondary=Accent, onSecondary=AccentInk,
    background=Bg, onBackground=Ink, surface=Panel, onSurface=Ink,
    onSurfaceVariant=Muted, outline=Border, outlineVariant=Border,
    primaryContainer=Color(0xFF21483D),onPrimaryContainer=Color(0xFFBAF3DF),
    secondaryContainer=Color(0xFF293A3A),onSecondaryContainer=Ink,
    tertiary=Color(0xFFA8C9D9),onTertiary=Color(0xFF18343F),
    tertiaryContainer=Color(0xFF253E49),onTertiaryContainer=Ink,
    surfaceVariant=Panel,surfaceTint=Accent,
    surfaceContainerLowest=Bg,surfaceContainerLow=Color(0xFF192126),
    surfaceContainer=Panel,surfaceContainerHigh=Color(0xFF29343A),
    surfaceContainerHighest=Color(0xFF303A40),
    error=Color(0xFFFFB4AB),onError=Color(0xFF690005),
    errorContainer=Color(0xFF472B2B),onErrorContainer=Color(0xFFFFDAD6)
)
