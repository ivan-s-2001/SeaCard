package ru.merrcurys.seacard.features.loyalty.nativeui

import ru.merrcurys.seacard.core.design.wallet.*

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.design.wallet.WalletGrid
import ru.merrcurys.seacard.domain.loyalty.*
import ru.merrcurys.seacard.domain.loyalty.api.NativeAuthGateway
import ru.merrcurys.seacard.domain.loyalty.api.ApprovedApiGrant
import ru.merrcurys.seacard.features.quick.QuickBarcode

/** REST adapters are installed only after approved auth and verified response schemas. */
object NativeLoyaltyRegistry {
    private val gateways=java.util.concurrent.ConcurrentHashMap<LoyaltyProvider,NativeAuthGateway>()
    private val connected=java.util.concurrent.ConcurrentHashMap<LoyaltyProvider,LoyaltyAdapter>()
    /** Invoked by an approved provider module only; no consumer tokens or browser imports. */
    internal fun installApprovedGateway(provider:LoyaltyProvider,gateway:NativeAuthGateway,grant:ApprovedApiGrant):Boolean{
        if(!grant.isConfigured()||grant.provider!=provider)return false
        gateways[provider]=gateway
        return true
    }
    fun adapter(provider:LoyaltyProvider):LoyaltyAdapter=connected[provider]?:UnconfiguredLoyaltyAdapter(provider)
    fun authGateway(provider:LoyaltyProvider):NativeAuthGateway?=gateways[provider]
    internal fun acceptConnected(provider:LoyaltyProvider,adapter:LoyaltyAdapter):Boolean {
        if(adapter.provider!=provider||!gateways.containsKey(provider))return false
        connected[provider]=adapter;return true
    }
    internal fun disconnect(provider:LoyaltyProvider){connected.remove(provider)}
}

class NativeLoyaltyActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val provider=runCatching{LoyaltyProvider.valueOf(intent.getStringExtra(EXTRA_PROVIDER).orEmpty())}.getOrElse{finish();return}
        setContent{
            SeaCardTheme {
                var adapter by remember(provider){mutableStateOf(NativeLoyaltyRegistry.adapter(provider))}
                NativeLoyaltyScreen(provider,adapter,NativeLoyaltyRegistry.authGateway(provider),{connected->
                    if(NativeLoyaltyRegistry.acceptConnected(provider,connected))adapter=connected
                }){finish()}
            }
        }
    }
    companion object{
        const val EXTRA_PROVIDER="native_provider"
        fun intent(context:Context,provider:LoyaltyProvider)=Intent(context,NativeLoyaltyActivity::class.java).apply {
            putExtra(EXTRA_PROVIDER,provider.name)
            if(context !is android.app.Activity)addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NativeLoyaltyScreen(provider:LoyaltyProvider,adapter:LoyaltyAdapter,authGateway:NativeAuthGateway?,onConnected:(LoyaltyAdapter)->Unit,onBack:()->Unit){
    val title=if(provider==LoyaltyProvider.X5)"X5 Клуб" else "Магнит"
    val context=LocalContext.current
    val official=ru.merrcurys.seacard.features.loyalty.OfficialLoyalty.valueOf(provider.name)
    var reload by remember{mutableIntStateOf(0)}
    val categoryActions=adapter as? LoyaltyCategoryActions
    var picked by remember(adapter){mutableStateOf(emptySet<String>())}
    var confirmCategories by remember(adapter){mutableStateOf(false)}
    var categoryBusy by remember(adapter){mutableStateOf(false)}
    var categoryMessage by remember(adapter){mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    val account by produceState<LoyaltyAccount?>(null,provider,adapter,reload){
        value=null
        value=runCatching{adapter.account()}.getOrElse{LoyaltyAccount(provider,LoyaltyConnection.UNAVAILABLE)}
    }
    var requestCode by remember(provider,adapter){mutableIntStateOf(0)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle,adapter){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP)requestCode=0}
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    val code by produceState<CheckoutCode?>(null,provider,adapter,requestCode){
        value=null
        if(requestCode>0)value=runCatching{adapter.checkoutCode()}.getOrNull()
    }
    val historyActions=adapter as? LoyaltyHistoryActions
    var appendedHistory by remember(account?.fetchedAtMillis){mutableStateOf(emptyList<LoyaltyOperation>())}
    var historyMore by remember(account?.fetchedAtMillis){mutableStateOf(account?.historyHasMore?:false)}
    var loadingHistory by remember(adapter){mutableStateOf(false)}
    var historyError by remember(adapter){mutableStateOf(false)}
    val now by produceState(System.currentTimeMillis(),code){
        if(code!=null)while(true){value=System.currentTimeMillis();delay(1000)}
    }
    val valid=code?.takeIf{it.usableAt(now)}
    Scaffold(
        containerColor=MaterialTheme.colorScheme.background,
        topBar={TopAppBar(title={WalletTitle(title)},
            navigationIcon={IconButton(onClick=onBack){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад")}},
            colors=TopAppBarDefaults.topAppBarColors(containerColor=MaterialTheme.colorScheme.background))},
        contentWindowInsets=WindowInsets.safeDrawing
    ){insets->
        Box(Modifier.fillMaxSize().padding(insets),contentAlignment=Alignment.TopCenter){
            LazyColumn(Modifier.widthIn(max=WalletGrid.MaxContent).fillMaxSize(),
                contentPadding=PaddingValues(WalletGrid.Edge),verticalArrangement=Arrangement.spacedBy(WalletGrid.M)){
                val current=account
                if(current==null){item{CircularProgressIndicator();Text("Проверяем подключение")}}
                else if(current.state!=LoyaltyConnection.CONNECTED){
                    if(authGateway!=null)item{ NativeAuthPanel(authGateway,onConnected) }
                    else item{
                        Text("Аккаунт не подключён",fontSize=26.sp,fontWeight=FontWeight.SemiBold)
                        Spacer(Modifier.height(WalletGrid.S))
                        Text(when(current.state){
                            LoyaltyConnection.NOT_CONFIGURED->"Войдите на официальной странице. Карта, баллы и остальные функции доступны в кабинете магазина."
                            LoyaltyConnection.SIGNED_OUT->"Вход в аккаунт пока недоступен."
                            LoyaltyConnection.EXPIRED->"Срок сеанса истёк. Выполните вход повторно."
                            else->"Сервис временно недоступен."
                        },color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize=16.sp,lineHeight=24.sp)
                        Spacer(Modifier.height(WalletGrid.L))
                        if(current.state!=LoyaltyConnection.NOT_CONFIGURED)
                            Button(onClick={requestCode=0;reload++}){Text("Повторить")}
                        Button(onClick={context.startActivity(ru.merrcurys.seacard.features.loyalty.OfficialPortalActivity.intent(context,official))},modifier=Modifier.fillMaxWidth().heightIn(min=WalletGrid.PrimaryAction)){Text("Открыть официальный кабинет")}
                        TextButton(onClick=onBack){Text("Вернуться к картам")}
                    }
                }else{
                    item{
                        if(LoyaltyCapability.BALANCE in current.capabilities&&current.balanceLabel!=null){
                            Text("Баллы",fontSize=14.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(current.balanceLabel,fontWeight=FontWeight.Bold,fontSize=34.sp)
                        }
                        TextButton(onClick={requestCode=0;reload++}){Text("Обновить")}
                        if(LoyaltyCapability.CARD in current.capabilities){
                            Button(onClick={requestCode++},modifier=Modifier.fillMaxWidth().heightIn(min=WalletGrid.Touch)){
                                Text("Показать карту")
                            }
                        }
                    }
                    if(valid!=null)item{ NativeQr(valid) }
                    if(requestCode>0&&code==null)item{Text("Если код не появился, обновите его или проверьте подключение.",color=Muted)}
                    if(LoyaltyCapability.CARDS_LIST in current.capabilities){
                        item{Text("Привязанные карты",style=MaterialTheme.typography.titleLarge)}
                        items(current.linkedCards,key={"linked-"+it.id}){card->Text(card.title);Text(card.maskedNumber,color=Muted);HorizontalDivider()}
                    }
                    if(code!=null&&valid==null)item{Text("Срок действия кода истёк. Обновите карту.")}
                    if(LoyaltyCapability.CATEGORIES in current.capabilities){
                        val remaining=((current.categoryLimit?:0)-current.categories.count{it.selected}).coerceAtLeast(0)
                        val canPick=categoryActions?.supportsCategorySelection==true&&remaining>0
                        item{
                            Text("Любимые категории",style=MaterialTheme.typography.titleLarge)
                            if(canPick)Text("Доступно для выбора: "+remaining,color=Muted)
                            categoryMessage?.let{Text(it,color=Muted)}
                        }
                        items(current.categories,key={"category-"+it.id}){c->
                            Row(Modifier.fillMaxWidth().heightIn(min=WalletGrid.Touch),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){Text(c.title,fontSize=16.sp);if(c.selected)Text("Выбрано",color=MaterialTheme.colorScheme.primary,fontSize=13.sp)}
                                Text(c.rateLabel,fontWeight=FontWeight.SemiBold)
                                if(canPick&&!c.selected)Checkbox(checked=c.id in picked,onCheckedChange={checked->
                                    picked=if(checked&&picked.size<remaining)picked+c.id else if(!checked)picked-c.id else picked
                                },enabled=!categoryBusy&&(c.id in picked||picked.size<remaining),modifier=Modifier.testTag("loyalty-category-"+c.id))
                            }
                            HorizontalDivider()
                        }
                        if(canPick)item{
                            WalletPrimaryButton(onClick={confirmCategories=true},modifier=Modifier.fillMaxWidth(),enabled=picked.isNotEmpty()&&!categoryBusy){Text("Применить категории")}
                        }
                    }
                    if(LoyaltyCapability.COUPONS in current.capabilities){
                        item{Text("Купоны",style=MaterialTheme.typography.titleLarge);if(current.coupons.isEmpty())Text("Доступных купонов пока нет",color=Muted)}
                        items(current.coupons,key={"coupon-"+it.id}){coupon->
                            Text(coupon.title,style=MaterialTheme.typography.titleMedium)
                            if(coupon.description.isNotBlank())Text(coupon.description,color=Muted)
                            coupon.expiresOn?.let{Text("До "+it,color=Muted)}
                            if(coupon.favorite)Text("В избранном",color=Accent)
                            HorizontalDivider()
                        }
                    }
                    if(current.offers.isNotEmpty()){
                        item{Text("Предложения",fontSize=18.sp,fontWeight=FontWeight.SemiBold)}
                        items(current.offers,key={"offer-"+it.id}){offer->
                            Text(offer.title,fontWeight=FontWeight.Medium)
                            Text(offer.description,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            HorizontalDivider()
                        }
                    }
                    if(LoyaltyCapability.HISTORY in current.capabilities){
                        item{Text("История операций",style=MaterialTheme.typography.titleLarge)}
                        items((current.operations+appendedHistory).distinctBy{it.id},key={"operation-"+it.id}){operation->
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){Text(operation.title,style=MaterialTheme.typography.titleMedium);Text(operation.dateLabel,color=Muted)}
                                Column(horizontalAlignment=Alignment.End){operation.amounts.forEach{Text(it)};operation.bonusChanges.forEach{Text(it,color=Accent)}}
                            };HorizontalDivider()
                        }
                        if(historyMore&&historyActions!=null)item{
                            if(historyError)Text("Не удалось загрузить. Повторите.",color=Muted)
                            TextButton(onClick={
                                loadingHistory=true;historyError=false
                                scope.launch{
                                    val page=historyActions.loadNextHistoryPage()
                                    if(page!=null){appendedHistory=appendedHistory+page.items;historyMore=page.hasMore}
                                    else historyError=true
                                    loadingHistory=false
                                }
                            },enabled=!loadingHistory){Text(if(loadingHistory)"Загрузка…" else "Показать ещё")}
                        }
                    }
                    if(current.history.isNotEmpty()){
                        item{Text("История",fontSize=18.sp,fontWeight=FontWeight.SemiBold)}
                        items(current.history,key={"history-"+it.id}){purchase->
                            val date=java.text.DateFormat.getDateInstance().format(java.util.Date(purchase.timestampMillis))
                            Row(Modifier.fillMaxWidth()){Text(date,Modifier.weight(1f));Text(java.math.BigDecimal.valueOf(purchase.amountMinor,2).toPlainString()+" ₽")}
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
    if(confirmCategories&&categoryActions!=null){
        val names=account?.categories.orEmpty().filter{it.id in picked}.joinToString("\n"){it.title}
        AlertDialog(onDismissRequest={confirmCategories=false},title={Text("Подтвердить выбор?")},text={Text(names)},
            dismissButton={TextButton(onClick={confirmCategories=false}){Text("Отмена")}},
            confirmButton={TextButton(onClick={
                confirmCategories=false
                val ids=picked.toList()
                categoryBusy=true
                scope.launch{
                    val result=categoryActions.chooseConfirmedCategories(ids)
                    categoryMessage=when(result){
                        CategoryChange.SUCCESS->"Категории обновлены"
                        CategoryChange.REFRESH->"Список изменился. Проверьте доступные категории"
                        CategoryChange.SIGNED_OUT->"Сеанс истёк. Войдите снова"
                        CategoryChange.RATE_LIMITED->"Слишком много запросов. Попробуйте позже"
                        CategoryChange.UNAVAILABLE->"Не удалось подтвердить выбор"
                    }
                    picked=emptySet();categoryBusy=false
                    if(result!=CategoryChange.RATE_LIMITED){requestCode=0;reload++}
                }
            }){Text("Подтвердить")}})
    }
}
@Composable private fun NativeQr(code:CheckoutCode){
    val context=LocalContext.current
    BoxWithConstraints(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
        val px=(minOf(maxWidth.value,320f)*context.resources.displayMetrics.density).toInt().coerceAtMost(1440)
        val image by produceState<android.graphics.Bitmap?>(null,code,px){
            value=withContext(Dispatchers.Default){QuickBarcode.bitmap(code.value,code.format,px)}
        }
        val bitmap=image
        if(bitmap!=null){
            val density=context.resources.displayMetrics.density
            Image(bitmap.asImageBitmap(),"Код карты",Modifier.size((bitmap.width/density).dp,(bitmap.height/density).dp).background(Color.White),contentScale=ContentScale.None)
        }else Text("Не удалось отобразить код")
    }
}
