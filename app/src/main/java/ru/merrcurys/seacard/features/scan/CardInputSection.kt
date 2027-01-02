package ru.merrcurys.seacard.features.scan

import ru.merrcurys.seacard.core.design.wallet.*

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Photo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.key
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import java.io.InputStream
import coil.compose.AsyncImage
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.merrcurys.seacard.core.design.GradientBackground
import ru.merrcurys.seacard.core.design.GradientUtils
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.ContentScale
import ru.merrcurys.seacard.core.barcode.BARCODE_TYPE_OPTIONS
import ru.merrcurys.seacard.core.barcode.generateBarcodeBitmap
import ru.merrcurys.seacard.core.barcode.validateBarcodeCode
import ru.merrcurys.seacard.core.utils.DominantColorExtractor
import ru.merrcurys.seacard.core.utils.FolderCreationResult
import ru.merrcurys.seacard.domain.entity.Folder
import ru.merrcurys.seacard.domain.entity.NO_FOLDER_LABEL
import ru.merrcurys.seacard.features.folders.FolderPickerRow
import ru.merrcurys.seacard.features.folders.FolderPickerSheet

/** Sample preview images off the UI thread, never allocate the full camera photograph. */
private fun sampled(open:()->InputStream?):android.graphics.Bitmap?=runCatching{
    val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    open()?.use{BitmapFactory.decodeStream(it,null,opts)}
    if(opts.outWidth<=0||opts.outHeight<=0)return null
    var sample=1
    while(maxOf(opts.outWidth,opts.outHeight)/sample>1024)sample*=2
    opts.inJustDecodeBounds=false;opts.inSampleSize=sample
    open()?.use{BitmapFactory.decodeStream(it,null,opts)}
}.getOrNull()

@Composable
fun loadBitmap(frontCoverUri:Uri?,coverAsset:String?):android.graphics.Bitmap?{
    val context=LocalContext.current
    val result by produceState<android.graphics.Bitmap?>(null,frontCoverUri,coverAsset){
        value=null
        value=withContext(Dispatchers.IO){
            frontCoverUri?.let{u->sampled{context.contentResolver.openInputStream(u)}}
                ?:coverAsset?.let{path->sampled{context.assets.open(path)}}
        }
    }
    return result
}
private val CoverPickerShape=RoundedCornerShape(18.dp)
@Composable private fun loadBitmapFromUri(uri:Uri?)=loadBitmap(uri,null)

@Composable
private fun CoverPickerSlot(
    label: String,
    modifier: Modifier = Modifier,
    bitmap: android.graphics.Bitmap?,
    onClick: () -> Unit,
    showRemove: Boolean,
    onRemove: (() -> Unit)?,
) {
    val colorScheme = MaterialTheme.colorScheme

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Text(label, fontSize = 14.sp, color = colorScheme.onSurface)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.574f)
                .graphicsLayer {
                    shape = CoverPickerShape
                    clip = true
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .background(Panel).border(1.dp,Border,CoverPickerShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Default.Image,
                    contentDescription = null,
                    tint = Muted,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        if (showRemove && onRemove != null) {
            TextButton(onClick = onRemove) {
                Text("Удалить")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BarcodeDropdownField(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    val displayLabel = options.firstOrNull { it.first == value }?.second ?: value

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = displayLabel,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled)
                .fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = colorScheme.onSurface,
                unfocusedTextColor = colorScheme.onSurface,
                disabledTextColor = colorScheme.onSurface.copy(alpha = 0.5f),
                focusedBorderColor = colorScheme.primary,
                unfocusedBorderColor = colorScheme.onSurface.copy(alpha = 0.5f),
                focusedLabelColor = colorScheme.primary,
                unfocusedLabelColor = colorScheme.onSurface.copy(alpha = 0.7f)
            )
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(colorScheme.surface)
        ) {
            options.forEach { (key, optionLabel) ->
                DropdownMenuItem(
                    text = { Text(optionLabel) },
                    onClick = {
                        onValueChange(key)
                        expanded = false
                    }
                )
            }
        }
    }
}

private fun colorIntToHsv(color: Int): FloatArray =
    FloatArray(3).also { AndroidColor.colorToHSV(color and 0xFFFFFF or 0xFF000000.toInt(), it) }

private fun hsvToOpaqueColorInt(hue: Float, saturation: Float, value: Float): Int =
    AndroidColor.HSVToColor(floatArrayOf(hue, saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f)))

private fun hsvToComposeColor(hue: Float, saturation: Float, value: Float): Color =
    Color(hsvToOpaqueColorInt(hue, saturation, value))

