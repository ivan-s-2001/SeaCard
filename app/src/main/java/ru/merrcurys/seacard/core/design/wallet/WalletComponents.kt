package ru.merrcurys.seacard.core.design.wallet

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import ru.merrcurys.seacard.R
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
    val focus = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    TextField(
        value=value,onValueChange=onValueChange,modifier=modifier.fillMaxWidth()
            .border(1.dp, if (focused) Accent else Color.Transparent, WalletShapes.medium),
        interactionSource=interaction, singleLine=true,
        shape=WalletShapes.medium,placeholder={Text(placeholder,color=MaterialTheme.colorScheme.onSurfaceVariant)},
        leadingIcon={Icon(Icons.Default.Search,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)},
        trailingIcon={if(value.isNotEmpty())IconButton(onClick={onValueChange("")}){Icon(Icons.Default.Close,"Очистить поиск")}},
        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
        keyboardActions=KeyboardActions(onSearch={focus.clearFocus();keyboard?.hide()}),
        colors=TextFieldDefaults.colors(
            focusedContainerColor=MaterialTheme.colorScheme.surface,unfocusedContainerColor=MaterialTheme.colorScheme.surface,
            focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent)
    )
}

@Composable
fun WalletPrimaryButton(onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,content:@Composable RowScope.()->Unit){
    Button(onClick=onClick,modifier=modifier.heightIn(min=WalletGrid.PrimaryAction),enabled=enabled,
        shape=WalletShapes.medium,colors=ButtonDefaults.buttonColors(containerColor=MaterialTheme.colorScheme.onBackground,contentColor=MaterialTheme.colorScheme.background),content=content)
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

@Composable
internal fun walletKeyboardOpen(): Boolean = WindowInsets.ime.getBottom(LocalDensity.current) > 0

/** One shell for both main destinations. With the IME open leave room for the results. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WalletScaffold(
    title: String,
    brand: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
    bottomBar: @Composable () -> Unit,
    content: @Composable (PaddingValues) -> Unit
) {
    val keyboardOpen = walletKeyboardOpen()
    Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            modifier = Modifier.widthIn(max = WalletGrid.MaxContent).fillMaxSize(),
            containerColor = Bg, contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = {
                        if (brand) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WalletGrid.S)) {
                                if (LocalDensity.current.fontScale <= 1.4f) {
                                    Image(painterResource(R.drawable.kartenok), null, Modifier.size(36.dp))
                                }
                                WalletTitle(title, large = true)
                            }
                        } else WalletTitle(title, large = true)
                    },
                    actions = actions,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Bg, titleContentColor = Ink, actionIconContentColor = Ink
                    )
                )
            },
            bottomBar = {
                if (!keyboardOpen) Surface(color = Bg, modifier = Modifier.navigationBarsPadding()) {
                    bottomBar()
                }
            },
            content = content
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WalletSheet(
    title: String, onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val state = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = state,
        containerColor = Panel, contentColor = Ink,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false)
    ) {
        BackHandler(onBack = onDismiss)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = WalletGrid.Edge).padding(bottom = WalletGrid.L),
            verticalArrangement = Arrangement.spacedBy(WalletGrid.XS)
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = WalletGrid.Touch), verticalAlignment = Alignment.CenterVertically) {
                WalletTitle(title, Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Закрыть", tint = Muted) }
            }
            content()
        }
    }
}

@Composable
internal fun WalletOption(
    title: String, icon: ImageVector, description: String? = null,
    destructive: Boolean = false, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = WalletGrid.Row)
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = WalletGrid.S),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WalletGrid.M)
    ) {
        Box(
            Modifier.size(42.dp).background(if (destructive) colors.errorContainer else colors.primaryContainer, WalletShapes.small),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = if (destructive) colors.onErrorContainer else colors.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (destructive) colors.error else Ink)
            if (description != null) Text(description, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        if (!destructive) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted)
    }
}

@Composable
internal fun WalletEmpty(
    title: String, subtitle: String, icon: ImageVector,
    action: String? = null, onAction: () -> Unit = {}
) {
    val compact = walletKeyboardOpen()
    val type = MaterialTheme.typography
    Column(
        Modifier.fillMaxWidth().padding(vertical = if (compact) WalletGrid.XS else WalletGrid.L, horizontal = WalletGrid.S),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) WalletGrid.XS else WalletGrid.S)
    ) {
        if (!compact) {
            Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primaryContainer, WalletShapes.large),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Text(title, style = if (compact) type.titleMedium else type.titleLarge, color = Ink, textAlign = TextAlign.Center)
        Text(subtitle, style = if (compact) type.bodySmall else type.bodyMedium, color = Muted, textAlign = TextAlign.Center)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}
