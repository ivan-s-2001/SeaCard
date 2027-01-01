package ru.merrcurys.seacard.features.loyalty.nativeui

import ru.merrcurys.seacard.core.design.wallet.*

import android.content.Context
import android.content.Intent
import android.os.Bundle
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.design.wallet.WalletGrid
import ru.merrcurys.seacard.domain.loyalty.*
import ru.merrcurys.seacard.domain.loyalty.api.NativeAuthGateway
import ru.merrcurys.seacard.features.quick.QuickBarcode

/** REST adapters are installed only after approved auth and verified response schemas. */
object NativeLoyaltyRegistry {
    fun adapter(provider:LoyaltyProvider):LoyaltyAdapter=UnconfiguredLoyaltyAdapter(provider)
    fun authGateway(provider:LoyaltyProvider):NativeAuthGateway?=null
}

class NativeLoyaltyActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val provider=runCatching{LoyaltyProvider.valueOf(intent.getStringExtra(EXTRA_PROVIDER).orEmpty())}.getOrElse{finish();return}
        setContent{
            SeaCardTheme {
                var adapter by remember(provider){mutableStateOf(NativeLoyaltyRegistry.adapter(provider))}
                NativeLoyaltyScreen(provider,adapter,NativeLoyaltyRegistry.authGateway(provider),{connected->
                    if(connected.provider==provider)adapter=connected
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
    var reload by remember{mutableIntStateOf(0)}
    val account by produceState<LoyaltyAccount?>(null,provider,adapter,reload){
        value=null
        value=runCatching{adapter.account()}.getOrElse{LoyaltyAccount(provider,LoyaltyConnection.UNAVAILABLE)}
    }
    var requestCode by remember{mutableIntStateOf(0)}
    val code by produceState<CheckoutCode?>(null,provider,requestCode){
        value=null
        if(requestCode>0)value=runCatching{adapter.checkoutCode()}.getOrNull()
    }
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
                            LoyaltyConnection.NOT_CONFIGURED->"Подключение пока недоступно. Обычную карту магазина можно сохранить в кошельке без входа."
                            LoyaltyConnection.SIGNED_OUT->"Вход в аккаунт пока недоступен."
                            LoyaltyConnection.EXPIRED->"Срок сеанса истёк. Выполните вход повторно."
                            else->"Сервис временно недоступен."
                        },color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize=16.sp,lineHeight=24.sp)
                        Spacer(Modifier.height(WalletGrid.L))
                        if(current.state!=LoyaltyConnection.NOT_CONFIGURED)
                            Button(onClick={reload++}){Text("Повторить")}
                        else Button(onClick=onBack,modifier=Modifier.fillMaxWidth().heightIn(min=WalletGrid.PrimaryAction)){Text("Вернуться к картам")}
                    }
                }else{
                    item{
                        Text("Баллы",fontSize=14.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(current.balanceLabel?:"—",fontWeight=FontWeight.Bold,fontSize=34.sp)
                        if(LoyaltyCapability.CARD in current.capabilities){
                            Button(onClick={requestCode++},modifier=Modifier.fillMaxWidth().heightIn(min=WalletGrid.Touch)){
                                Text("Показать карту")
                            }
                        }
                    }
                    if(valid!=null)item{ NativeQr(valid) }
                    if(code!=null&&valid==null)item{Text("Срок действия кода истёк. Обновите карту.")}
                    if(current.categories.isNotEmpty()){
                        item{Text("Любимые категории",fontWeight=FontWeight.SemiBold,fontSize=18.sp)}
                        items(current.categories,key={it.id}){c->
                            Row(Modifier.fillMaxWidth().heightIn(min=WalletGrid.Touch),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){Text(c.title,fontSize=16.sp);if(c.selected)Text("Выбрано",color=MaterialTheme.colorScheme.primary,fontSize=13.sp)}
                                Text(c.rateLabel,fontWeight=FontWeight.SemiBold)
                            }
                            HorizontalDivider()
                        }
                    }
                    if(current.offers.isNotEmpty()){
                        item{Text("Предложения",fontSize=18.sp,fontWeight=FontWeight.SemiBold)}
                        items(current.offers,key={it.id}){offer->
                            Text(offer.title,fontWeight=FontWeight.Medium)
                            Text(offer.description,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            HorizontalDivider()
                        }
                    }
                    if(current.history.isNotEmpty()){
                        item{Text("История",fontSize=18.sp,fontWeight=FontWeight.SemiBold)}
                        items(current.history,key={it.id}){purchase->
                            val date=java.text.DateFormat.getDateInstance().format(java.util.Date(purchase.timestampMillis))
                            Row(Modifier.fillMaxWidth()){Text(date,Modifier.weight(1f));Text(java.math.BigDecimal.valueOf(purchase.amountMinor,2).toPlainString()+" ₽")}
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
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
