package ru.merrcurys.seacard.core.design

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun type(size:Int,line:Int,weight:FontWeight=FontWeight.Normal,tracking:Float=0f)=TextStyle(
    fontFamily=FontFamily.Default,fontWeight=weight,fontSize=size.sp,lineHeight=line.sp,letterSpacing=tracking.sp
)
val Typography = Typography(
    headlineLarge=type(32,38,FontWeight.SemiBold,-0.5f),
    headlineMedium=type(28,34,FontWeight.SemiBold,-0.4f),
    headlineSmall=type(24,30,FontWeight.SemiBold,-0.2f),
    titleLarge=type(20,26,FontWeight.SemiBold),
    titleMedium=type(16,22,FontWeight.SemiBold),
    titleSmall=type(14,20,FontWeight.Medium),
    bodyLarge=type(16,24),bodyMedium=type(14,20),bodySmall=type(13,18),
    labelLarge=type(14,20,FontWeight.Medium),labelMedium=type(12,16,FontWeight.Medium)
)
