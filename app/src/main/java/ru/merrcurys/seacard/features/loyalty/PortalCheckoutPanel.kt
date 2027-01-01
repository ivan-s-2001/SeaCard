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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import ru.merrcurys.seacard.core.design.wallet.MascotCatalog
import ru.merrcurys.seacard.core.design.wallet.WalletShapes
import ru.merrcurys.seacard.core.design.wallet.WalletGrid
import ru.merrcurys.seacard.core.design.wallet.WalletPalette
import ru.merrcurys.seacard.core.design.wallet.rememberMascotStyle
import ru.merrcurys.seacard.core.design.wallet.WalletPrimaryButton
import ru.merrcurys.seacard.features.quick.TicketSeamView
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
            OnlineCheckoutTicket(provider,storefront,d,visible)
            if(d!=null){
                if(provider==OfficialLoyalty.MAGNIT){
                    WalletPrimaryButton(onClick={if(onRefresh!=null)onRefresh() else generation++},modifier=Modifier.widthIn(max=420.dp).fillMaxWidth()){Text("Обновить QR и бонусы")}
                }else{
                    WalletPrimaryButton(onClick=onOfficial,modifier=Modifier.widthIn(max=420.dp).fillMaxWidth()){Text("Открыть QR в X5 Клубе")}
                }
                if(provider==OfficialLoyalty.MAGNIT)TextButton(onClick=onBack){Text("Вернуться в кабинет")}
            }
        }
    }
}

/** Same plastic/perforated paper grammar as the local checkout ticket. */
@Composable
private fun OnlineCheckoutTicket(provider:OfficialLoyalty,storefront:X5Storefront,data:PortalCheckoutData?,visible:VisibleQr?){
    val context=LocalContext.current
    val title=if(provider==OfficialLoyalty.X5)storefront.title else "Магнит"
    val asset=if(provider==OfficialLoyalty.MAGNIT)"cards/magnit.webp" else if(storefront==X5Storefront.PEREKRESTOK)"cards/perekrestok.webp" else "cards/pyaterochka.webp"
    val illustrated=rememberMascotStyle()
    val art=remember(asset,illustrated){if(illustrated)MascotCatalog.art(context,asset) else null}
    val tone=art?.background ?: WalletPalette.cardTone(0xff3d54b0.toInt())
    val foreground=Color(art?.foreground?:WalletPalette.cardForeground(tone))
    Surface(modifier=Modifier.widthIn(max=420.dp).fillMaxWidth(),color=Color.White,shape=WalletShapes.large,shadowElevation=5.dp){
        Column(Modifier.fillMaxWidth()){
            BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1.62f).background(Color(tone))){
                val width=maxWidth
                Text(title,Modifier.align(Alignment.TopStart).fillMaxWidth(if(art!=null)0.57f else 1f).padding(start=width*0.064f,top=width*0.057f),
                    fontSize=(width.value*0.08f).coerceIn(23f,30f).sp,fontWeight=FontWeight.Bold,maxLines=2,overflow=TextOverflow.Ellipsis,color=foreground)
                art?.let{
                    AsyncImage(model="file:///android_asset/"+it.mascotPath,contentDescription=null,contentScale=ContentScale.Fit,
                        modifier=Modifier.align(Alignment.CenterEnd).padding(end=width*0.027f).size(width*0.49f))
                }
            }
            AndroidView(factory={TicketSeamView(it)},update={it.tone=tone},modifier=Modifier.fillMaxWidth().height(22.dp))
            Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=12.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
                if(data==null){
                    CircularProgressIndicator(Modifier.size(28.dp))
                    Text("Получаем QR и бонусы",color=Color(0xFF17171B))
                }else{
                    Text("Бонусы",style=MaterialTheme.typography.titleMedium,color=Color(0xFF656671))
                    Text(data.balance?:"Нет данных",fontSize=if(data.balance==null)22.sp else 36.sp,fontWeight=FontWeight.Bold,color=Color(0xFF17171B))
                    if(visible!=null){
                        Image(visible.bitmap.asImageBitmap(),"Код карты",Modifier.widthIn(max=270.dp).fillMaxWidth().aspectRatio(1f).padding(8.dp).background(Color.White),contentScale=ContentScale.Fit)
                    }else{
                        Text(if(data.qr!=null)"Код больше не отображается. Обновите карту." else "Актуальный QR не получен.",style=MaterialTheme.typography.bodyLarge,color=Color(0xFF17171B))
                    }
                }
            }
        }
    }
}
