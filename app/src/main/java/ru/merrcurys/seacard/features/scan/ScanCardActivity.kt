package ru.merrcurys.seacard.features.scan

import ru.merrcurys.seacard.core.design.wallet.*

import android.app.Application
import android.Manifest
import ru.merrcurys.seacard.features.crop.ImageCropDialog
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import java.util.concurrent.atomic.AtomicBoolean
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.CreditCardOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import ru.merrcurys.seacard.core.design.applySeaCardSystemBarColors
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.prefs.SettingsKeys
import ru.merrcurys.seacard.core.design.GradientBackground
import ru.merrcurys.seacard.core.design.GradientUtils
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.merrcurys.seacard.core.utils.createImagePickerChooserIntent
import android.net.Uri
import android.os.Build

class ScanCardActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySeaCardSystemBarColors()
        val coverAsset = intent.getStringExtra("cover_asset")
        val initialFolderId = intent.getLongExtra(EXTRA_FOLDER_ID, -1L).takeIf { it >= 0L }
        val barcodePickOnly = intent.getBooleanExtra(EXTRA_BARCODE_PICK_ONLY, false)
        val receiptScan=intent.getBooleanExtra("receipt_scan",false)

        val entry = if (barcodePickOnly) CardEntry.CAMERA else
            CardEntry.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_ENTRY) } ?: CardEntry.CAMERA

        fun deliverBarcodeResult(code: String, type: String) {
            setResult(
                RESULT_OK,
                android.content.Intent().apply {
                    putExtra(RESULT_BARCODE_CODE, code)
                    putExtra(RESULT_BARCODE_TYPE, type)
                },
            )
            finish()
        }

        fun vibrateOnScan() {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
        }

        setContent {
            var hasCameraPermission by remember { mutableStateOf(false) }
            val viewModel: ScanCardViewModel = viewModel(
                factory = ScanCardViewModelFactory(application, coverAsset, initialFolderId, entry)
            )
            val cardName by viewModel.cardName.collectAsState()
            val cardCode by viewModel.cardCode.collectAsState()
            val selectedColor by viewModel.selectedColor.collectAsState()
            val scanned by viewModel.scanned.collectAsState()
            val scanSuccess by viewModel.scanSuccess.collectAsState()
            val codeTypeState by viewModel.codeTypeState.collectAsState()
            val frontCoverUri by viewModel.frontCoverUri.collectAsState()
            val activeCoverAsset by viewModel.activeCoverAsset.collectAsState()
            val submission by viewModel.submission.collectAsState()
            val saving = submission == CardSubmission.SAVING || submission == CardSubmission.SAVED
            var confirmDiscard by rememberSaveable { mutableStateOf(false) }
            fun leaveEditor() {
                if (saving) return
                if (cardCode.isNotBlank() || cardName != viewModel.initialCardName || frontCoverUri != null ||
                    viewModel.backCoverUri.value != null || selectedColor != 0xFFFFFFFF.toInt()) confirmDiscard = true
                else finish()
            }
            BackHandler(enabled = scanned) { leaveEditor() }
            LaunchedEffect(submission) {
                if (submission == CardSubmission.SAVED) { setResult(RESULT_OK); finish() }
            }
            val backCoverUri by viewModel.backCoverUri.collectAsState()
            val showFrontCropDialog by viewModel.showFrontCropDialog.collectAsState()
            val showBackCropDialog by viewModel.showBackCropDialog.collectAsState()
            val frontCropImageUri by viewModel.frontCropImageUri.collectAsState()
            val backCropImageUri by viewModel.backCropImageUri.collectAsState()
            val folders by viewModel.folders.collectAsState()
            val folderIds by viewModel.folderIds.collectAsState()
            val foldersEnabled = remember { SettingsKeys.isFoldersEnabled(this@ScanCardActivity) }

            val context = this@ScanCardActivity

            var pendingFrontCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
            var pendingBackCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
            val frontCoverPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result: ActivityResult ->
                if (result.resultCode == android.app.Activity.RESULT_OK) {
                    val uri = result.data?.data ?: pendingFrontCameraUri
                    pendingFrontCameraUri = null
                    uri?.let { viewModel.showFrontCrop(it) }
                }
            }
            val backCoverPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result: ActivityResult ->
                if (result.resultCode == android.app.Activity.RESULT_OK) {
                    val uri = result.data?.data ?: pendingBackCameraUri
                    pendingBackCameraUri = null
                    uri?.let { viewModel.showBackCrop(it) }
                }
            }

            var showOptionsSheet by rememberSaveable { mutableStateOf(false) }
            var showManualInputWarning by rememberSaveable { mutableStateOf(false) }
            var showManualBarcodeSelection by rememberSaveable { mutableStateOf(entry == CardEntry.MANUAL) }
            val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                hasCameraPermission = it
            }
            fun canUseCamera() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            DisposableEffect(context) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) hasCameraPermission = canUseCamera()
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }

            var galleryPending by rememberSaveable { mutableStateOf(false) }
            var galleryUri by rememberSaveable { mutableStateOf<Uri?>(null) }
            var galleryFailed by rememberSaveable { mutableStateOf(false) }
            val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                galleryPending = false
                galleryUri = uri
                if (uri == null && entry == CardEntry.GALLERY) finish()
            }
            fun pickImage() {
                galleryPending = true
                galleryFailed = false
                try { galleryLauncher.launch("image/*") }
                catch (_: android.content.ActivityNotFoundException) {
                    galleryPending = false
                    galleryFailed = true
                }
            }
            var started by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                hasCameraPermission = canUseCamera()
                if (!started) {
                    started = true
                    if (entry == CardEntry.GALLERY) pickImage()
                    if (entry == CardEntry.CAMERA && !hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
                }
            }
            LaunchedEffect(galleryUri) {
                val uri = galleryUri ?: return@LaunchedEffect
                val result = try {
                    readImage(context, uri).firstOrNull { it.isUsable(receiptScan) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) { null }
                if (result == null) galleryFailed = true
                else {
                    val code = requireNotNull(result.rawValue)
                    val type = barcodeFormatToCodeType(result.format)
                    if (barcodePickOnly) deliverBarcodeResult(code, type) else viewModel.onScanResult(code, type)
                    vibrateOnScan()
                }
                galleryUri = null
            }
            SeaCardTheme {
                when {
                    confirmDiscard -> AlertDialog(
                        onDismissRequest = { confirmDiscard = false }, title = { Text("Выйти без сохранения?") },
                        text = { Text("Введённые данные карты будут потеряны.") },
                        confirmButton = { TextButton(onClick = { finish() }) { Text("Выйти", color = MaterialTheme.colorScheme.error) } },
                        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Продолжить ввод") } })
                    submission == CardSubmission.DUPLICATE -> AlertDialog(
                        onDismissRequest = viewModel::resumeEditing, title = { Text("Такая карта уже есть") },
                        text = { Text("В кошельке совпадают название, код и его формат. Сохранить ещё одну копию?") },
                        confirmButton = { TextButton(onClick = { viewModel.submit(allowCopy = true) }) { Text("Сохранить копию") } },
                        dismissButton = { TextButton(onClick = viewModel::resumeEditing) { Text("Вернуться") } })
                    submission == CardSubmission.FAILED -> AlertDialog(
                        onDismissRequest = viewModel::resumeEditing, title = { Text("Не удалось сохранить карту") },
                        text = { Text("Данные остались в форме. Проверьте обложку и повторите попытку.") },
                        confirmButton = { TextButton(onClick = viewModel::resumeEditing) { Text("Вернуться") } })
                }
                GradientBackground(gradientColor = GradientUtils.loadGradientColorPref(context)) {
                    when {
                        galleryFailed -> {
                            fun leaveGallery() {
                                if (entry == CardEntry.GALLERY) finish() else galleryFailed = false
                            }
                            BackHandler { leaveGallery() }
                            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(WalletGrid.Edge),
                                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                WalletEmpty(if (receiptScan) "QR чека не найден" else "Код не найден",
                                    "Выберите чёткое изображение, на котором весь код виден целиком.",
                                    Icons.Filled.Photo, "Выбрать другое фото", ::pickImage)
                                TextButton(onClick = ::leaveGallery) { Text("Назад") }
                            }
                        }
                        galleryPending || galleryUri != null || (entry == CardEntry.GALLERY && !scanned) -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(if (galleryUri == null) "Выбор изображения" else "Распознаём код…", color = Muted)
                            }
                        }
                        showManualBarcodeSelection -> {
                            ManualBarcodeSelectionScreen(
                                onBack = { if (entry == CardEntry.MANUAL) finish() else showManualBarcodeSelection = false },
                                onBarcodeSelected = { code, type ->
                                    showManualBarcodeSelection = false
                                    viewModel.enterManualMode(code, type)
                                }
                            )
                        }
                        scanned -> {
                            CardInputSection(
                                cardName = cardName,
                                cardCode = cardCode,
                                selectedColor = selectedColor,
                                onCardNameChange = { viewModel.setCardName(it) },
                                onCardCodeChange = { viewModel.setCardCode(it) },
                                onColorChange = { viewModel.setSelectedColor(it) },
                                onSaveCard = { viewModel.submit() },
                                coverAsset = activeCoverAsset,
                                saving = saving,
                                onBack = ::leaveEditor,
                                frontCoverUri = frontCoverUri,
                                backCoverUri = backCoverUri,
                                onFrontCoverPick = {
                                    val (imageIntent,cameraUri)=createImagePickerChooserIntent(this@ScanCardActivity,hasCameraPermission)
                                    pendingFrontCameraUri=cameraUri;frontCoverPicker.launch(imageIntent)
                                },
                                onBackCoverPick = {
                                    val (imageIntent,cameraUri)=createImagePickerChooserIntent(this@ScanCardActivity,hasCameraPermission)
                                    pendingBackCameraUri=cameraUri;backCoverPicker.launch(imageIntent)
                                },
                                onFrontCoverRemove = { viewModel.setFrontCoverUri(null) },
                                onBackCoverRemove = { viewModel.setBackCoverUri(null) },
                                codeType = codeTypeState.ifBlank { "code128" },
                                onCodeTypeChange = { viewModel.setCodeType(it) },
                                showBarcodeFields = true,
                                folderIds = folderIds,
                                folders = folders,
                                showFolderPicker = foldersEnabled,
                                onFolderChange = { viewModel.setFolderIds(it) },
                                onCreateFolder = { name -> viewModel.createFolder(name) }
                            )
                        }
                        else -> {
                            ScanCardScreen(
                                hasCameraPermission = hasCameraPermission,
                                scanned = scanned || showOptionsSheet || showManualInputWarning,
                                scanSuccess = scanSuccess,
                                onScanResult = { code, type ->
                                    if (showOptionsSheet || showManualInputWarning || galleryPending || galleryUri != null) return@ScanCardScreen
                                    if (barcodePickOnly) {
                                        vibrateOnScan()
                                        deliverBarcodeResult(code, type)
                                    } else {
                                        viewModel.onScanResult(code, type)
                                    }
                                },
                                onBack={finish()},
                                onRequestPermission={permissionLauncher.launch(Manifest.permission.CAMERA)},
                                alternativeOptionsLabel = if (barcodePickOnly) "Галерея" else "Варианты",
                                receiptScan=receiptScan,
                                alternativeOptionsIcon = if (barcodePickOnly) Icons.Filled.Photo else Icons.Filled.Tune,
                                onOptionsClick = {
                                    if (barcodePickOnly) {
                                        pickImage()
                                    } else {
                                        showOptionsSheet = true
                                    }
                                },
                            )
                        }
                    }
                }

                if (showFrontCropDialog && frontCropImageUri != null) {
                    ImageCropDialog(
                        imageUri = frontCropImageUri!!,
                        aspectRatio = 1.574f,
                        onCrop = { viewModel.onFrontCropResult(it) },
                        onDismiss = { viewModel.dismissFrontCrop() }
                    )
                }
                if (showBackCropDialog && backCropImageUri != null) {
                    ImageCropDialog(
                        imageUri = backCropImageUri!!,
                        aspectRatio = 1.574f,
                        onCrop = { viewModel.onBackCropResult(it) },
                        onDismiss = { viewModel.dismissBackCrop() }
                    )
                }

                // Bottom sheet выбора способа добавления карты
                if (showOptionsSheet && !barcodePickOnly) {
                    AddCardOptionsSheet(
                        onDismiss = { showOptionsSheet = false },
                        onPickGallery = {
                            showOptionsSheet = false
                            pickImage()
                        },
                        onManualInput = {
                            showOptionsSheet = false
                            showManualInputWarning = true
                        },
                        onNoBarcode = {
                            showOptionsSheet = false
                            viewModel.enterNoCodeMode()
                        }
                    )
                }

                if (showManualInputWarning) {
                    ManualInputWarningDialog(
                        onContinue = {
                            showManualInputWarning = false
                            showManualBarcodeSelection = true
                        },
                        onDismiss = { showManualInputWarning = false }
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_ENTRY = "entry"
        const val EXTRA_BARCODE_PICK_ONLY = "barcode_pick_only"
        const val EXTRA_FOLDER_ID = "folder_id"
        const val RESULT_BARCODE_CODE = "barcode_code"
        const val RESULT_BARCODE_TYPE = "barcode_type"
    }
}

