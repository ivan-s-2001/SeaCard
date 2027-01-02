package ru.merrcurys.seacard.features.live

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import android.animation.ValueAnimator
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import ru.merrcurys.seacard.features.quick.TicketMotion
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import ru.merrcurys.seacard.features.wallet.SharedCardFace
import ru.merrcurys.seacard.features.wallet.WalletFace
import ru.merrcurys.seacard.features.quick.TicketSeam
import ru.merrcurys.seacard.features.quick.CardMotionOrigin
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.prefs.SettingsKeys
import ru.merrcurys.seacard.core.design.wallet.*

internal fun android.view.Window.applyCheckoutCapturePolicy(stage: Stage) {
    val flag = WindowManager.LayoutParams.FLAG_SECURE
    setFlags(if (stage == Stage.SITE) flag else 0, flag)
}

internal fun LiveShop.openCard(context: Context, origin: CardMotionOrigin? = null) {
    val intent = Intent(context, LiveCardActivity::class.java).putExtra("shop", name)
    origin?.writeTo(intent)
    context.startActivity(intent)
    if (origin != null) (context as? android.app.Activity)?.overridePendingTransition(0, 0)
}

class LiveCardActivity : ComponentActivity() {
    private var current: LiveSession? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shop = LiveShop.entries.firstOrNull { it.name == intent.getStringExtra("shop") }
            ?: return finish()
        val session = LiveSession(this, shop, lifecycleScope)
        current = session
        val source = if (savedInstanceState == null) CardMotionOrigin.from(intent) else null
        val animate = savedInstanceState == null && session.linked && ValueAnimator.areAnimatorsEnabled()
        setContent {
            SeaCardTheme(transparent = animate) {
                // Allow screenshots of native loyalty tickets; protect only the store's sign-in page.
                SideEffect { window.applyCheckoutCapturePolicy(session.stage) }
                // Keep screen brightness stable across a refresh of an already linked card.
                val visible = (session.stage == Stage.CODE && session.code != null) ||
                    (session.linked && session.stage==Stage.LOADING)
                DisposableEffect(visible) {
                    if (visible) {
                        val prefs=getSharedPreferences(SettingsKeys.PREFS_NAME,MODE_PRIVATE)
                        if(prefs.getBoolean(SettingsKeys.KEY_KEEP_SCREEN_ON,true))
                            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        if(prefs.getBoolean(SettingsKeys.KEY_MAX_BRIGHTNESS,true))
                            window.attributes = window.attributes.apply { screenBrightness = 1f }
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        window.attributes = window.attributes.apply { screenBrightness = -1f }
                    }
                }
                LiveCheckout(session, animate, source) { forget ->
                    session.close(forget) {
                        finish()
                        if (source != null) overridePendingTransition(0, 0)
                    }
                }
            }
        }
    }

    override fun onResume() { super.onResume(); current?.resume() }
    override fun onPause() { current?.pause(); super.onPause() }
    override fun onDestroy() { current?.close(); current = null; super.onDestroy() }
}