@Composable
private fun CardColorPreviewRow(
    selectedColor: Int,
    onPickColor: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val previewColor = Color(selectedColor)
    val borderColor = colorScheme.onSurface.copy(alpha = 0.25f)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Цвет карты",
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(previewColor)
                    .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onPickColor
                    )
            )
            FilledIconButton(
                onClick = onPickColor,
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = colorScheme.surfaceVariant,
                    contentColor = colorScheme.onSurface
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Colorize,
                    contentDescription = "Выбрать цвет"
                )
            }
        }
    }
}

@Composable
private fun CardRgbColorDialog(
    initialColor: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val initialHsv = remember(initialColor) { colorIntToHsv(initialColor) }
    var hue by remember(initialColor) { mutableStateOf(initialHsv[0]) }
    var saturation by remember(initialColor) { mutableStateOf(initialHsv[1]) }
    var value by remember(initialColor) { mutableStateOf(initialHsv[2]) }
    val previewColor = hsvToComposeColor(hue, saturation, value)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Выберите цвет") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SaturationValuePicker(
                    hue = hue,
                    saturation = saturation,
                    value = value,
                    onSaturationValueChange = { s, v ->
                        saturation = s
                        value = v
                    }
                )
                HuePickerBar(
                    hue = hue,
                    onHueChange = { hue = it }
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(previewColor)
                        .border(1.dp, colorScheme.onSurface.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(hsvToOpaqueColorInt(hue, saturation, value)) }) {
                Text("Готово")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        },
        containerColor = colorScheme.surface,
        titleContentColor = colorScheme.onSurface,
        textContentColor = colorScheme.onSurface
    )
}

@Composable
private fun SaturationValuePicker(
    hue: Float,
    saturation: Float,
    value: Float,
    onSaturationValueChange: (Float, Float) -> Unit
) {
    var areaSize by remember { mutableStateOf(IntSize.Zero) }

    fun updateFromOffset(offset: Offset) {
        if (areaSize.width == 0 || areaSize.height == 0) return
        onSaturationValueChange(
            (offset.x / areaSize.width).coerceIn(0f, 1f),
            (1f - offset.y / areaSize.height).coerceIn(0f, 1f)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(RoundedCornerShape(12.dp))
            .onSizeChanged { areaSize = it }
    ) {
        Box(Modifier.fillMaxSize().background(hsvToComposeColor(hue, 1f, 1f)))
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(listOf(Color.White, Color.Transparent))
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black))
            )
        )
        if (areaSize.width > 0 && areaSize.height > 0) {
            ColorPickerHandle(
                centerX = saturation * areaSize.width,
                centerY = (1f - value) * areaSize.height
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(areaSize) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        updateFromOffset(down.position)
                        drag(down.id) { change ->
                            updateFromOffset(change.position)
                            change.consume()
                        }
                    }
                }
        )
    }
}

@Composable
private fun HuePickerBar(
    hue: Float,
    onHueChange: (Float) -> Unit
) {
    var barSize by remember { mutableStateOf(IntSize.Zero) }

    fun updateFromOffset(offset: Offset) {
        if (barSize.width == 0) return
        onHueChange((offset.x / barSize.width).coerceIn(0f, 1f) * 360f)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .onSizeChanged { barSize = it }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFFFF0000),
                            Color(0xFFFFFF00),
                            Color(0xFF00FF00),
                            Color(0xFF00FFFF),
                            Color(0xFF0000FF),
                            Color(0xFFFF00FF),
                            Color(0xFFFF0000)
                        )
                    )
                )
        )
        if (barSize.width > 0) {
            ColorPickerHandle(
                centerX = (hue / 360f) * barSize.width,
                centerY = barSize.height / 2f,
                size = 22.dp
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(barSize) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        updateFromOffset(down.position)
                        drag(down.id) { change ->
                            updateFromOffset(change.position)
                            change.consume()
                        }
                    }
                }
        )
    }
}