class ScanCardViewModelFactory(
    private val application: Application,
    private val coverAsset: String?,
    private val initialFolderId: Long? = null,
    private val entry: CardEntry = CardEntry.CAMERA
) : androidx.lifecycle.ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
        ScanCardViewModel(application, coverAsset, initialFolderId).apply {
            if (entry == CardEntry.NO_CODE) enterNoCodeMode()
        } as T
}

private fun barcodeFormatToCodeType(format: Int): String = when (format) {
    Barcode.FORMAT_QR_CODE -> "qr"
    Barcode.FORMAT_AZTEC -> "aztec"
    Barcode.FORMAT_DATA_MATRIX -> "datamatrix"
    Barcode.FORMAT_PDF417 -> "pdf417"
    Barcode.FORMAT_CODE_128 -> "code128"
    Barcode.FORMAT_EAN_13 -> "ean13"
    Barcode.FORMAT_UPC_A -> "upca"
    Barcode.FORMAT_CODE_39 -> "code39"
    Barcode.FORMAT_CODE_93 -> "code93"
    Barcode.FORMAT_CODABAR -> "codabar"
    Barcode.FORMAT_EAN_8 -> "ean8"
    Barcode.FORMAT_ITF -> "itf"
    Barcode.FORMAT_UPC_E -> "upce"
    else -> "code128"
}

