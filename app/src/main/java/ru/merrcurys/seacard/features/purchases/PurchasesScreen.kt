package ru.merrcurys.seacard.features.purchases

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.merrcurys.seacard.core.design.wallet.*
import ru.merrcurys.seacard.features.scan.ScanCardActivity
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun WalletMainTabs(purchases:Boolean,onCards:()->Unit,onPurchases:()->Unit){
    Column(Modifier.fillMaxWidth()){
        HorizontalDivider(color=Border)
        Row(Modifier.fillMaxWidth().heightIn(min=56.dp).selectableGroup(),verticalAlignment=Alignment.CenterVertically){
            MainTab("Карты",Icons.Default.CreditCard,!purchases,onCards,Modifier.weight(1f).testTag("tab-cards"))
            MainTab("Покупки",Icons.Default.ReceiptLong,purchases,onPurchases,Modifier.weight(1f).testTag("tab-purchases"))
        }
    }
}
@Composable
private fun MainTab(label:String,icon:ImageVector,selected:Boolean,onClick:()->Unit,modifier:Modifier){
    Row(modifier.heightIn(min=56.dp).selectable(selected=selected,role=Role.Tab,onClick=onClick).padding(horizontal=8.dp),
        horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
        Icon(icon,null,tint=if(selected)Accent else Muted,modifier=Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        Text(label,color=if(selected)Accent else Muted,fontWeight=if(selected)FontWeight.Bold else FontWeight.Medium,maxLines=1)
    }
}
private fun money(kopecks:Long):String=NumberFormat.getCurrencyInstance(Locale.forLanguageTag("ru-RU")).format(BigDecimal.valueOf(kopecks,2))
private val dateFormat=DateTimeFormatter.ofPattern("d MMMM, HH:mm",Locale.forLanguageTag("ru-RU"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchasesScreen(onCards:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val db=remember(context){ReceiptStore(context)}
    DisposableEffect(db){onDispose{db.close()}}
    var receipts by remember{mutableStateOf<List<SavedReceipt>>(emptyList())}
    var ready by remember{mutableStateOf(false)}
    var monthFilter by rememberSaveable{mutableStateOf<String?>(null)}
    var historyQuery by rememberSaveable{mutableStateOf("")}
    var monthMenu by remember{mutableStateOf(false)}
    val months=remember(receipts){(listOf(YearMonth.now())+receiptMonths(receipts)).distinct().sortedDescending()}
    val history=remember(receipts,monthFilter,historyQuery){ReceiptHistory(receipts,monthFilter?.let{YearMonth.parse(it)},historyQuery)}

    var error by rememberSaveable{mutableStateOf<String?>(null)}
    var input by rememberSaveable{mutableStateOf("")}
    var manual by rememberSaveable{mutableStateOf(false)}
    var pendingRaw by rememberSaveable{mutableStateOf<String?>(null)}
    var shop by rememberSaveable{mutableStateOf("")}
    var selectedKey by rememberSaveable{mutableStateOf<String?>(null)}
    var confirmDelete by rememberSaveable{mutableStateOf(false)}
    var saving by remember{mutableStateOf(false)}
    val pending=pendingRaw?.let{FiscalReceipt.parse(it)}
    val selected=receipts.firstOrNull{it.fiscal.key==selectedKey}
    suspend fun reload(){receipts=withContext(Dispatchers.IO){db.all()};ready=true}
    LaunchedEffect(db){runCatching{reload()}.onFailure{error="Не удалось открыть список покупок";ready=true}}
    fun receive(raw:String){
        val parsed=FiscalReceipt.parse(raw)
        if(parsed==null){error="Это не QR кассового чека. Убедитесь, что сканируете код на чеке.";return}
        if(receipts.any{it.fiscal.key==parsed.key}){error="Этот чек уже добавлен";return}
        shop="";pendingRaw=raw;manual=false;input=""
    }
    val scanner=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){ result->
        if(result.resultCode==Activity.RESULT_OK) receive(result.data?.getStringExtra(ScanCardActivity.RESULT_BARCODE_CODE).orEmpty())
    }
    val importLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)scope.launch{
            val result=runCatching{withContext(Dispatchers.IO){
                val text=context.contentResolver.openInputStream(uri)?.use{stream->
                    val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
                    while(true){val n=stream.read(buffer);if(n<0)break;require(out.size()+n<=2_000_000);out.write(buffer,0,n)}
                    out.toString("UTF-8")
                }?:error("file")
                val details=ReceiptImport.read(text);require(details.isNotEmpty());db.importDetailed(details)
            }}
            if(result.isSuccess){reload();error="Чеков с составом товаров: "+result.getOrThrow()}
            else error="Не удалось распознать файл. Нужен JSON электронного кассового чека."
        }
    }
    fun scan(){scanner.launch(Intent(context,ScanCardActivity::class.java).putExtra(ScanCardActivity.EXTRA_BARCODE_PICK_ONLY,true).putExtra("receipt_scan",true))}
    MaterialTheme(colorScheme=WalletColorScheme,typography=ru.merrcurys.seacard.core.design.Typography,shapes=WalletShapes){
        Box(Modifier.fillMaxSize().background(Bg),contentAlignment=Alignment.TopCenter){
            Scaffold(modifier=Modifier.widthIn(max=WalletGrid.MaxContent).fillMaxSize(),containerColor=Bg,contentWindowInsets=WindowInsets.safeDrawing,
                topBar={TopAppBar(title={WalletTitle("Мои покупки",large=true)},actions={IconButton(onClick={importLauncher.launch(arrayOf("application/json","text/plain","application/octet-stream"))}){Icon(Icons.Default.FileOpen,"Импортировать чеки JSON")};IconButton(onClick={manual=true},modifier=Modifier.testTag("receipt-manual-top")){Icon(Icons.Default.Edit,"Ввести QR вручную")}},colors=TopAppBarDefaults.topAppBarColors(containerColor=Bg,titleContentColor=Ink,actionIconContentColor=Ink))},
                bottomBar={Surface(color=Bg,modifier=Modifier.navigationBarsPadding()){Column{
                    WalletPrimaryButton(onClick={scan()},modifier=Modifier.fillMaxWidth().padding(horizontal=WalletGrid.Edge,vertical=WalletGrid.S)){Icon(Icons.Default.QrCodeScanner,null);Spacer(Modifier.width(10.dp));Text("Сканировать чек",fontSize=16.sp)}
                    WalletMainTabs(true,onCards,{})
                }}}
            ){insets->
                LazyColumn(Modifier.fillMaxSize().padding(insets).testTag("purchases-list"),contentPadding=PaddingValues(WalletGrid.Edge),verticalArrangement=Arrangement.spacedBy(WalletGrid.M)){
                    item{
                        Surface(color=Panel,shape=WalletShapes.large,modifier=Modifier.fillMaxWidth()){
                            Column(Modifier.padding(WalletGrid.L),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                Text("Расходы по выбранным чекам",color=Muted)
                                Text(money(history.total),fontSize=32.sp,fontWeight=FontWeight.Bold,color=Ink)
                                Text("Покупки за вычетом возвратов",color=Muted,fontSize=13.sp)
                            }
                        }
                    }
                    if(!ready)item{CircularProgressIndicator()}
                    else if(receipts.isEmpty())item{
                        Column(Modifier.fillMaxWidth().padding(vertical=WalletGrid.M),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(WalletGrid.M)){
                            Icon(Icons.Default.ReceiptLong,null,Modifier.size(56.dp),tint=Muted)
                            WalletTitle("Пока нет чеков")
                            Text("Отсканируйте QR с чека. Сумма и дата сохранятся автоматически.",color=Muted)
                            OutlinedButton(onClick={manual=true},modifier=Modifier.testTag("receipt-manual-empty")){Text("Ввести QR вручную")}
                        }
                    }else{
                        item{
                            WalletTitle("История")
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Box {
                                    TextButton(onClick={monthMenu=true}){Text(monthFilter?.let{YearMonth.parse(it).format(DateTimeFormatter.ofPattern("LLLL yyyy",Locale.forLanguageTag("ru-RU")))}?:"Всё время");Icon(Icons.Default.ArrowDropDown,null)}
                                    DropdownMenu(expanded=monthMenu,onDismissRequest={monthMenu=false}){
                                        DropdownMenuItem(text={Text("Всё время")},onClick={monthFilter=null;monthMenu=false})
                                        months.forEach{m->DropdownMenuItem(text={Text(m.format(DateTimeFormatter.ofPattern("LLLL yyyy",Locale.forLanguageTag("ru-RU"))))},onClick={monthFilter=m.toString();monthMenu=false})}
                                    }
                                }
                            }
                            WalletSearchField(historyQuery,{historyQuery=it},"Магазин или товар")
                        }
                        if(history.rows.isEmpty())item{Text("Чеки не найдены",color=Muted)}
                        items(history.rows,key={it.fiscal.key}){saved->
                            Row(Modifier.fillMaxWidth().clickable{selectedKey=saved.fiscal.key}.padding(vertical=WalletGrid.M),verticalAlignment=Alignment.CenterVertically){
                                Icon(Icons.Default.ReceiptLong,null,Modifier.size(32.dp),tint=Muted);Spacer(Modifier.width(WalletGrid.M))
                                Column(Modifier.weight(1f)){Text(saved.shop.ifBlank{saved.fiscal.operationLabel},fontWeight=FontWeight.SemiBold,color=Ink);Text(saved.fiscal.time.format(dateFormat),fontSize=13.sp,color=Muted)}
                                Text((if(saved.fiscal.operation==2)"−" else "")+money(saved.fiscal.kopecks),color=Ink,fontWeight=FontWeight.SemiBold)
                            }
                            HorizontalDivider(color=Border)
                        }
                    }
                }
            }
        }
        if(manual)AlertDialog(onDismissRequest={manual=false},title={Text("QR чека")},text={Column{
            Text("Вставьте строку из QR-кода кассового чека.",color=Muted)
            Spacer(Modifier.height(8.dp));WalletFormField(input,{input=it.take(512)},"Данные чека",singleLine=false)
        }},confirmButton={TextButton(onClick={receive(input)}){Text("Продолжить")}},dismissButton={TextButton(onClick={manual=false}){Text("Отмена")}})
        if(pending!=null)AlertDialog(onDismissRequest={if(!saving)pendingRaw=null},title={Text("Добавить чек")},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(money(pending.kopecks),fontSize=28.sp,fontWeight=FontWeight.Bold);Text(pending.time.format(dateFormat)+" · "+pending.operationLabel,color=Muted)
            WalletFormField(shop,{shop=it.take(100)},"Магазин (необязательно)")
            Text("QR содержит сумму и реквизиты, но не список товаров. Чек сохраняется на телефоне без проверки ФНС.",color=Muted,fontSize=13.sp)
        }},confirmButton={TextButton(enabled=!saving,onClick={
            saving=true;scope.launch{
                val result=runCatching{withContext(Dispatchers.IO){db.insert(pending,shop)}}
                saving=false
                if(result.getOrNull()==true){pendingRaw=null;runCatching{reload()}.onFailure{error="Чек сохранён, но список не обновился"}}
                else if(result.getOrNull()==false){pendingRaw=null;error="Этот чек уже добавлен"}
                else error="Не удалось сохранить чек"
            }
        }){Text("Сохранить")}},dismissButton={TextButton(enabled=!saving,onClick={pendingRaw=null}){Text("Отмена")}})
        if(selected!=null)AlertDialog(onDismissRequest={selectedKey=null;confirmDelete=false},title={Text(selected.shop.ifBlank{selected.fiscal.operationLabel})},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(money(selected.fiscal.kopecks),fontSize=30.sp,fontWeight=FontWeight.Bold)
            Text(selected.fiscal.time.format(dateFormat)+" · "+selected.fiscal.operationLabel)
            Text("ФН: "+selected.fiscal.fn+"\nФД: "+selected.fiscal.fd+"\nФП: "+selected.fiscal.fp,color=Muted)
            if(selected.lines.isEmpty())Text("Список товаров не получен. Чек не проверен ФНС.",color=Muted)
            else{
                Text("Товары",fontWeight=FontWeight.Bold)
                Column(Modifier.heightIn(max=180.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    selected.lines.forEach{line->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){Column(Modifier.weight(1f)){Text(line.name);Text("× "+line.quantity,color=Muted,fontSize=13.sp)};Text(money(line.kopecks),fontWeight=FontWeight.SemiBold)}}
                }
                Text("Импортировано из файла. Подлинность не проверялась.",color=Muted,fontSize=12.sp)
            }
            if(confirmDelete)Text("Удалить чек из истории?",color=MaterialTheme.colorScheme.error)
        }},confirmButton={TextButton(onClick={selectedKey=null;confirmDelete=false}){Text("Закрыть")}},dismissButton={TextButton(onClick={
            if(!confirmDelete)confirmDelete=true else scope.launch{runCatching{withContext(Dispatchers.IO){db.delete(selected.fiscal.key)};reload()}.onFailure{error="Не удалось удалить чек"};selectedKey=null;confirmDelete=false}
        }){Text(if(confirmDelete)"Удалить чек" else "Удалить",color=MaterialTheme.colorScheme.error)}})
        error?.let{message->AlertDialog(onDismissRequest={error=null},title={Text("Чек")},text={Text(message)},confirmButton={TextButton(onClick={error=null}){Text("Понятно")}})}
    }
}