@Composable
private fun ColorPickerHandle(
    centerX: Float,
    centerY: Float,
    size: Dp = 24.dp
) {
    val radiusPx = with(LocalDensity.current) { (size / 2).toPx() }
    Box(
        modifier = Modifier.offset {
            IntOffset(
                (centerX - radiusPx).toInt(),
                (centerY - radiusPx).toInt()
            )
        }
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .border(2.dp, Color.White, CircleShape)
                .border(1.dp, Color.Black.copy(alpha = 0.35f), CircleShape)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardInputSection(
    cardName: String,
    cardCode: String,
    selectedColor: Int,
    onCardNameChange: (String) -> Unit,
    onCardCodeChange: (String) -> Unit,
    onColorChange: (Int) -> Unit,
    onSaveCard: () -> Unit,
    coverAsset: String? = null,
    onBack: () -> Unit = {},
    showTopBar: Boolean = true,
    isEditMode: Boolean = false,
    frontCoverUri: Uri? = null,
    backCoverUri: Uri? = null,
    onFrontCoverPick: (() -> Unit)? = null,
    onBackCoverPick: (() -> Unit)? = null,
    onFrontCoverRemove: (() -> Unit)? = null,
    onBackCoverRemove: (() -> Unit)? = null,
    codeType: String = "code128",
    onCodeTypeChange: ((String) -> Unit)? = null,
    showBarcodeFields: Boolean = false,
    onPickBarcode: (() -> Unit)? = null,
    folderIds: Set<Long> = emptySet(),
    folders: List<Folder> = emptyList(),
    showFolderPicker: Boolean = false,
    onFolderChange: ((Set<Long>) -> Unit)? = null,
    onCreateFolder: (suspend (String) -> FolderCreationResult)? = null,
    saving:Boolean=false,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val gradientColor = GradientUtils.loadGradientColorPref(context)
    var showRgbColorDialog by remember { mutableStateOf(false) }
    var showFolderSheet by remember { mutableStateOf(false) }
    var colorManuallyOverridden by remember { mutableStateOf(false) }
    val coverColorKey = frontCoverUri?.toString() ?: coverAsset
    val initialCoverKey = remember { coverColorKey }

    LaunchedEffect(coverColorKey) {
        val key = coverColorKey ?: return@LaunchedEffect
        // В режиме редактирования сохраняем цвет карты при открытии; при смене обложки — пересчитываем.
        if (isEditMode && key == initialCoverKey) return@LaunchedEffect

        colorManuallyOverridden = false
        val accentColor = withContext(Dispatchers.IO){when {
            frontCoverUri != null -> DominantColorExtractor.fromUri(context, frontCoverUri)
            coverAsset != null -> DominantColorExtractor.fromAsset(context, coverAsset)
            else -> null
        }}
        if (accentColor != null && !colorManuallyOverridden) {
            onColorChange(accentColor)
        }
    }

    val codeError by remember(cardCode, codeType, showBarcodeFields) {
        derivedStateOf {
            if (!showBarcodeFields || codeType == "none") null
            else validateBarcodeCode(cardCode, codeType)
        }
    }

    val barcodeBitmap by key(cardCode,codeType,showBarcodeFields,codeError){produceState<android.graphics.Bitmap?>(null){
        value=null
        if(showBarcodeFields&&codeType!="none"&&codeError==null&&cardCode.isNotBlank()){
            delay(180)
            value=withContext(Dispatchers.Default){generateBarcodeBitmap(cardCode,codeType)}
        }
    }}
    val frontBitmap=loadBitmap(frontCoverUri,coverAsset)
    val backBitmap=loadBitmapFromUri(backCoverUri)

    val canSave by remember(cardName, cardCode, codeType, codeError, showBarcodeFields) {
        derivedStateOf {
            if (cardName.isBlank()) false
            else if (!showBarcodeFields) cardCode.isNotBlank()
            else if (codeType == "none") true
            else cardCode.isNotBlank() && codeError == null
        }
    }

    GradientBackground(gradientColor = gradientColor) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                when {
                    isEditMode -> {
                        TopAppBar(
                            title = {
                                WalletTitle("Изменить карту")
                            },
                            navigationIcon = {
                                IconButton(onClick = onBack) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = colorScheme.onSurface)
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                        )
                    }
                    showTopBar -> {
                        TopAppBar(
                            title = {
                                WalletTitle("Добавить карту")
                            },
                            navigationIcon = {
                                IconButton(onClick = onBack) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = colorScheme.onSurface)
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                        )
                    }
                    else -> Unit
                }
            },
            bottomBar = {
                WalletPrimaryButton(
                    onClick = onSaveCard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .navigationBarsPadding()
                        .imePadding(),
                    enabled = canSave&&!saving
                ) {
                    Text(if(saving)"Сохраняем…" else "Сохранить карту")
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    DraftPlastic(cardName,selectedColor,frontBitmap,frontCoverUri,coverAsset)
                    WalletFormField(cardName,onCardNameChange,"Название",modifier=Modifier.padding(horizontal=WalletGrid.Edge))


                    if (showFolderPicker && onFolderChange != null && onCreateFolder != null) {
                        val currentFolderNames = folders
                            .filter { it.id in folderIds }
                            .joinToString(", ") { it.name }
                            .ifBlank { NO_FOLDER_LABEL }
                        FolderPickerRow(
                            folderNames = currentFolderNames,
                            onClick = { showFolderSheet = true },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        if (showFolderSheet) {
                            FolderPickerSheet(
                                title = "Вкладки",
                                folders = folders,
                                selectedFolderIds = folderIds,
                                onToggleFolder = { id ->
                                    onFolderChange(
                                        if (id in folderIds) folderIds - id else folderIds + id
                                    )
                                },
                                onDismiss = { showFolderSheet = false },
                                onCreateFolder = onCreateFolder
                            )
                        }
                    }

                    if (showBarcodeFields && onCodeTypeChange != null) {
                        BarcodeDropdownField(label="Тип штрих-кода",value=codeType,options=BARCODE_TYPE_OPTIONS.map{it.key to it.label},
                            onValueChange=onCodeTypeChange,modifier=Modifier.fillMaxWidth().padding(horizontal=WalletGrid.Edge))
                    }
                    if(codeType!="none"){
                        val showCodeError=codeError!=null&&cardCode.isNotBlank()&&showBarcodeFields
                        WalletFormField(cardCode,{if(showBarcodeFields)onCardCodeChange(it)},"Номер карты",
                            modifier=Modifier.padding(horizontal=WalletGrid.Edge),readOnly=!showBarcodeFields,isError=showCodeError,
                            supportingText=if(showCodeError){{Text(codeError!!,color=colorScheme.error)}}else null)
                    }

                    if (barcodeBitmap != null) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            val isSquare = codeType in listOf("qr", "datamatrix", "aztec", "pdf417")
                            Image(
                                bitmap = barcodeBitmap!!.asImageBitmap(),
                                contentDescription = "Предпросмотр штрих-кода",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isSquare) 200.dp else 100.dp)
                                    .padding(12.dp)
                            )
                        }
                    }

                    if (showBarcodeFields && onPickBarcode != null) {
                        OutlinedButton(
                            onClick = onPickBarcode,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Photo,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Изменить штрих-код")
                        }
                    }

                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        CardColorPreviewRow(
                            selectedColor = selectedColor,
                            onPickColor = { showRgbColorDialog = true }
                        )
                        if (showRgbColorDialog) {
                            CardRgbColorDialog(
                                initialColor = selectedColor,
                                onDismiss = { showRgbColorDialog = false },
                                onConfirm = { color ->
                                    colorManuallyOverridden = true
                                    onColorChange(color)
                                    showRgbColorDialog = false
                                }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CoverPickerSlot(
                            label = "Лицевая обложка",
                            modifier = Modifier.weight(1f),
                            bitmap = frontBitmap,
                            onClick = { onFrontCoverPick?.invoke() },
                            showRemove = (frontCoverUri != null || coverAsset != null) && onFrontCoverRemove != null,
                            onRemove = onFrontCoverRemove,
                        )
                        CoverPickerSlot(
                            label = "Тыльная обложка",
                            modifier = Modifier.weight(1f),
                            bitmap = backBitmap,
                            onClick = { onBackCoverPick?.invoke() },
                            showRemove = backCoverUri != null && onBackCoverRemove != null,
                            onRemove = onBackCoverRemove,
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun DraftPlastic(name:String,tone:Int,bitmap:android.graphics.Bitmap?,uri:Uri?,asset:String?){
    val context=LocalContext.current
    val illustrated=rememberMascotStyle()
    val art=remember(asset,uri,illustrated){if(illustrated&&uri==null)MascotCatalog.art(context,asset) else null}
    val background=art?.background ?: (tone or 0xff000000.toInt())
    val foreground=Color(art?.foreground?:WalletPalette.cardForeground(background))
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=WalletGrid.Edge).aspectRatio(1.62f).clip(WalletShapes.large).background(Color(background)).border(1.dp,foreground.copy(alpha=0.15f),WalletShapes.large)){
        val width=maxWidth
        if(art!=null){
            MatteCardBackground(art.material,Modifier.fillMaxSize())
            AsyncImage(model="file:///android_asset/"+art.mascotPath,contentDescription=null,contentScale=ContentScale.Fit,
                modifier=Modifier.align(Alignment.CenterEnd).padding(end=width*0.027f).size(width*0.60f))
        }else if(bitmap!=null){
            Image(bitmap.asImageBitmap(),null,contentScale=ContentScale.Crop,modifier=Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha=0.56f),Color.Transparent))))
        }
        Text(name.ifBlank{"Название карты"},modifier=Modifier.align(Alignment.TopStart).fillMaxWidth(if(art!=null||bitmap!=null)0.58f else 0.9f).padding(start=width*0.06f,end=8.dp,top=if(art!=null)width*0.105f else width*0.06f),
            color=if(art==null&&bitmap!=null)Color.White else foreground,fontWeight=FontWeight.Bold,
            fontSize=(width.value*0.073f).coerceIn(21f,28f).sp,maxLines=3,overflow=TextOverflow.Ellipsis)
    }
}
