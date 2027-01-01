package ru.merrcurys.seacard.core.design.wallet

import androidx.compose.ui.graphics.Color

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
