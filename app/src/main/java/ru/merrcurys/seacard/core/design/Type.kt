package ru.merrcurys.seacard.core.design

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ru.merrcurys.seacard.R

// Fonts supplied in the approved MoreKart HTML; SIL OFL licences bundled in design-system.
val WalletDisplayFont=FontFamily(Font(R.font.manrope_400,FontWeight.Normal),Font(R.font.manrope_700,FontWeight.Bold))
val WalletBodyFont=FontFamily(Font(R.font.inter_400,FontWeight.Normal),Font(R.font.inter_700,FontWeight.Bold))
private fun type(size:Int,line:Int,weight:FontWeight=FontWeight.Normal,tracking:Float=0f,display:Boolean=false)=TextStyle(
    fontFamily=if(display)WalletDisplayFont else WalletBodyFont,fontWeight=weight,fontSize=size.sp,lineHeight=line.sp,letterSpacing=tracking.sp
)
val Typography = Typography(
    headlineLarge=type(34,40,FontWeight.Bold,-1.0f,true),
    headlineMedium=type(32,38,FontWeight.Bold,-1.0f,true),
    headlineSmall=type(25,31,FontWeight.Bold,-0.65f,true),
    titleLarge=type(20,25,FontWeight.Bold,-0.45f,true),
    titleMedium=type(16,22,FontWeight.Bold,-0.20f),
    titleSmall=type(14,20,FontWeight.Bold),
    bodyLarge=type(16,24),bodyMedium=type(14,20),bodySmall=type(13,18),
    labelLarge=type(14,20,FontWeight.Bold),labelMedium=type(12,16,FontWeight.Normal)
)
