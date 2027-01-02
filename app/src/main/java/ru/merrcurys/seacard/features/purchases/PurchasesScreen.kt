package ru.merrcurys.seacard.features.purchases

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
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

private fun money(kopecks:Long):String=NumberFormat.getCurrencyInstance(Locale.forLanguageTag("ru-RU")).format(BigDecimal.valueOf(kopecks,2))
private val dateFormat=DateTimeFormatter.ofPattern("d MMMM, HH:mm",Locale.forLanguageTag("ru-RU"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchasesScreen(onCards:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val db=remember(context){ReceiptStore(context)}
    DisposableEffect(db){onDispose{db.close()}}
    val lookupKey=remember(context){ReceiptLookupKey(context)}
    var tokenAvailable by remember { mutableStateOf(lookupKey.isConfigured()) }
    var connecting by remember { mutableStateOf(false) }
    var setupLookup by rememberSaveable { mutableStateOf(false) }
    var importTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var importDraft by rememberSaveable { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var fetching by remember{mutableStateOf<String?>(null)}
    var pendingDetail by remember{mutableStateOf<DetailedReceipt?>(null)}
    var receipts by remember{mutableStateOf<List<SavedReceipt>>(emptyList())}
    var ready by remember{mutableStateOf(false)}
    var monthFilter by rememberSaveable{mutableStateOf<String?>(null)}
    var historyQuery by rememberSaveable{mutableStateOf("")}
    var monthMenu by remember{mutableStateOf(false)}
    var toolsMenu by remember{mutableStateOf(false)}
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
    fun fetchDetails(fiscal:FiscalReceipt,forPending:Boolean){
        if (!tokenAvailable) { setupLookup = true; return }
        if (fetching != null) return
        fetching = fiscal.key
        scope.launch {
            val token = withContext(Dispatchers.IO) { lookupKey.get() }
            if (token == null) {
                fetching = null
                tokenAvailable = false
                setupLookup = true
                return@launch
            }
            val result = runCatching { withContext(Dispatchers.IO) { ReceiptLookup.fetch(fiscal, token) } }
            fetching = null
            if(result.isSuccess){
                val detail=result.getOrThrow()
                if(forPending){if(pendingRaw?.let{FiscalReceipt.parse(it)}?.key==fiscal.key){pendingDetail=detail;if(shop.isBlank())shop=detail.shop}}
                else {val saved=runCatching{withContext(Dispatchers.IO){db.importDetailed(listOf(detail))};reload()};if(saved.isFailure)error="Не удалось сохранить позиции чека"}
            }else error="Не удалось получить товары. Проверьте связь, ключ и лимит сервиса. Чек можно сохранить без товаров."
        }
    }
    fun receive(raw:String){
        val parsed=FiscalReceipt.parse(raw)
        if(parsed==null){error="Это не QR кассового чека. Убедитесь, что сканируете код на чеке.";return}
        val existing=receipts.firstOrNull{it.fiscal.key==parsed.key}
        if(existing!=null){manual=false;input="";selectedKey=existing.fiscal.key;if(existing.lines.isEmpty()&&tokenAvailable)fetchDetails(existing.fiscal,false);return}
        shop="";pendingDetail=null;pendingRaw=raw;manual=false;input="";if(tokenAvailable)fetchDetails(parsed,true)
    }
    val scanner=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){ result->
        if(result.resultCode==Activity.RESULT_OK) receive(result.data?.getStringExtra(ScanCardActivity.RESULT_BARCODE_CODE).orEmpty())
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val raw = importTarget
        val draft = importDraft
        importTarget = null
        importDraft = false
        if (uri != null) scope.launch {
            importing = true
            val result = runCatching {
                val expected = raw?.let { requireNotNull(FiscalReceipt.parse(it)) }
                val data = withContext(Dispatchers.IO) {
                    val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = stream.read(buffer)
                            if (n < 0) break
                            require(out.size() + n <= 2_000_000)
                            out.write(buffer, 0, n)
                        }
                        out.toString("UTF-8")
                    } ?: error("file")
                    if (expected == null) ReceiptImport.read(text).also { require(it.isNotEmpty()) }
                    else listOf(ReceiptImport.forPurchase(text, expected))
                }
                if (draft) {
                    if (expected != null && pendingRaw?.let(FiscalReceipt::parse) == expected) {
                        pendingDetail = data.single()
                        if (shop.isBlank()) shop = data.single().shop
                    }
                } else {
                    val count = withContext(Dispatchers.IO) { db.importDetailed(data) }
                    reload()
                    if (expected == null) error = "Чеков с составом товаров: $count"
                    else if (count == 0) error = "Не удалось обновить чек"
                }
            }
            importing = false
            if (result.isFailure) error = if (raw != null) "Выберите JSON этого чека. Проверьте сумму, время и фискальные реквизиты."
                else "Не удалось распознать файл. Нужен JSON электронного кассового чека."
        }
    }
    fun importFile(fiscal: FiscalReceipt? = null, draft: Boolean = false) {
        if (importing) return
        importTarget = fiscal?.let(ReceiptLookup::raw)
        importDraft = draft
        importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
    }
    @Composable fun Sources(fiscal: FiscalReceipt, draft: Boolean) {
        if (importing || fetching == fiscal.key) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(if (importing) "Читаем файл…" else "Получаем товары…", color = Muted)
            }
        } else {
            if (draft) Text("В QR есть сумма и дата. Товары можно добавить отдельно.", color = Muted, fontSize = 13.sp)
            OutlinedButton(onClick = { fetchDetails(fiscal, draft) }, enabled = fetching == null,
                modifier = Modifier.fillMaxWidth()) {
                Text(if (tokenAvailable) "Получить товары" else "Подключить API")
            }
            TextButton(onClick = { importFile(fiscal, draft) }, enabled = fetching == null,
                modifier = Modifier.fillMaxWidth()) { Text("Загрузить из JSON") }
        }
    }
    val listState = rememberLazyListState()
    val iconColors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Panel, contentColor = Ink)
    fun scan(){scanner.launch(Intent(context,ScanCardActivity::class.java).putExtra(ScanCardActivity.EXTRA_BARCODE_PICK_ONLY,true).putExtra("receipt_scan",true))}
    MaterialTheme(colorScheme=WalletColorScheme,typography=ru.merrcurys.seacard.core.design.Typography,shapes=WalletShapes){
        Box(Modifier.fillMaxSize().background(Bg),contentAlignment=Alignment.TopCenter){
            Scaffold(modifier=Modifier.widthIn(max=WalletGrid.MaxContent).fillMaxSize(),containerColor=Bg,contentWindowInsets=WindowInsets.safeDrawing,
                topBar = {
                    TopAppBar(title = { WalletTitle("Мои покупки", large = true) }, actions = {
                        FilledTonalIconButton(onClick = { manual = true }, colors = iconColors,
                            modifier = Modifier.testTag("receipt-manual-top")) {
                            Icon(Icons.Default.Edit, "Ввести QR вручную")
                        }
                        Box {
                            FilledTonalIconButton(onClick = { toolsMenu = true }, colors = iconColors) {
                                Icon(Icons.Default.MoreVert, "Инструменты покупок")
                            }
                            DropdownMenu(expanded = toolsMenu, onDismissRequest = { toolsMenu = false }) {
                                DropdownMenuItem(text = { Text("Получение состава чека") },
                                    onClick = { toolsMenu = false; setupLookup = true })
                                DropdownMenuItem(text = { Text("Импортировать чеки JSON") }, onClick = {
                                    toolsMenu = false
                                    importFile()
                                })
                            }
                        }
                        Spacer(Modifier.width(WalletGrid.S))
                    }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg, titleContentColor = Ink))
                },
                bottomBar = {
                    WalletDock(purchases = true, onCards = onCards,
                        onPurchases = { scope.launch { listState.animateScrollToItem(0) } }, onAction = ::scan)
                }
            ){insets->
                LazyColumn(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding().testTag("purchases-list"),state=listState,contentPadding=PaddingValues(WalletGrid.Edge),verticalArrangement=Arrangement.spacedBy(WalletGrid.M)){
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
                            Icon(Icons.AutoMirrored.Filled.ReceiptLong,null,Modifier.size(56.dp),tint=Muted)
                            WalletTitle("Пока нет чеков")
                            Text("Отсканируйте QR-код на чеке, чтобы добавить покупку.",color=Muted)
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
                            Surface(color=Panel,shape=WalletShapes.large,onClick={selectedKey=saved.fiscal.key}){Row(Modifier.fillMaxWidth().padding(WalletGrid.M),verticalAlignment=Alignment.CenterVertically){
                                ReceiptBrandIcon(saved.shop);Spacer(Modifier.width(WalletGrid.M))
                                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                    Text(ReceiptShopBrand.match(saved.shop)?.name?:saved.shop.ifBlank{saved.fiscal.operationLabel},fontWeight=FontWeight.SemiBold,color=Ink,maxLines=2)
                                    Text(saved.fiscal.time.format(dateFormat),fontSize=13.sp,color=Muted)
                                    Text(if(saved.lines.isEmpty())"Без состава" else "Позиций: ${saved.lines.size}",fontSize=12.sp,color=Muted)
                                }
                                Text((if(saved.fiscal.operation==2)"−" else "")+money(saved.fiscal.kopecks),color=Ink,fontWeight=FontWeight.SemiBold)
                            }}
                        }
                    }
                }
            }
        }
        if(manual)AlertDialog(onDismissRequest={manual=false},title={Text("QR чека")},text={Column{
            Text("Вставьте строку из QR-кода кассового чека.",color=Muted)
            Spacer(Modifier.height(8.dp));WalletFormField(input,{input=it.take(512)},"Данные чека",singleLine=false)
        }},confirmButton={TextButton(onClick={receive(input)}){Text("Продолжить")}},dismissButton={TextButton(onClick={manual=false}){Text("Отмена")}})
        if(pending!=null)AlertDialog(onDismissRequest={if(!saving&&!importing&&fetching==null){pendingRaw=null;pendingDetail=null}},title={Text("Добавить чек")},text={Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(money(pending.kopecks),fontSize=28.sp,fontWeight=FontWeight.Bold);Text(pending.time.format(dateFormat)+" · "+pending.operationLabel,color=Muted)
            WalletFormField(shop,{shop=it.take(100)},"Магазин (необязательно)")
            if(pendingDetail!=null){Text("Товары: ${pendingDetail!!.lines.size}",fontWeight=FontWeight.Bold);Column(Modifier.heightIn(max=140.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())){pendingDetail!!.lines.forEach{line->Text("${line.name} · ${line.quantity} · ${money(line.kopecks)}",fontSize=13.sp)}}}
            else Sources(pending, true)
        }},confirmButton={TextButton(enabled=!saving&&!importing&&fetching==null,onClick={
            saving=true;val detail=pendingDetail;scope.launch{
                val result=runCatching{withContext(Dispatchers.IO){if(detail!=null)db.importDetailed(listOf(detail.copy(shop=shop)))>0 else db.insert(pending,shop)}}
                saving=false
                if(result.getOrNull()==true){pendingRaw=null;pendingDetail=null;runCatching{reload()}.onFailure{error="Чек сохранён, но список не обновился"}}
                else if(result.getOrNull()==false){pendingRaw=null;error="Этот чек уже добавлен"}
                else error="Не удалось сохранить чек"
            }
        }){Text("Сохранить")}},dismissButton={TextButton(enabled=!saving&&!importing&&fetching==null,onClick={pendingRaw=null;pendingDetail=null}){Text("Отмена")}})
        if(selected!=null)AlertDialog(onDismissRequest={if(!importing&&fetching==null){selectedKey=null;confirmDelete=false}},title={Text(selected.shop.ifBlank{selected.fiscal.operationLabel})},text={Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(money(selected.fiscal.kopecks),fontSize=30.sp,fontWeight=FontWeight.Bold)
            Text(selected.fiscal.time.format(dateFormat)+" · "+selected.fiscal.operationLabel)
            Text("ФН: "+selected.fiscal.fn+"\nФД: "+selected.fiscal.fd+"\nФП: "+selected.fiscal.fp,color=Muted)
            if(selected.lines.isEmpty()){
                Text("Список товаров не получен. Чек не проверен ФНС.",color=Muted)
                Sources(selected.fiscal, false)
            }
            else{
                Text("Товары",fontWeight=FontWeight.Bold)
                Column(Modifier.heightIn(max=180.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    selected.lines.forEach{line->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){Column(Modifier.weight(1f)){Text(line.name);Text("× "+line.quantity+(line.unitKopecks?.let{" · "+money(it)+"/ед."}?:""),color=Muted,fontSize=13.sp)};Text(money(line.kopecks),fontWeight=FontWeight.SemiBold)}}
                }
                Text("Состав электронного чека. Сохранено на телефоне.",color=Muted,fontSize=12.sp)
            }
            if(confirmDelete)Text("Удалить чек из истории?",color=MaterialTheme.colorScheme.error)
        }},confirmButton={TextButton(enabled=!importing&&fetching==null,onClick={selectedKey=null;confirmDelete=false}){Text("Закрыть")}},dismissButton={TextButton(enabled=!importing&&fetching==null,onClick={
            if(!confirmDelete)confirmDelete=true else scope.launch{runCatching{withContext(Dispatchers.IO){db.delete(selected.fiscal.key)};reload()}.onFailure{error="Не удалось удалить чек"};selectedKey=null;confirmDelete=false}
        }){Text(if(confirmDelete)"Удалить чек" else "Удалить",color=MaterialTheme.colorScheme.error)}})
        if (setupLookup) ReceiptConnectionDialog(
            connected = tokenAvailable, connecting = connecting, dismiss = { setupLookup = false },
            openAccount = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://proverkacheka.com/auth")))
                }.onFailure { error = "Не удалось открыть личный кабинет" }
            },
            disconnect = { lookupKey.clear(); tokenAvailable = false; setupLookup = false },
            save = { token ->
                if (!connecting) scope.launch {
                    connecting = true
                    val saved = runCatching { withContext(Dispatchers.IO) { lookupKey.save(token) } }
                    connecting = false
                    if (saved.isSuccess) {
                        setupLookup = false
                        tokenAvailable = true
                        if (pending != null) fetchDetails(pending, true)
                        else selected?.let { fetchDetails(it.fiscal, false) }
                    } else error = "Не удалось сохранить ключ"
                }
            }
        )
        error?.let{message->AlertDialog(onDismissRequest={error=null},title={Text("Чек")},text={Text(message)},confirmButton={TextButton(onClick={error=null}){Text("Понятно")}})}
    }
}

@Composable
private fun ReceiptBrandIcon(shop:String){
    val context=LocalContext.current
    val brand=remember(shop){ReceiptShopBrand.match(shop)}
    val bitmap by produceState<android.graphics.Bitmap?>(null,brand){
        value=withContext(Dispatchers.IO){brand?.let{runCatching{context.assets.open("cards/"+it.file).use{stream->android.graphics.BitmapFactory.decodeStream(stream)}}.getOrNull()}}
    }
    Box(Modifier.size(50.dp).clip(WalletShapes.medium).background(Bg),contentAlignment=Alignment.Center){
        bitmap?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)}?:Icon(Icons.AutoMirrored.Filled.ReceiptLong,null,Modifier.size(26.dp),tint=Muted)
    }
}
