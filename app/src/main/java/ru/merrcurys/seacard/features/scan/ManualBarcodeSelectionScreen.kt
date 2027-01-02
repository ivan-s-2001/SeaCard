package ru.merrcurys.seacard.features.scan

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ru.merrcurys.seacard.core.barcode.MANUAL_BARCODE_PREVIEW_TYPES
import ru.merrcurys.seacard.core.barcode.generateBarcodePreviewBitmap
import ru.merrcurys.seacard.core.barcode.validateBarcodeCode
import ru.merrcurys.seacard.core.design.wallet.*

/** A displayed and selectable preview is always bound to the exact input that created it. */
internal data class ManualPreviewBatch(val number:String,val previews:Map<String,Bitmap>){
    fun isCurrent(input:String)=number==input
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualBarcodeSelectionScreen(onBack:()->Unit,onBarcodeSelected:(String,String)->Unit){
    BackHandler(onBack=onBack)
    var cardNumber by rememberSaveable{mutableStateOf("")}
    val batch by produceState<ManualPreviewBatch?>(null,cardNumber){
        value=null
        val number=cardNumber
        if(number.isBlank())return@produceState
        delay(300)
        val previews=withContext(Dispatchers.Default){
            buildMap<String,Bitmap>{
                MANUAL_BARCODE_PREVIEW_TYPES.forEach{type->
                    if(validateBarcodeCode(number,type.key)==null)generateBarcodePreviewBitmap(number,type.key)?.let{put(type.key,it)}
                }
            }
        }
        value=ManualPreviewBatch(number,previews)
    }
    val current=batch?.takeIf{it.isCurrent(cardNumber)}
    Scaffold(containerColor=Bg,contentWindowInsets=WindowInsets.safeDrawing,
        topBar={TopAppBar(title={WalletTitle("Номер карты")},navigationIcon={
            IconButton(onClick=onBack){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад")}
        },colors=TopAppBarDefaults.topAppBarColors(containerColor=Bg))}
    ){insets->
        LazyColumn(Modifier.fillMaxSize().padding(insets).imePadding().testTag("manual-code-list"),contentPadding=PaddingValues(WalletGrid.Edge),
            verticalArrangement=Arrangement.spacedBy(WalletGrid.M)){
            item{
                WalletFormField(cardNumber,{cardNumber=it.take(4096)},"Номер карты",singleLine=true)
                Spacer(Modifier.height(WalletGrid.S))
                Text("Введите цифры под штрихкодом и выберите похожий образец. Номер на лицевой стороне может отличаться.",color=Muted,style=MaterialTheme.typography.bodyMedium)
            }
            if(cardNumber.isBlank())item{
                Column(Modifier.fillMaxWidth().padding(vertical=36.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
                    Icon(Icons.Default.QrCode2,null,Modifier.size(48.dp),tint=Muted)
                    Text("Сначала введите номер",style=MaterialTheme.typography.titleMedium)
                    Text("Здесь появятся подходящие варианты кодов.",color=Muted,textAlign=TextAlign.Center)
                }
            }else if(current==null)item{
                Row(Modifier.fillMaxWidth().padding(vertical=20.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    CircularProgressIndicator(Modifier.size(24.dp),strokeWidth=2.dp)
                    Text("Проверяем форматы",color=Muted)
                }
            }else if(current.previews.isEmpty())item{
                Text("Для этого номера не найден подходящий формат. Проверьте номер карты.",color=MaterialTheme.colorScheme.error)
            }else{
                items(MANUAL_BARCODE_PREVIEW_TYPES.filter{it.key in current.previews},key={it.key}){type->
                    val bitmap=current.previews[type.key]?:return@items
                    Surface(onClick={if(current.isCurrent(cardNumber))onBarcodeSelected(current.number,type.key)},shape=WalletShapes.large,color=Panel){
                        Column(Modifier.fillMaxWidth().padding(WalletGrid.M),verticalArrangement=Arrangement.spacedBy(WalletGrid.S)){
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Text(type.label,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                                Icon(Icons.Default.KeyboardArrowRight,null,tint=Muted)
                            }
                            Image(bitmap.asImageBitmap(),type.label+" — образец",Modifier.fillMaxWidth().height(if(type.key in setOf("qr","aztec","datamatrix"))108.dp else 82.dp).background(Color.White,WalletShapes.medium).padding(6.dp),contentScale=ContentScale.Fit,filterQuality=FilterQuality.None)
                        }
                    }
                }
            }
        }
    }
}
