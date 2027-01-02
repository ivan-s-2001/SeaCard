package ru.merrcurys.seacard.core.design.wallet

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

val WalletShapes = Shapes(
    extraSmall=RoundedCornerShape(8.dp),
    small=RoundedCornerShape(10.dp),
    medium=RoundedCornerShape(WalletGrid.Radius),
    large=RoundedCornerShape(WalletGrid.CardRadius),
    extraLarge=RoundedCornerShape(24.dp)
)

/** The same headline hierarchy on wallet, editor, catalogue and settings screens. */
@Composable
fun WalletTitle(text:String,modifier:Modifier=Modifier,large:Boolean=false) {
    Text(text,modifier,style=if(large)MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall,
        color=MaterialTheme.colorScheme.onSurface,maxLines=2,overflow=TextOverflow.Ellipsis)
}

@Composable
fun WalletSearchField(value:String,onValueChange:(String)->Unit,placeholder:String,modifier:Modifier=Modifier){
    val keyboard=LocalSoftwareKeyboardController.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val outline by animateColorAsState(if (focused) Ink.copy(alpha = .46f) else Border.copy(alpha = .52f),
        tween(140), label = "search focus")
    TextField(
        value=value,onValueChange=onValueChange,interactionSource=interaction,
        modifier=modifier.fillMaxWidth().border(1.dp,outline,WalletShapes.medium),singleLine=true,
        shape=WalletShapes.medium,placeholder={Text(placeholder,color=MaterialTheme.colorScheme.onSurfaceVariant)},
        leadingIcon={Icon(Icons.Default.Search,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)},
        trailingIcon={if(value.isNotEmpty())IconButton(onClick={onValueChange("")}){Icon(Icons.Default.Close,"Очистить поиск")}},
        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
        keyboardActions=KeyboardActions(onSearch={keyboard?.hide()}),
        colors=TextFieldDefaults.colors(
            focusedContainerColor=Panel,unfocusedContainerColor=Panel,
            focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent)
    )
}

@Composable
fun WalletPrimaryButton(onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,content:@Composable RowScope.()->Unit){
    val interaction = remember { MutableInteractionSource() }
    Button(onClick=onClick,modifier=modifier.heightIn(min=WalletGrid.PrimaryAction).walletPress(interaction),
        interactionSource=interaction,enabled=enabled,
        shape=RoundedCornerShape(22.dp),colors=ButtonDefaults.buttonColors(containerColor=MaterialTheme.colorScheme.primary,contentColor=MaterialTheme.colorScheme.onPrimary),content=content)
}

@Composable
fun WalletFormField(value:String,onValueChange:(String)->Unit,label:String,modifier:Modifier=Modifier,
    singleLine:Boolean=true,readOnly:Boolean=false,isError:Boolean=false,supportingText:(@Composable ()->Unit)?=null){
    OutlinedTextField(value=value,onValueChange=onValueChange,label={Text(label)},singleLine=singleLine,
        readOnly=readOnly,isError=isError,supportingText=supportingText,modifier=modifier.fillMaxWidth(),
        shape=WalletShapes.medium,
        colors=OutlinedTextFieldDefaults.colors(
            focusedContainerColor=MaterialTheme.colorScheme.surface,
            unfocusedContainerColor=MaterialTheme.colorScheme.surface,
            focusedBorderColor=MaterialTheme.colorScheme.primary,
            unfocusedBorderColor=MaterialTheme.colorScheme.outlineVariant))
}

/** Change only the drawing layer. A held touch never moves the target or its neighbours. */
@Composable
internal fun Modifier.walletPress(source: MutableInteractionSource, amount: Float = .978f): Modifier {
    val down by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (down) amount else 1f, tween(if (down) 80 else 155), label = "press")
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/** A single moving indicator, with both labels always present for TalkBack. */
@Composable
internal fun WalletSegments(
    first: String, second: String, secondSelected: Boolean,
    onSelect: (Boolean) -> Unit, modifier: Modifier = Modifier,
    firstCount: Int? = null, secondCount: Int? = null
) {
    val progress = animateFloatAsState(if (secondSelected) 1f else 0f, tween(210), label = "filter")
    val track = if (WalletPalette.isDark) Border.copy(alpha = .55f) else Border.copy(alpha = .7f)
    BoxWithConstraints(modifier.fillMaxWidth().background(track, WalletShapes.medium).padding(4.dp)) {
        val cell = maxWidth / 2
        Box(Modifier.matchParentSize().offset { IntOffset((cell.toPx() * progress.value).roundToInt(), 0) }) {
            Surface(Modifier.width(cell).fillMaxHeight(), shape = RoundedCornerShape(14.dp),
                color = Panel, shadowElevation = 1.dp) {}
        }
        Row(Modifier.fillMaxWidth().selectableGroup().height(IntrinsicSize.Min)) {
            listOf(first, second).forEachIndexed { index, label ->
                val selected = (index == 1) == secondSelected
                val count = if (index == 0) firstCount else secondCount
                val tint by animateColorAsState(if (selected) Ink else Muted, tween(130), label = "label")
                Row(Modifier.weight(1f).fillMaxHeight().heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .selectable(selected, role = Role.Tab) { if (!selected) onSelect(index == 1) }
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center, color = tint)
                    if (count != null && cell >= 150.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.1f) {
                        Spacer(Modifier.width(6.dp))
                        Text(count.toString(), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            }
        }
    }
}
