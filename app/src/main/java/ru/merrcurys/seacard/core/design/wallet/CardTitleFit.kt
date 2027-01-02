package ru.merrcurys.seacard.core.design.wallet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Fit the longest word with the actual typeface before wrapping a card name.
 * Preserve wrapping between words; never shrink a readable title because a multiword
 * label has many characters overall. Extremely long unbroken labels still ellipsize. */
@Composable
internal fun fitCardTitle(
    title:String,
    availableWidth:Dp,
    preferred:TextUnit,
    style:TextStyle,
    weight:FontWeight=FontWeight.Bold,
    minimum:TextUnit=16.sp
):TextUnit {
    val measurer=rememberTextMeasurer()
    val density=LocalDensity.current
    val available=with(density){(availableWidth-3.dp).toPx().coerceAtLeast(1f)}
    return remember(title,available,preferred,style,weight,minimum,measurer,density){
        val maxWord=title.split(Regex("\\s+")).filter{it.isNotBlank()}.maxOfOrNull{word->
            measurer.measure(
                text=AnnotatedString(word),
                style=style.copy(fontSize=preferred,fontWeight=weight),
                maxLines=1,softWrap=false
            ).size.width
        }?:0
        if(maxWord<=available||maxWord==0)preferred
        else (preferred.value*(available/maxWord)).coerceIn(minimum.value.coerceAtMost(preferred.value),preferred.value).sp
    }
}
