package ru.merrcurys.seacard.core.design.wallet

import androidx.compose.foundation.layout.*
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
    TextField(
        value=value,onValueChange=onValueChange,modifier=modifier.fillMaxWidth(),singleLine=true,
        shape=WalletShapes.medium,placeholder={Text(placeholder,color=MaterialTheme.colorScheme.onSurfaceVariant)},
        leadingIcon={Icon(Icons.Default.Search,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)},
        trailingIcon={if(value.isNotEmpty())IconButton(onClick={onValueChange("")}){Icon(Icons.Default.Close,"Очистить поиск")}},
        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
        keyboardActions=KeyboardActions(onSearch={keyboard?.hide()}),
        colors=TextFieldDefaults.colors(
            focusedContainerColor=MaterialTheme.colorScheme.surfaceVariant,unfocusedContainerColor=MaterialTheme.colorScheme.surfaceVariant,
            focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent)
    )
}

@Composable
fun WalletPrimaryButton(onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,content:@Composable RowScope.()->Unit){
    Button(onClick=onClick,modifier=modifier.heightIn(min=WalletGrid.PrimaryAction),enabled=enabled,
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
