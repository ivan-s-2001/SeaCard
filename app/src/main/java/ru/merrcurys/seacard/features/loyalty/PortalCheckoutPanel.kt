package ru.merrcurys.seacard.features.loyalty

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import ru.merrcurys.seacard.core.design.wallet.WalletTitle

internal data class PortalCheckoutData(val balance:String?,val qr:VisibleQr?)

/** Only the two things needed at checkout. No card numbers or secondary account data. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PortalCheckoutPanel(provider:OfficialLoyalty,read:suspend ()->PortalCheckoutData,onBack:()->Unit,onOfficial:()->Unit,onRefresh:(()->Unit)?=null,storefront:X5Storefront=X5Storefront.PYATEROCHKA){
    var generation by remember{mutableIntStateOf(0)}
    val data by key(generation){produceState<PortalCheckoutData?>(null){
        value=null
        value=try{read()}catch(e:CancellationException){throw e}catch(_:Exception){PortalCheckoutData(null,null)}
    }}
    val now by produceState(System.currentTimeMillis(),data){
        value=System.currentTimeMillis()
        val expiry=data?.qr?.expiresAtMillis
        if(expiry!=null)while(value<expiry){delay(minOf(250L,(expiry-value).coerceAtLeast(1L)));value=System.currentTimeMillis()}
    }
    val visible=data?.qr?.takeIf{it.expiresAtMillis>now&&it.expiresAtMillis>System.currentTimeMillis()}
    Scaffold(
        contentWindowInsets=WindowInsets.safeDrawing,
        topBar={TopAppBar(title={WalletTitle(if(provider==OfficialLoyalty.X5)storefront.title else "Магнит")},
            navigationIcon={IconButton(onClick=onBack){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад")}})}
    ){padding->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(16.dp)){
            val d=data
            if(d==null){
                CircularProgressIndicator()
                Text("Получаем QR и бонусы")
            }else{
                Text("Бонусы",style=MaterialTheme.typography.titleMedium)
                Text(d.balance?:"Нет данных",fontSize=if(d.balance==null)22.sp else 38.sp,fontWeight=FontWeight.Bold)
                if(visible!=null){
                    Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(24.dp),color=Color.White){
                        Image(visible.bitmap.asImageBitmap(),"Код карты",Modifier.widthIn(max=320.dp).fillMaxWidth().aspectRatio(1f).padding(12.dp).background(Color.White),contentScale=ContentScale.Fit)
                    }
                }else{
                    Text(if(d.qr!=null)"Код больше не отображается. Обновите карту." else "Актуальный QR не получен.",style=MaterialTheme.typography.bodyLarge)
                }
                if(provider==OfficialLoyalty.MAGNIT){
                    Button(onClick={if(onRefresh!=null)onRefresh() else generation++},modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text("Обновить QR и бонусы")}
                }else{
                    Button(onClick=onOfficial,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text("Открыть QR в X5 Клубе")}
                }
                if(provider==OfficialLoyalty.MAGNIT)TextButton(onClick=onBack){Text("Вернуться в кабинет")}
            }
        }
    }
}