private fun Barcode.isUsable(receipt: Boolean): Boolean {
    val code = rawValue ?: return false
    return code.isNotBlank() && format != Barcode.FORMAT_UNKNOWN &&
        (!receipt || format == Barcode.FORMAT_QR_CODE && ru.merrcurys.seacard.features.purchases.FiscalReceipt.parse(code) != null)
}

private suspend fun readImage(context: android.content.Context, uri: Uri): List<Barcode> {
    val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
    return suspendCancellableCoroutine { continuation ->
        val scanner = BarcodeScanning.getClient()
        try {
            scanner.process(image).addOnCompleteListener { task ->
                scanner.close()
                if (continuation.isActive) {
                    if (task.isSuccessful) continuation.resume(task.result)
                    else continuation.resumeWithException(task.exception ?: IllegalStateException("Image unavailable"))
                }
            }
        } catch (failure: Exception) {
            scanner.close()
            continuation.resumeWithException(failure)
        }
    }
}

@Composable
private fun AddCardOptionsSheet(
    onDismiss: () -> Unit,
    onPickGallery: () -> Unit,
    onManualInput: () -> Unit,
    onNoBarcode: () -> Unit
) {
    WalletSheet("Способ добавления", onDismiss) {
        WalletOption("Из галереи", Icons.Filled.Photo, "Фото или снимок экрана", onClick = onPickGallery)
        WalletOption("Ручной ввод номера", Icons.Filled.Edit, "Выберите формат по образцу", onClick = onManualInput)
        WalletOption("Добавить карту без штрих-кода", Icons.Filled.CreditCardOff, "Только обложка и название", onClick = onNoBarcode)
    }
}