@Composable
private fun LiveCheckout(session: LiveSession, animate: Boolean, source: CardMotionOrigin?, exit: (Boolean) -> Unit) {
    val shop = session.shop
    var menu by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val showSite = session.stage == Stage.SITE
    val isTicket = session.stage in setOf(Stage.CODE, Stage.LOADING, Stage.ERROR)
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val compact = CheckoutDesign.compact(LocalConfiguration.current.screenHeightDp, density.fontScale)
    val initialStar = remember { session.favorite }
    val motion = remember { if (animate) LiveTicketMotion(source?.takeUnless { compact }, density.density) else null }
    LaunchedEffect(motion) { motion?.open() }
    val active = motion?.takeIf { isTicket }
    fun close() {
        if (active == null) exit(false)
        else scope.launch {
            active.close(session.favorite == initialStar && scroll.value == 0) { exit(false) }
        }
    }
    BackHandler { close() }
    val bg = Bg
    Box(Modifier.fillMaxSize().drawBehind { drawRect(bg, alpha = active?.background ?: 1f) }
        .safeDrawingPadding().imePadding(),contentAlignment=Alignment.TopCenter) {
        Column(Modifier.widthIn(max=CheckoutDesign.MAX_CONTENT.dp).fillMaxSize()
            .padding(horizontal=CheckoutDesign.EDGE.dp).padding(top=CheckoutDesign.TOP.dp,bottom=CheckoutDesign.BOTTOM.dp),
            horizontalAlignment=Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                CheckoutButton("←  Кошелёк",Modifier.ticketTools(active).semantics{contentDescription="Кошелёк"},onClick=::close)
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(CheckoutDesign.GAP.dp))
            if(showSite){
                // WebView is attached only for explicit sign-in. The checkout never contains a web layer.
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Icon(Icons.Default.Lock,null,tint=Muted,modifier=Modifier.size(16.dp))
                    Spacer(Modifier.width(WalletGrid.S))
                    Text(session.domain,Modifier.weight(1f),color=Muted,
                        style=MaterialTheme.typography.bodyMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                    TextButton(onClick=session::refresh){Text("Готово")}
                }
                Text(session.message,Modifier.fillMaxWidth().padding(bottom=WalletGrid.S),color=Muted,
                    style=MaterialTheme.typography.bodyMedium)
                session.web?.let{browser ->
                    key(browser){
                        AndroidView(factory={browser},modifier=Modifier.fillMaxWidth().weight(1f).testTag("store-login"),
                            onRelease={(it.parent as? ViewGroup)?.removeView(it)})
                    }
                }
            }else Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll),
                horizontalAlignment=Alignment.CenterHorizontally){
                when(session.stage){
                    Stage.INTRO -> {
                        LiveHeader(shop,session.favorite)
                        Spacer(Modifier.height(CheckoutDesign.GAP.dp))
                        Text(if(shop.pdf417)"Динамический штрихкод" else "Динамический QR",style=MaterialTheme.typography.titleLarge,color=Ink)
                        Spacer(Modifier.height(8.dp))
                        Text("Войдите один раз. После этого код и баланс будут доступны прямо в кошельке.",color=Muted,textAlign=TextAlign.Center)
                        Spacer(Modifier.height(16.dp))
                        WalletPrimaryButton(onClick=session::open,modifier=Modifier.fillMaxWidth()){Text("Войти в магазин")}
                    }
                    Stage.CODE,Stage.LOADING,Stage.ERROR -> {
                        LiveTicket(shop,session.code,session.canRefresh,session.favorite,
                            favoriteAction=if(session.linked)session::toggleFavorite else null,
                            error=if(session.stage==Stage.ERROR)session.message else null,
                            close=::close, motion=active,
                            refresh=if(session.stage==Stage.ERROR)session::open else session::refresh)
                        if(session.linked||session.web!=null){
                            Spacer(Modifier.height(CheckoutDesign.SMALL_GAP.dp))
                            Box(Modifier.fillMaxWidth()){
                                CheckoutButton("Настроить карту",Modifier.fillMaxWidth().ticketTools(active),onClick={menu=true})
                                DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                                    DropdownMenuItem(text={Text("Войти заново")},onClick={menu=false;session.showSite()})
                                    DropdownMenuItem(text={Text("Отключить карту")},onClick={menu=false;removing=true})
                                }
                            }
                        }
                    }
                    Stage.REMOVING -> {
                        LiveHeader(shop,session.favorite)
                        Spacer(Modifier.height(24.dp))
                        CircularProgressIndicator(Modifier.size(36.dp))
                        Text("Закрываем карту…",color=Muted)
                    }
                    Stage.SITE -> Unit
                }
            }
        }
    }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false }, title = { Text("Отключить карту?") },
        text = { Text("Вход в «" + shop.title + "» на этом телефоне будет удалён из «Кармана». Баллы и другие карты сохранятся.") },
        confirmButton = { TextButton(onClick = { removing = false; exit(true) }) { Text("Отключить") } },
        dismissButton = { TextButton(onClick = { removing = false }) { Text("Отмена") } }
    )
}

