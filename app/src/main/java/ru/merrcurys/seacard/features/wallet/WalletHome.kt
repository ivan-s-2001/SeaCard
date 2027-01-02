package ru.merrcurys.seacard.features.wallet

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.graphics.Brush
import ru.merrcurys.seacard.features.quick.CardMotionOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import ru.merrcurys.seacard.domain.entity.Card
import ru.merrcurys.seacard.features.live.LiveShop
import ru.merrcurys.seacard.features.live.openCard
import ru.merrcurys.seacard.features.live.rememberLiveCards
import ru.merrcurys.seacard.features.quick.QuickFavorites
import ru.merrcurys.seacard.features.quick.QuickWidgetProvider
import ru.merrcurys.seacard.features.watch.WatchSyncActivity
import java.io.File
import ru.merrcurys.seacard.core.design.wallet.*

private const val REORDER_MS = 220
private const val APPEAR_MS = 140

private fun LazyItemScope.walletMotion():Modifier = Modifier.animateItem(fadeInSpec=tween(APPEAR_MS),fadeOutSpec=null,placementSpec=tween(REORDER_MS,easing=FastOutSlowInEasing))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletHome(
    cards:List<Card>, ready:Boolean, favorites:List<Long>,
    onCard:(Card,CardMotionOrigin?)->Unit, onAdd:()->Unit, onChooseCover:()->Unit, onManage:()->Unit, onSettings:()->Unit, onPurchases:()->Unit={}
) {
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("online-wallet-shortcuts",Context.MODE_PRIVATE)} // retain list preference from prior versions
    var listMode by remember { mutableStateOf(prefs.getBoolean("list-mode",false)) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    val largeText=LocalDensity.current.fontScale>1.15f
    val compactRows=listMode||largeText
    val illustrated=rememberMascotStyle()
    var query by rememberSaveable { mutableStateOf("") }
    var menu by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val entries=remember(cards,favorites){walletItems(cards,favorites)}
    val searched=remember(entries,query){val q=searchKey(query);entries.filter{it.matches(q)}}
    val live = rememberLiveCards(context)
    val quick = remember(searched, live, query) {
        liveFaces(live, query, true) + searched.filter { it.favorite }.map { WalletFace(it.card) }
    }
    val others = remember(searched, live, favoritesOnly, query) {
        if (favoritesOnly) emptyList() else liveFaces(live, query, false) +
            searched.filterNot { it.favorite }.map { WalletFace(it.card) }
    }
    fun openFace(face: WalletFace, origin: CardMotionOrigin?) {
        face.live?.openCard(context) ?: onCard(requireNotNull(face.card), origin)
    }
    BackHandler(enabled=query.isNotEmpty()||adding||menu||favoritesOnly) {
        when { adding->adding=false;menu->menu=false;query.isNotEmpty()->query="";else->favoritesOnly=false }
    }
    MaterialTheme(colorScheme=WalletColorScheme,typography=ru.merrcurys.seacard.core.design.Typography,shapes=WalletShapes) {
        Box(Modifier.fillMaxSize().background(Bg),contentAlignment=Alignment.TopCenter) {
        Scaffold(
            modifier=Modifier.widthIn(max=WalletGrid.MaxContent).fillMaxSize(),
            containerColor=Bg,
            contentWindowInsets=WindowInsets.safeDrawing,
            topBar={
                TopAppBar(
                    title={ WalletTitle("Мои карты",large=true) },
                    actions={
                        if(!largeText)IconButton(onClick={listMode=!listMode;prefs.edit().putBoolean("list-mode",listMode).apply()}){
                            Icon(if(listMode)Icons.Default.ViewAgenda else Icons.Default.ViewList,if(listMode)"Показать стопку" else "Показать список")
                        }
                        Box {
                            IconButton(onClick={menu=true}){Icon(Icons.Default.MoreVert,"Инструменты")}
                            DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
                                DropdownMenuItem(text={Text("Виджет на экран")},leadingIcon={Icon(Icons.Default.Widgets,null)},onClick={
                                    menu=false
                                    if(!QuickWidgetProvider.pin(context))Toast.makeText(context,"Добавьте виджет «Быстрые карты» в меню рабочего стола",Toast.LENGTH_LONG).show()
                                })
                                DropdownMenuItem(text={Text("Управление картами")},leadingIcon={Icon(Icons.Default.Edit,null)},onClick={menu=false;onManage()})
                                DropdownMenuItem(text={Text("Часы")},leadingIcon={Icon(Icons.Default.Watch,null)},onClick={
                                    menu=false;context.startActivity(Intent(context,WatchSyncActivity::class.java))
                                })
                                DropdownMenuItem(text={Text("Настройки")},leadingIcon={Icon(Icons.Default.Settings,null)},onClick={menu=false;onSettings()})
                            }
                        }
                    },
                    colors=TopAppBarDefaults.topAppBarColors(containerColor=Bg,titleContentColor=Ink,actionIconContentColor=Ink)
                )
            },
            bottomBar={
                Surface(color=Bg,modifier=Modifier.navigationBarsPadding()) { Column {
                    WalletPrimaryButton(onClick={adding=true},modifier=Modifier.fillMaxWidth().padding(horizontal=WalletGrid.Edge,vertical=WalletGrid.S)) {
                        Icon(Icons.Default.Add,null,Modifier.size(24.dp));Spacer(Modifier.width(10.dp));Text("Добавить карту",fontSize=16.sp,fontWeight=FontWeight.SemiBold)
                    }
                    ru.merrcurys.seacard.features.purchases.WalletMainTabs(false,{},onPurchases)
                } }
            }
        ){insets->
            LazyColumn(
                modifier=Modifier.fillMaxSize().padding(insets).testTag("wallet-list"),
                contentPadding=PaddingValues(start=WalletGrid.Edge,end=WalletGrid.Edge,top=WalletGrid.S,bottom=WalletGrid.L),
                verticalArrangement=Arrangement.spacedBy(WalletGrid.XS)
            ) {
                item(key="search") {
                    WalletSearchField(query,{query=it},"Найти карту")
                }
                item(key="wallet-tabs"){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        FilterChip(selected=!favoritesOnly,onClick={favoritesOnly=false},label={Text("Все")})
                        FilterChip(selected=favoritesOnly,onClick={favoritesOnly=true},label={Text("Избранные")})
                    }
                }
                if(quick.isNotEmpty()) {
                    item(key="favorite-heading"){Section(if(favoritesOnly)"Избранные карты" else "Избранное",quick.size,walletMotion())}
                    if(compactRows || query.isNotBlank()) {
                        items(quick,key={"fav-"+it.key}){card->WalletCardRow(card,true,illustrated,walletMotion()){openFace(card,null)}}
                    } else {
                        items(quick.chunked(8),key={deck->"fav-deck-"+deck.first().key}){deck->
                            WalletDeck(deck,true,illustrated,walletMotion(),::openFace)
                        }
                    }
                }
                if(others.isNotEmpty()) {
                    item(key="all-heading"){Section(if(quick.isEmpty())"Все карты" else "Остальные карты",others.size,walletMotion())}
                    if(compactRows || query.isNotBlank()){
                        items(others,key={"card-"+it.key}){card->WalletCardRow(card,false,illustrated,walletMotion()){openFace(card,null)}}
                    } else {
                        items(others.chunked(8),key={deck->"all-deck-"+deck.first().key}){deck->
                            WalletDeck(deck,false,illustrated,walletMotion(),::openFace)
                        }
                    }
                }
                if(!ready) item(key="loading") {
                    Row(Modifier.fillMaxWidth().padding(vertical=WalletGrid.L),verticalAlignment=Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp),strokeWidth=2.dp)
                        Spacer(Modifier.width(WalletGrid.M));Text("Загружаем карты",color=Ink)
                    }
                } else if(favoritesOnly&&quick.isEmpty()&&query.isBlank()) item(key="empty-favorites"){
                    Column(Modifier.fillMaxWidth().padding(vertical=WalletGrid.XL),horizontalAlignment=Alignment.CenterHorizontally){
                        Icon(Icons.Default.StarBorder,null,Modifier.size(44.dp),tint=Muted)
                        Text("Пока нет избранных карт",style=MaterialTheme.typography.titleLarge,color=Ink)
                        TextButton(onClick={favoritesOnly=false}){Text("Посмотреть все карты")}
                    }
                } else if(cards.isEmpty()&&live.isEmpty()&&query.isBlank()) item(key="empty-wallet") {
                    Column(Modifier.fillMaxWidth().padding(vertical=WalletGrid.XL),horizontalAlignment=Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CreditCard,null,Modifier.size(56.dp),tint=Muted)
                        Spacer(Modifier.height(WalletGrid.L))
                        Text("Пока нет карт",style=MaterialTheme.typography.headlineSmall,color=Ink)
                        Spacer(Modifier.height(WalletGrid.S))
                        Text("Добавьте карту магазина. Постоянные коды доступны без интернета.",color=Muted,style=MaterialTheme.typography.bodyLarge,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                    }
                } else if(quick.isEmpty()&&others.isEmpty()&&query.isNotBlank()) item(key="empty-search") {
                    Column(Modifier.fillMaxWidth().padding(vertical=WalletGrid.XL),horizontalAlignment=Alignment.CenterHorizontally) {
                        Icon(Icons.Default.SearchOff,null,Modifier.size(40.dp),tint=Muted)
                        Spacer(Modifier.height(WalletGrid.M))
                        Text("По запросу ничего не найдено",color=Ink,style=MaterialTheme.typography.bodyLarge,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                        TextButton(onClick={query=""}) {Text("Сбросить поиск")}
                    }
                }

            }
        }
        }
        if(adding) ModalBottomSheet(onDismissRequest={adding=false},containerColor=Panel) {
            var chooseLive by rememberSaveable { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=WalletGrid.Edge).padding(bottom=WalletGrid.L),verticalArrangement=Arrangement.spacedBy(WalletGrid.S)) {
                if (chooseLive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { chooseLive = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                        Text("Динамический код", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    LiveShop.entries.forEach { shop ->
                        Surface(onClick = { adding = false; shop.openCard(context) }, color = Panel, shape = WalletShapes.medium) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically) {
                                StoreLogo("file:///android_asset/" + shop.cover, shop.title)
                                Spacer(Modifier.width(WalletGrid.M))
                                Column(Modifier.weight(1f)) {
                                    Text(shop.title, fontWeight = FontWeight.SemiBold)
                                    Text(if (shop in live) "Открыть карту" else "Подключить карту",
                                        style = MaterialTheme.typography.bodyMedium, color = Muted)
                                }
                                Icon(Icons.Default.ChevronRight, null, tint = Muted)
                            }
                        }
                    }
                    return@Column
                }
                Text("Добавить карту",color=Ink,fontSize=24.sp,fontWeight=FontWeight.Bold)
                Surface(onClick={adding=false;onAdd()},shape=RoundedCornerShape(WalletGrid.Radius),color=Panel) {
                    Row(Modifier.fillMaxWidth().heightIn(min=WalletGrid.Row).padding(vertical=WalletGrid.S),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Default.QrCodeScanner,null,Modifier.size(28.dp),tint=Accent)
                        Spacer(Modifier.width(WalletGrid.M));Column(Modifier.weight(1f)) {
                            Text("Сканировать карту",fontWeight=FontWeight.SemiBold);Text("Или ввести номер вручную",fontSize=13.sp,color=Muted)
                        }
                        Icon(Icons.Default.KeyboardArrowRight,null,tint=Muted)
                    }
                }
                Surface(onClick={adding=false;onChooseCover()},shape=RoundedCornerShape(WalletGrid.Radius),color=Panel) {
                    Row(Modifier.fillMaxWidth().heightIn(min=WalletGrid.Row).padding(vertical=WalletGrid.S),verticalAlignment=Alignment.CenterVertically){
                        Icon(Icons.Default.CreditCard,null,Modifier.size(28.dp),tint=Muted)
                        Spacer(Modifier.width(WalletGrid.M));Column(Modifier.weight(1f)){
                            Text("Выбрать магазин",fontWeight=FontWeight.SemiBold)
                            Text("Готовые обложки карт",fontSize=13.sp,color=Muted)
                        }
                        Icon(Icons.Default.KeyboardArrowRight,null,tint=Muted)
                    }
                }
                Surface(onClick = { chooseLive = true }, shape = WalletShapes.medium, color = Panel) {
                    Row(Modifier.fillMaxWidth().heightIn(min = WalletGrid.Row).padding(vertical = WalletGrid.S),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.QrCode2, null, Modifier.size(28.dp), tint = Accent)
                        Spacer(Modifier.width(WalletGrid.M))
                        Column(Modifier.weight(1f)) {
                            Text("Динамический код", fontWeight = FontWeight.SemiBold)
                            Text("Пятёрочка, Магнит, Дикси, Лента", fontSize = 13.sp, color = Muted)
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = Muted)
                    }
                }
            }
        }
    }
}
@Composable private fun Section(label:String,count:Int?,modifier:Modifier=Modifier) {
    Row(modifier.fillMaxWidth().padding(top=WalletGrid.L,bottom=WalletGrid.XS),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),fontSize=14.sp,fontWeight=FontWeight.SemiBold,color=Muted)
        if(count!=null)Text(count.toString(),fontSize=14.sp,color=Muted)
    }
}
@Composable private fun StoreLogo(model:Any?,name:String) {
    var loaded by remember(model){mutableStateOf(false)}
    Box(Modifier.size(WalletGrid.LogoWidth,WalletGrid.LogoHeight).clip(RoundedCornerShape(WalletGrid.S)).background(Border),contentAlignment=Alignment.Center) {
        if(!loaded)Text(name.take(1).ifBlank{"К"},fontSize=20.sp,fontWeight=FontWeight.Bold,color=Ink)
        if(model!=null)AsyncImage(model=model,contentDescription=null,contentScale=ContentScale.Crop,
            modifier=Modifier.fillMaxSize().then(if(loaded)Modifier.testTag("cover-ready-"+name) else Modifier),
            onSuccess={loaded=true},onError={loaded=false})
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun WalletCardRow(card:WalletFace,star:Boolean,illustrated:Boolean,modifier:Modifier=Modifier,onClick:()->Unit) {
    val context=LocalContext.current
    Column(modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().heightIn(min=WalletGrid.Row)
            .combinedClickable(role=Role.Button,onClickLabel="Открыть код",onClick=onClick).padding(vertical=WalletGrid.S),
        verticalAlignment=Alignment.CenterVertically
    ) {
        val model=card.frontCoverPath?.let{if(it.startsWith("cards/"))"file:///android_asset/"+MascotCatalog.cover(context,it,illustrated) else File(it)}
        StoreLogo(model,card.name);Spacer(Modifier.width(WalletGrid.M))
        Column(Modifier.weight(1f)) {
            Text(card.name,fontSize=16.sp,fontWeight=FontWeight.SemiBold,color=Ink,maxLines=2,overflow=TextOverflow.Ellipsis)
            if(card.type=="none")Text("Без кода",color=Muted,fontSize=13.sp)
            if (card.live != null) Text("Динамический код", color = Muted, fontSize = 13.sp)
            // The whole row opens the code; avoid redundant subtitles on every card.
        }
        if(star)Icon(Icons.Default.Star,"Избранная карта",tint=Accent,modifier=Modifier.size(18.dp))
        Spacer(Modifier.width(WalletGrid.S))
        Icon(if(card.live!=null) Icons.Default.QrCode2 else if(card.type=="none") Icons.Default.KeyboardArrowRight else Icons.Default.QrCodeScanner, null,tint=Muted,modifier=Modifier.size(24.dp))
    }
    HorizontalDivider(Modifier.padding(start=WalletGrid.RowTextInset),color=Border)
    }
}


/** Full card faces with exactly one exposed, clickable header per overlapping card. */
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun WalletDeck(cards:List<WalletFace>,star:Boolean,illustrated:Boolean,modifier:Modifier=Modifier,onCard:(WalletFace,CardMotionOrigin?)->Unit) {
    val context=LocalContext.current
    val screenHeight=LocalConfiguration.current.screenHeightDp
    val density=LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val faceWidth=maxWidth
        val faceHeight=(maxWidth/1.62f).coerceIn(148.dp,232.dp)
        val exposed=((screenHeight-faceHeight.value-287f)/(cards.size-1).coerceAtLeast(1)).coerceIn(61f,99f).dp
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(exposed-faceHeight)) {
            cards.forEachIndexed { index,card->
                key(card.key){
                    val front=index==cards.lastIndex
                    val art = when {
                        !illustrated -> null
                        card.live != null -> MascotArt(card.live.file, MatteCardColors.of(card.live.color))
                        else -> MascotCatalog.art(context, card.frontCoverPath)
                    }
                    val tone=Color(art?.background?:WalletPalette.cardTone(card.color))
                    val foreground=Color(art?.foreground?:WalletPalette.cardForeground(WalletPalette.cardTone(card.color)))
                    val interaction=remember{MutableInteractionSource()}
                    val pressed by interaction.collectIsPressedAsState()
                    val origin=remember(card.key){arrayOfNulls<CardMotionOrigin>(1)}
                    val pressAlpha by animateFloatAsState(if(pressed)0.97f else 1f,tween(90),label="card-press")
                    // The click target is exactly the exposed header, not the obscured full face.
                    // Otherwise Compose/accessibility taps the center of the hidden card and opens its neighbour.
                    Surface(modifier=Modifier.fillMaxWidth().height(faceHeight).zIndex(index.toFloat()).onGloballyPositioned{coords->
                        val point=coords.positionInWindow()
                        val visible=coords.boundsInWindow()
                        val header=with(density){(if(front)faceHeight else exposed).toPx()}
                        // A partly scrolled or clipped face has no trustworthy full origin.
                        origin[0]=if(kotlin.math.abs(visible.top-point.y)<2f&&visible.height>=header-2f)
                            CardMotionOrigin.of(point.x,point.y,coords.size.width,coords.size.height,header) else null
                    }.graphicsLayer{alpha=pressAlpha},
                        shape=WalletShapes.large,color=tone,border=BorderStroke(0.7.dp,art?.let{Color(it.material.rim)}?:lerp(tone,Color.White,0.22f)),
                        shadowElevation=if(front)5.dp else 2.dp) {
                        Box(Modifier.fillMaxSize()){
                            if(art!=null){
                                MatteCardBackground(art.material,Modifier.fillMaxSize(),compact=!front)
                                var loaded by remember(art.file){mutableStateOf(false)}
                                val imageSize=if(front)minOf(faceHeight*0.99f,faceWidth*0.63f) else faceWidth*0.43f
                                AsyncImage(model=card.live?.illustration ?: ("file:///android_asset/"+art.mascotPath),contentDescription=null,
                                    contentScale=ContentScale.Fit,
                                    modifier=Modifier.align(if(front)Alignment.CenterEnd else Alignment.TopEnd)
                                        .padding(end=faceWidth*(if(front)0.027f else 0.055f),top=faceWidth*(if(front)0.035f else 0.019f))
                                        .size(imageSize)
                                        .then(if(loaded)Modifier.testTag("cover-ready-"+card.name) else Modifier),
                                    onSuccess={loaded=true})
                            }
                            if(art==null)Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.White.copy(alpha=0.07f),Color.Transparent,Color.Black.copy(alpha=0.035f)))))
                            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(if(front)faceHeight else exposed)
                                .combinedClickable(interactionSource=interaction,indication=null,role=Role.Button,onClickLabel="Открыть код"){onCard(card,origin[0])}){
                                if(art!=null){
                                    Column(Modifier.align(Alignment.TopStart).fillMaxWidth(if(front)0.57f else 0.64f)
                                        .heightIn(min=exposed).padding(start=18.dp,end=8.dp,top=if(front)32.dp else 14.dp,bottom=if(front)8.dp else 4.dp),
                                        verticalArrangement=Arrangement.Top){
                                        val preferred=(if(front)(faceWidth.value*(if(card.name.length>18)0.065f else 0.073f)).coerceIn(21f,28f) else (faceWidth.value*0.06f).coerceIn(17f,22f)).sp
                                        val titleSize=fitCardTitle(card.name,faceWidth*(if(front)0.57f else 0.64f)-26.dp-(if(star)20.dp else 0.dp),preferred,MaterialTheme.typography.titleLarge)
                                        Row(verticalAlignment=Alignment.CenterVertically){
                                            Text(card.name,modifier=Modifier.weight(1f,fill=false),style=MaterialTheme.typography.titleLarge,
                                                fontSize=titleSize,
                                                lineHeight=(titleSize.value*1.14f).sp,fontWeight=FontWeight.SemiBold,color=foreground,
                                                maxLines=if(front)3 else 2,overflow=TextOverflow.Ellipsis)
                                            if (card.live != null && !front) Icon(Icons.Default.Sync, "Динамический код", tint = foreground, modifier = Modifier.size(16.dp))
                                            if(star){Spacer(Modifier.width(4.dp));Icon(Icons.Default.Star,"Избранная карта",tint=foreground,modifier=Modifier.size(16.dp))}
                                        }
                                    }
                                    if (front) Row(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(if (card.live == null) Icons.Default.QrCodeScanner else Icons.Default.QrCode2,
                                            null, tint = foreground, modifier = Modifier.size(26.dp))
                                        if (card.live != null) Text("Онлайн", Modifier.padding(start = 6.dp),
                                            color = foreground, style = MaterialTheme.typography.labelLarge)
                                    }
                                }else{
                                    val model=card.frontCoverPath?.let{if(it.startsWith("cards/"))"file:///android_asset/"+it else File(it)}
                                    if(front&&model!=null){
                                        var artworkReady by remember(model){mutableStateOf(false)}
                                        AsyncImage(model=model,contentDescription=null,contentScale=ContentScale.Fit,
                                            modifier=Modifier.fillMaxSize().padding(top=exposed,bottom=8.dp,start=12.dp,end=12.dp)
                                                .then(if(artworkReady)Modifier.testTag("cover-ready-"+card.name) else Modifier),
                                            onSuccess={artworkReady=true},onError={artworkReady=false})
                                    }
                                    Row(Modifier.align(Alignment.TopStart).fillMaxWidth().height(exposed).padding(horizontal=WalletGrid.M),
                                        verticalAlignment=Alignment.CenterVertically){
                                        if(!front||model==null){StoreLogo(model,card.name);Spacer(Modifier.width(WalletGrid.M))}
                                        Text(card.name,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,color=foreground,
                                            maxLines=2,overflow=TextOverflow.Ellipsis)
                                        if(star)Icon(Icons.Default.Star,"Избранная карта",tint=foreground,modifier=Modifier.size(18.dp))
                                        Spacer(Modifier.width(WalletGrid.S))
                                        Icon(if(card.live!=null) Icons.Default.QrCode2 else if(card.type=="none") Icons.Default.KeyboardArrowRight else Icons.Default.QrCodeScanner,null,tint=foreground,modifier=Modifier.size(23.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