@Composable
private fun ManualInputWarningDialog(onContinue:()->Unit,onDismiss:()->Unit){
    AlertDialog(onDismissRequest=onDismiss,title={Text("Ручной ввод")},
        text={Text("Номер карты иногда отличается от значения штрих-кода. Сканирование надёжнее, но можно продолжить вручную.",color=Ink)},
        confirmButton={TextButton(onClick=onContinue){Text("Продолжить")}},
        dismissButton={TextButton(onClick=onDismiss){Text("Отмена")}},
        containerColor=Panel,titleContentColor=Ink,textContentColor=Ink)
}

@Composable
fun ScanCardScreen(
    hasCameraPermission:Boolean,scanned:Boolean,scanSuccess:Boolean,
    onScanResult:(String,String)->Unit,onBack:()->Unit,onRequestPermission:()->Unit,
    alternativeOptionsLabel:String="Варианты",
    alternativeOptionsIcon:androidx.compose.ui.graphics.vector.ImageVector=Icons.Filled.Tune,
    receiptScan:Boolean=false,
    onOptionsClick:()->Unit
){
    val context=LocalContext.current
    val activity=context as? ComponentActivity
    DisposableEffect(activity,hasCameraPermission){
        if(hasCameraPermission&&activity!=null){
            val bars=WindowCompat.getInsetsController(activity.window,activity.window.decorView)
            bars.isAppearanceLightStatusBars=false;bars.isAppearanceLightNavigationBars=false
        }
        onDispose{activity?.applySeaCardSystemBarColors()}
    }
    CameraSection(hasCameraPermission,scanSuccess,scanned,onScanResult,onBack,onRequestPermission,alternativeOptionsLabel,alternativeOptionsIcon,receiptScan,onOptionsClick)
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
fun CameraSection(
    hasCameraPermission:Boolean,scanSuccess:Boolean,scanned:Boolean,
    onScanResult:(String,String)->Unit,onBack:()->Unit,onRequestPermission:()->Unit,
    alternativeOptionsLabel:String="Варианты",
    alternativeOptionsIcon:androidx.compose.ui.graphics.vector.ImageVector=Icons.Filled.Tune,
    receiptScan:Boolean=false,
    onOptionsClick:()->Unit
){
    val context=LocalContext.current
    val lifecycleOwner=LocalLifecycleOwner.current
    val latestScan by rememberUpdatedState(onScanResult)
    val latestScanned by rememberUpdatedState(scanned)
    var cameraError by remember{mutableStateOf(false)}
    var retry by remember{mutableIntStateOf(0)}
    Box(Modifier.fillMaxSize().background(if(hasCameraPermission)Color.Black else Bg)){
        if(hasCameraPermission){
            val cameraView=remember(context){PreviewView(context).apply{implementationMode=PreviewView.ImplementationMode.COMPATIBLE}}
            AndroidView(factory={cameraView},modifier=Modifier.fillMaxSize())
            DisposableEffect(lifecycleOwner,cameraView,retry,receiptScan){
                cameraError=false
                val active=AtomicBoolean(true)
                val delivered=AtomicBoolean(false)
                val executor=Executors.newSingleThreadExecutor()
                val scanner=BarcodeScanning.getClient()
                val future=ProcessCameraProvider.getInstance(context)
                var provider:ProcessCameraProvider?=null
                var preview:Preview?=null
                var analysis:ImageAnalysis?=null
                future.addListener({
                    if(active.get()){
                        try{
                            val p=future.get();provider=p
                            val pr=Preview.Builder().build()
                            val a=ImageAnalysis.Builder()
                                .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(android.util.Size(1280,720),ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                            preview=pr;analysis=a
                            a.setAnalyzer(executor){proxy->
                                val media=proxy.image
                                if(!active.get()||delivered.get()||latestScanned||media==null){proxy.close();return@setAnalyzer}
                                try{
                                    scanner.process(InputImage.fromMediaImage(media,proxy.imageInfo.rotationDegrees))
                                        .addOnSuccessListener{codes->
                                            if(active.get()&&!latestScanned){
                                                val first=codes.firstOrNull { it.isUsable(receiptScan) }
                                                if(first!=null&&delivered.compareAndSet(false,true))latestScan(first.rawValue!!,barcodeFormatToCodeType(first.format))
                                            }
                                        }
                                        .addOnCompleteListener{proxy.close()}
                                }catch(_:Exception){proxy.close()}
                            }
                            p.bindToLifecycle(lifecycleOwner,CameraSelector.DEFAULT_BACK_CAMERA,pr,a)
                            pr.setSurfaceProvider(cameraView.surfaceProvider)
                        }catch(_:Exception){cameraError=true}
                    }
                },ContextCompat.getMainExecutor(context))
                onDispose{
                    active.set(false)
                    analysis?.clearAnalyzer()
                    val uses=listOfNotNull<androidx.camera.core.UseCase>(preview,analysis).toTypedArray()
                    if(uses.isNotEmpty())runCatching{provider?.unbind(*uses)}
                    scanner.close();executor.shutdown()
                }
            }
            Box(Modifier.fillMaxWidth().height(100.dp).background(Color.Black.copy(alpha=0.36f)))
            Box(Modifier.fillMaxWidth().height(176.dp).align(Alignment.BottomCenter).background(Color.Black.copy(alpha=0.64f)))
            if(!cameraError)Box(Modifier.align(Alignment.Center).padding(horizontal=WalletGrid.L).fillMaxWidth()
                .height(150.dp).border(2.dp,if(scanSuccess)Accent else Color.White.copy(alpha=0.85f),WalletShapes.large),contentAlignment=Alignment.Center){
                if(!scanSuccess)Box(Modifier.fillMaxWidth(0.82f).height(2.dp).background(Accent.copy(alpha=0.8f)))
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal=WalletGrid.Edge,vertical=WalletGrid.M),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(WalletGrid.S)){
                Text(if(cameraError)"Камера не запустилась" else if(receiptScan)"Наведите камеру на QR кассового чека" else "Наведите камеру на код карты",color=Color.White,style=MaterialTheme.typography.bodyLarge,textAlign=TextAlign.Center)
                if(cameraError)TextButton(onClick={retry++}){Text("Повторить",color=Color.White)}
                Button(onClick=onOptionsClick,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=WalletShapes.large,
                    colors=ButtonDefaults.buttonColors(containerColor=Color.White,contentColor=Color(0xFF17171B))){
                    Icon(alternativeOptionsIcon,null,Modifier.size(24.dp));Spacer(Modifier.width(WalletGrid.S));Text(alternativeOptionsLabel)
                }
            }
        }else{
            Column(Modifier.align(Alignment.Center).fillMaxWidth().padding(WalletGrid.L),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(WalletGrid.M)){
                WalletTitle("Камера недоступна")
                Text(if(receiptScan)"Можно выбрать изображение чека из галереи." else "Можно добавить карту из изображения или вручную.",color=Muted,textAlign=TextAlign.Center)
                WalletPrimaryButton(onClick=onOptionsClick,modifier=Modifier.fillMaxWidth()){Text(alternativeOptionsLabel)}
                TextButton(onClick=onRequestPermission){Text("Разрешить камеру")}
            }
        }
        Surface(modifier=Modifier.align(Alignment.TopStart).statusBarsPadding().padding(WalletGrid.Edge).size(48.dp),
            color=if(hasCameraPermission)Color.Black.copy(alpha=0.55f) else Panel,shape=WalletShapes.large){
            IconButton(onClick=onBack){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад",tint=if(hasCameraPermission)Color.White else Ink)}
        }
    }
}