/** Same neutral action styling and dimensions as the native static checkout. */
@Composable
private fun CheckoutButton(caption:String,modifier:Modifier=Modifier,enabled:Boolean=true,wideLabel:Boolean=false,
    selected:Boolean=false,onClick:()->Unit){
    val scale=LocalDensity.current.fontScale
    val fill by animateColorAsState(if(selected) Selected else Panel, tween(160), label="favorite")
    OutlinedButton(onClick=onClick,modifier=modifier.height(CheckoutDesign.actionHeight(scale).dp),enabled=enabled,
        shape=RoundedCornerShape(CheckoutDesign.ACTION_RADIUS.dp),border=null,
        colors=ButtonDefaults.outlinedButtonColors(containerColor=fill,contentColor=if(selected) SelectedInk else Ink,
            disabledContainerColor=Panel,disabledContentColor=Muted),
        contentPadding=PaddingValues(horizontal=8.dp,vertical=6.dp)){
        Text(caption,modifier=if(wideLabel)Modifier.fillMaxWidth() else Modifier,
            fontSize=CheckoutDesign.actionTextSize(LocalConfiguration.current.screenWidthDp,scale).sp,
            fontWeight=FontWeight.Bold,maxLines=2,textAlign=TextAlign.Center,
            overflow=TextOverflow.Ellipsis)
    }
}

