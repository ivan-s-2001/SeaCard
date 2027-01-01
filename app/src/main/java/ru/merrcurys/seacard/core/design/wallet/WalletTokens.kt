package ru.merrcurys.seacard.core.design.wallet

import androidx.compose.ui.graphics.Color
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.mutableStateOf
import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.unit.dp

enum class WalletAppearance(val label:String) { LIGHT("Светлая"), DARK("Тёмная"), SYSTEM("Как в системе") }

/** Exact neutral colours from the approved MoreKart HTML, shared by native Views and Compose. */
object WalletPalette {
    private const val KEY="wallet_appearance"
    private val current=mutableStateOf(WalletAppearance.LIGHT)
    private val systemDark=mutableStateOf(false)
    val appearance get()=current.value
    val isDark get()=appearance==WalletAppearance.DARK||(appearance==WalletAppearance.SYSTEM&&systemDark.value)
    fun initialize(context:Context){
        val prefs=context.getSharedPreferences("settings",Context.MODE_PRIVATE)
        current.value=runCatching{WalletAppearance.valueOf(prefs.getString(KEY,WalletAppearance.LIGHT.name).orEmpty())}.getOrDefault(WalletAppearance.LIGHT)
        refreshSystem(context)
    }
    fun refreshSystem(context:Context){
        systemDark.value=(context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES
    }
    fun setAppearance(context:Context,value:WalletAppearance){
        context.getSharedPreferences("settings",Context.MODE_PRIVATE).edit().putString(KEY,value.name).apply()
        current.value=value;refreshSystem(context)
    }
    private fun tone(light:Long,dark:Long)=if(isDark)dark.toInt() else light.toInt()
    val BG get()=tone(0xFFF5F5F8,0xFF121319)
    val PANEL get()=tone(0xFFFFFFFF,0xFF202129)
    val BORDER get()=tone(0xFFE7E7EC,0xFF32333E)
    val INK get()=tone(0xFF17171B,0xFFF7F7FA)
    val MUTED get()=tone(0xFF656671,0xFFB3B4C1)
    val ACCENT get()=tone(0xFF234DE2,0xFFA8BBFF)
    val ACCENT_INK get()=tone(0xFFFFFFFF,0xFF252F53)

    /** Shared brand tone for the stack and checkout. */
    fun cardTone(argb:Int):Int {
        fun channel(shift:Int):Int {
            val brand=(argb ushr shift) and 255
            val base=(PANEL ushr shift) and 255
            return ((brand*78+base*22+50)/100).coerceIn(0,255)
        }
        return (0xff shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
    fun luminance(argb:Int):Double {
        fun component(shift:Int):Double {
            val value=((argb ushr shift) and 255)/255.0
            return if(value<=0.04045)value/12.92 else Math.pow((value+0.055)/1.055,2.4)
        }
        return component(16)*0.2126+component(8)*0.7152+component(0)*0.0722
    }
    /** Choose the higher contrast of black and white (minimum 4.5:1). */
    fun cardForeground(tone:Int):Int=if(luminance(tone)>0.179)0xff000000.toInt() else 0xffffffff.toInt()
}
internal val Bg get() = Color(WalletPalette.BG)
internal val Panel get() = Color(WalletPalette.PANEL)
internal val Border get() = Color(WalletPalette.BORDER)
internal val Ink get() = Color(WalletPalette.INK)
internal val Muted get() = Color(WalletPalette.MUTED)
internal val Accent get() = Color(WalletPalette.ACCENT)
internal val AccentInk get() = Color(WalletPalette.ACCENT_INK)

/** Four-dp base grid; one shared left edge and measured row sizes. */
object WalletGrid {
    val XS = 4.dp
    val S = 8.dp
    val M = 12.dp
    val Edge = 18.dp
    val L = 24.dp
    val XL = 32.dp
    val Touch = 48.dp
    val Row = 64.dp
    val LogoWidth = 56.dp
    val LogoHeight = 40.dp
    val Radius = 18.dp
    val CardRadius = 24.dp
    val PrimaryAction = 56.dp
    val MaxContent = 560.dp
    val RowTextInset = LogoWidth + M
}

internal val WalletColorScheme get() = if(WalletPalette.isDark) darkColorScheme(
    primary=Accent, onPrimary=AccentInk, secondary=Accent, onSecondary=AccentInk,
    background=Bg, onBackground=Ink, surface=Panel, onSurface=Ink,
    onSurfaceVariant=Muted, outline=Border, outlineVariant=Border,
    primaryContainer=Color(0xFF252F53),onPrimaryContainer=Color(0xFFDEE5FF),
    secondaryContainer=Color(0xFF2C2D37),onSecondaryContainer=Ink,
    tertiary=Color(0xFFA8C9D9),onTertiary=Color(0xFF18343F),
    tertiaryContainer=Color(0xFF253E49),onTertiaryContainer=Ink,
    surfaceVariant=Panel,surfaceTint=Accent,
    surfaceContainerLowest=Bg,surfaceContainerLow=Color(0xFF191920),
    surfaceContainer=Panel,surfaceContainerHigh=Color(0xFF2C2D37),
    surfaceContainerHighest=Color(0xFF32333E),
    error=Color(0xFFFFB4AB),onError=Color(0xFF690005),
    errorContainer=Color(0xFF472B2B),onErrorContainer=Color(0xFFFFDAD6)
) else lightColorScheme(
    primary=Accent,onPrimary=AccentInk,secondary=Accent,onSecondary=AccentInk,
    background=Bg,onBackground=Ink,surface=Panel,onSurface=Ink,
    onSurfaceVariant=Muted,outline=Border,outlineVariant=Border,
    primaryContainer=Color(0xFFE7EDFF),onPrimaryContainer=Color(0xFF173CB7),
    secondaryContainer=Color(0xFFECECF2),onSecondaryContainer=Ink,
    tertiary=Color(0xFF234DE2),onTertiary=Color.White,
    tertiaryContainer=Color(0xFFE7EDFF),onTertiaryContainer=Color(0xFF172E83),
    surfaceVariant=Color(0xFFECECF2),surfaceTint=Color.Transparent,
    surfaceContainerLowest=Color.White,surfaceContainerLow=Bg,
    surfaceContainer=Panel,surfaceContainerHigh=Color(0xFFECECF2),
    surfaceContainerHighest=Color(0xFFE7E7EC),
    error=Color(0xFFCF2529),onError=Color.White,
    errorContainer=Color(0xFFFEE6E7),onErrorContainer=Color(0xFF8F1720)
)