@Composable
internal fun LiveTicket(shop:LiveShop,code:LiveReply.Code?,canRefresh:Boolean,star:Boolean=false,
    favoriteAction:(()->Unit)?=null,error:String?=null,close:(()->Unit)?=null,
    motion: LiveTicketMotion? = null, refresh:()->Unit){
    val config=LocalConfiguration.current
    val compact=CheckoutDesign.compact(config.screenHeightDp,LocalDensity.current.fontScale)
    val threshold=with(LocalDensity.current){TicketMotion.DISMISS_DP.dp.toPx()}
    val closeNow by rememberUpdatedState(close)
    var drag by remember { mutableFloatStateOf(0f) }
    val visualDrag = animateFloatAsState(TicketMotion.dragOffset(drag, threshold),
        animationSpec=if(drag>0f)snap() else tween(TicketMotion.RETURN_MS),label="ticket-drag")
    val dragModifier=if(close!=null&&!compact)Modifier.pointerInput(threshold){
        detectVerticalDragGestures(onDragStart={drag=0f},onDragCancel={drag=0f},onDragEnd={
            val dismiss=drag>=threshold
            drag=0f
            if(dismiss)closeNow?.invoke()
        }){change,amount->
            if(motion?.interactive != false && (amount>0||drag>0)){
                change.consume()
                drag=(drag+amount).coerceAtLeast(0f)
            }
        }
    }else Modifier
    BoxWithConstraints(Modifier.fillMaxWidth().zIndex(1f)) {
        val faceHeight = CheckoutDesign.faceHeight(maxWidth.value,compact)
        val paperHeight = CheckoutDesign.paperHeight(!shop.pdf417,config.screenHeightDp,faceHeight.toInt(),compact)
        val headerPx = with(LocalDensity.current) { faceHeight.dp.roundToPx() }
        Box(motion?.measure(headerPx) ?: Modifier) {
            Surface(Modifier.fillMaxWidth().then(motion?.layer() ?: Modifier)
                .graphicsLayer { translationY = visualDrag.value }.testTag("live-ticket"), shape = WalletShapes.large,
                color = Color.Transparent, shadowElevation = CheckoutDesign.ELEVATION.dp) {
            Column(horizontalAlignment=Alignment.CenterHorizontally){
                // Both kinds use the very same plastic and synchronised perforation.
                LiveHeader(shop,star,dragModifier.testTag("live-face"),attached=true,motion=motion)
                Column(Modifier.fillMaxWidth().height(paperHeight.dp).background(Color(CheckoutDesign.PAPER)).testTag("live-paper")
                    .padding(horizontal=CheckoutDesign.PAPER_PADDING.dp),
                    horizontalAlignment=Alignment.CenterHorizontally){
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top=12.dp,bottom=4.dp),
                        contentAlignment=Alignment.Center){
                        if(error!=null){
                            Text(error,color=Color(CheckoutDesign.PAPER_INK),textAlign=TextAlign.Center,
                                style=MaterialTheme.typography.bodyLarge)
                        }else if(code==null){
                            Column(horizontalAlignment=Alignment.CenterHorizontally){
                                CircularProgressIndicator(Modifier.size(28.dp),color=Color(CheckoutDesign.PAPER_MUTED),strokeWidth=2.dp)
                                Spacer(Modifier.height(12.dp))
                                Text("Получаем код…",color=Color(CheckoutDesign.PAPER_MUTED),style=MaterialTheme.typography.bodyMedium)
                            }
                        }else{
                            val ratio=code.bitmap.width.toFloat()/code.bitmap.height
                            val w=minOf(maxWidth,maxHeight*ratio)
                            Image(bitmap=code.bitmap.asImageBitmap(),
                                contentDescription=(if(shop.pdf417)"Динамический штрихкод " else "Динамический QR ")+shop.title,
                                filterQuality=FilterQuality.None,
                                modifier=Modifier.size(w,w/ratio).testTag("live-qr"))
                        }
                    }
                    // Metadata is a reserved strip, not another layout: absent balance never moves the QR.
                    Row(Modifier.fillMaxWidth().height(CheckoutDesign.META_HEIGHT.dp).testTag("live-metadata"),
                        verticalAlignment=Alignment.CenterVertically){
                        if(code?.points!=null){
                            Text(shop.pointsLabel,color=Color(CheckoutDesign.PAPER_MUTED),style=MaterialTheme.typography.bodyMedium,
                                modifier=Modifier.weight(1f))
                            Text(code.points,color=Color(CheckoutDesign.PAPER_INK),fontWeight=FontWeight.Bold,
                                style=MaterialTheme.typography.titleLarge,modifier=Modifier.testTag("live-balance"))
                        }else{
                            Text(if(error!=null)"Код недоступен" else if(code==null)"Обновление…" else "Баланс недоступен",
                                color=Color(CheckoutDesign.PAPER_MUTED),style=MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            TicketSeam(Modifier.fillMaxWidth().offset(y=(faceHeight-CheckoutDesign.SEAM/2f).dp)
                .height(CheckoutDesign.SEAM.dp).graphicsLayer { alpha = motion?.attachment ?: 1f }.testTag("live-seam"))
            }
        }
    }
    Spacer(Modifier.height(CheckoutDesign.GAP.dp))
    Row(Modifier.fillMaxWidth().ticketTools(motion),horizontalArrangement=Arrangement.spacedBy(CheckoutDesign.SMALL_GAP.dp)){
        if(favoriteAction!=null)CheckoutButton(if(star)"★ Избранное" else "☆ Избранное",Modifier.weight(1f),wideLabel=true,selected=star,onClick=favoriteAction)
        CheckoutButton(if(error!=null)"Повторить" else if(shop.pdf417)"Обновить код" else "Обновить QR",
            Modifier.weight(1f),enabled=canRefresh||error!=null,wideLabel=true,onClick=refresh)
    }
}

@Composable
private fun LiveHeader(shop:LiveShop,star:Boolean,modifier:Modifier=Modifier,attached:Boolean=false,motion:LiveTicketMotion?=null){
    val config=LocalConfiguration.current
    val compact=CheckoutDesign.compact(config.screenHeightDp,LocalDensity.current.fontScale)
    BoxWithConstraints(Modifier.fillMaxWidth()){
        SharedCardFace(WalletFace(shop),star,modifier.fillMaxWidth()
            .height(CheckoutDesign.faceHeight(maxWidth.value,compact).dp),
            onImageReady = { motion?.imageReady() },
            visibleFraction = { motion?.visibleFraction ?: 1f },
            attachmentProgress = motion?.attachment ?: if(attached)1f else 0f)
    }
}
