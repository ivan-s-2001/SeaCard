package ru.merrcurys.seacard.features.wallet

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import ru.merrcurys.seacard.domain.entity.Card
import ru.merrcurys.seacard.features.loyalty.OfficialLoyalty
import ru.merrcurys.seacard.features.quick.QuickFavorites
import ru.merrcurys.seacard.features.quick.QuickWidgetProvider
import ru.merrcurys.seacard.features.watch.WatchSyncActivity
import java.io.File
import ru.merrcurys.seacard.core.design.wallet.*
import ru.merrcurys.seacard.domain.loyalty.LoyaltyAccount
import ru.merrcurys.seacard.domain.loyalty.LoyaltyConnection

private fun openOfficial(context:Context,url:String) {
    // All destinations come from the fixed provider catalog.
    if(!PartnerProviders.entries.any { p -> p.links().any { it.second == url } || p.officialAccountUrl==url })return
    runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context,Uri.parse(url)) }
        .onFailure { Toast.makeText(context,"Не удалось открыть кабинет. Проверьте браузер и интернет.",Toast.LENGTH_LONG).show() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletHome(
    cards:List<Card>, ready:Boolean, favorites:List<Long>,
    onCard:(Card)->Unit, onAdd:()->Unit, onManage:()->Unit, onSettings:()->Unit
) {
    val context=LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var menu by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var provider by rememberSaveable { mutableStateOf<String?>(null) }
    val chosen=provider?.let{ p->PartnerProviders.entries.firstOrNull{it.name==p} }
    val account by produceState<LoyaltyAccount?>(null,chosen) {
        value=null
        if(chosen!=null) value=chosen.adapter.account()
    }
    val searched=remember(cards,query) {
        val q=query.trim().lowercase().replace('ё','е')
        cards.filter{it.name.lowercase().replace('ё','е').contains(q)}
    }
    val quick=remember(searched,favorites){ QuickFavorites.ordered(searched,favorites) }
    val others=remember(searched,quick){searched.filterNot { c->quick.any{it.id==c.id} }}
    val shops=remember(query) {
        val q=query.trim().lowercase().replace('ё','е')
        PartnerProviders.entries.filter{(it.title+" "+it.signInLabel).lowercase().replace('ё','е').contains(q)}
    }
    BackHandler(enabled=query.isNotEmpty()||chosen!=null||adding||menu) {
        when { chosen!=null->provider=null; adding->adding=false;menu->menu=false;else->query="" }
    }
    MaterialTheme(colorScheme=WalletColorScheme) {
        Box(Modifier.fillMaxSize().background(Bg),contentAlignment=Alignment.TopCenter) {
        Scaffold(
            modifier=Modifier.widthIn(max=WalletGrid.MaxContent).fillMaxSize(),
            containerColor=Bg,
            contentWindowInsets=WindowInsets.safeDrawing,
            topBar={
                TopAppBar(
                    title={ Text("Море карт",fontWeight=FontWeight.SemiBold,fontSize=28.sp,letterSpacing=(-0.5f).sp) },
                    actions={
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
                Surface(color=Bg,modifier=Modifier.navigationBarsPadding()) {
                    Button(onClick={adding=true},modifier=Modifier.fillMaxWidth().padding(horizontal=WalletGrid.Edge,vertical=WalletGrid.S).heightIn(min=WalletGrid.Touch),
                        shape=RoundedCornerShape(WalletGrid.Radius)) {
                        Icon(Icons.Default.Add,null,Modifier.size(24.dp));Spacer(Modifier.width(10.dp));Text("Добавить карту",fontSize=16.sp,fontWeight=FontWeight.SemiBold)
                    }
                }
            }
        ){insets->
            LazyColumn(
                modifier=Modifier.fillMaxSize().padding(insets),
                contentPadding=PaddingValues(start=WalletGrid.Edge,end=WalletGrid.Edge,top=WalletGrid.S,bottom=WalletGrid.L),
                verticalArrangement=Arrangement.spacedBy(WalletGrid.XS)
            ) {
                item {
                    TextField(
                        value=query,onValueChange={query=it},modifier=Modifier.fillMaxWidth(),
                        singleLine=true,shape=RoundedCornerShape(WalletGrid.Radius),
                        placeholder={Text("Найти карту",color=Muted)},
                        leadingIcon={Icon(Icons.Default.Search,null,tint=Muted)},
                        trailingIcon={if(query.isNotEmpty())IconButton(onClick={query=""}){Icon(Icons.Default.Close,"Очистить поиск")}},
                        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                        colors=TextFieldDefaults.colors(
                            focusedContainerColor=Panel,unfocusedContainerColor=Panel,
                            focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent
                        )
                    )
                }
                if(quick.isNotEmpty()) {
                    item{Section("Избранное",quick.size)}
                    items(quick,key={"fav-"+it.id}){card->WalletCardRow(card,true){onCard(card)}}
                }
                if(others.isNotEmpty()) {
                    item{Section(if(quick.isEmpty())"Мои карты" else "Остальные карты",others.size)}
                    items(others,key={"card-"+it.id}){card->WalletCardRow(card,false){onCard(card)}}
                }
                if(!ready) item {
                    Row(Modifier.fillMaxWidth().padding(vertical=WalletGrid.L),verticalAlignment=Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp),strokeWidth=2.dp)
                        Spacer(Modifier.width(WalletGrid.M));Text("Загружаем карты",color=Ink)
                    }
                } else if(cards.isEmpty()&&query.isBlank()) item {
                    Column(Modifier.fillMaxWidth().padding(top=WalletGrid.L,bottom=WalletGrid.XL)) {
                        Text("Пока нет карт",fontSize=24.sp,fontWeight=FontWeight.SemiBold,color=Ink,letterSpacing=(-0.3f).sp)
                        Spacer(Modifier.height(WalletGrid.S))
                        Text("Добавьте первую карту, чтобы показывать её на кассе без интернета.",color=Muted,fontSize=16.sp,lineHeight=24.sp)
                    }
                } else if(searched.isEmpty()&&shops.isEmpty()) item {
                    Text("По запросу ничего не найдено",Modifier.padding(vertical=24.dp),color=Muted,fontSize=16.sp)
                }
                if(shops.isNotEmpty()) {
                    item{Section("Магазины онлайн",null)}
                    items(shops,key={it.name}){p->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min=WalletGrid.Row).padding(vertical=WalletGrid.XS),
                            verticalAlignment=Alignment.CenterVertically
                        ) {
                            Row(Modifier.weight(1f).heightIn(min=WalletGrid.Touch).clickable(role=Role.Button,onClickLabel="Открыть официальную карту"){openOfficial(context,p.officialCardUrl)},verticalAlignment=Alignment.CenterVertically) {
                                StoreLogo("file:///android_asset/cards/"+p.logo,p.title)
                                Spacer(Modifier.width(WalletGrid.M))
                                Column(Modifier.weight(1f)){
                                    Text(p.title,fontWeight=FontWeight.SemiBold,fontSize=16.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                                    Text("Официальный кабинет",color=Muted,fontSize=13.sp)
                                }
                            }
                            IconButton(onClick={provider=p.name}){Icon(Icons.Default.AccountCircle,"Аккаунт "+p.title,tint=Muted)}
                        }
                        HorizontalDivider(Modifier.padding(start=WalletGrid.RowTextInset),color=Border)
                    }
                }
            }
        }
        }
        if(adding) ModalBottomSheet(onDismissRequest={adding=false},containerColor=Panel) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=WalletGrid.Edge).padding(bottom=WalletGrid.L),verticalArrangement=Arrangement.spacedBy(WalletGrid.S)) {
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
                HorizontalDivider(color=Border)
                Text("Аккаунты магазинов",color=Muted,fontSize=14.sp,fontWeight=FontWeight.Medium)
                PartnerProviders.entries.forEach { p->
                    Surface(onClick={adding=false;provider=p.name},shape=RoundedCornerShape(WalletGrid.Radius),color=Panel) {
                        Row(Modifier.fillMaxWidth().heightIn(min=WalletGrid.Row).padding(vertical=WalletGrid.S),verticalAlignment=Alignment.CenterVertically) {
                            StoreLogo("file:///android_asset/cards/"+p.logo,p.title)
                            Spacer(Modifier.width(12.dp));Text(p.signInLabel,Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
                            Icon(Icons.Default.KeyboardArrowRight,null,tint=Muted)
                        }
                    }
                }
            }
        }
        if(chosen!=null) ModalBottomSheet(onDismissRequest={provider=null},containerColor=Panel) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=WalletGrid.Edge).padding(bottom=WalletGrid.L),verticalArrangement=Arrangement.spacedBy(WalletGrid.M)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    StoreLogo("file:///android_asset/cards/"+chosen.logo,chosen.title)
                    Spacer(Modifier.width(12.dp));Text(chosen.title,fontSize=21.sp,fontWeight=FontWeight.Bold)
                }
                Text(when(account?.state){
                    LoyaltyConnection.CONNECTED -> "Аккаунт подключён"
                    LoyaltyConnection.EXPIRED -> "Требуется повторный вход"
                    LoyaltyConnection.UNAVAILABLE -> "Сервис недоступен"
                    LoyaltyConnection.SIGNED_OUT -> "Войдите в аккаунт"
                    LoyaltyConnection.NOT_CONFIGURED -> "Аккаунт не подключён"
                    null -> "Проверяем подключение"
                }+" · "+chosen.signInLabel,color=Muted,fontSize=14.sp)
                Text("Пока доступна официальная карта. Баллы, категории и история появятся здесь после подключения API.",color=Muted,fontSize=14.sp,lineHeight=20.sp)
                Button(onClick={openOfficial(context,chosen.officialCardUrl)},modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),shape=RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.QrCode,null);Spacer(Modifier.width(10.dp));Text("Показать официальную карту")
                }
                chosen.links().drop(1).forEach { (name,url)->
                    TextButton(onClick={openOfficial(context,url)},modifier=Modifier.fillMaxWidth()) { Text(name);Spacer(Modifier.weight(1f));Icon(Icons.Default.KeyboardArrowRight,null) }
                }
                TextButton(onClick={
                    val original=if(chosen==PartnerProviders.X5)OfficialLoyalty.X5 else OfficialLoyalty.MAGNIT
                    if(!original.pin(context))Toast.makeText(context,"Рабочий стол не поддерживает ярлыки",Toast.LENGTH_SHORT).show()
                },modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.Add,null);Spacer(Modifier.width(8.dp));Text("Ярлык официальной карты")}
            }
        }
    }
}
@Composable private fun Section(label:String,count:Int?) {
    Row(Modifier.fillMaxWidth().padding(top=WalletGrid.L,bottom=WalletGrid.XS),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),fontSize=14.sp,fontWeight=FontWeight.SemiBold,color=Muted)
        if(count!=null)Text(count.toString(),fontSize=14.sp,color=Muted)
    }
}
@Composable private fun StoreLogo(model:Any?,name:String) {
    if(model!=null) AsyncImage(model=model,contentDescription=null,contentScale=ContentScale.Crop,
        modifier=Modifier.size(WalletGrid.LogoWidth,WalletGrid.LogoHeight).clip(RoundedCornerShape(WalletGrid.S)).background(Border))
    else Box(Modifier.size(WalletGrid.LogoWidth,WalletGrid.LogoHeight).clip(RoundedCornerShape(WalletGrid.S)).background(Border),contentAlignment=Alignment.Center) {
        Text(name.take(1).ifBlank{"К"},fontSize=20.sp,fontWeight=FontWeight.Bold,color=Ink)
    }
}
@Composable private fun WalletCardRow(card:Card,star:Boolean,onClick:()->Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min=WalletGrid.Row)
            .clickable(role=Role.Button,onClickLabel="Открыть код",onClick=onClick).padding(vertical=WalletGrid.S),
        verticalAlignment=Alignment.CenterVertically
    ) {
        val model=card.frontCoverPath?.let{if(it.startsWith("cards/"))"file:///android_asset/"+it else File(it)}
        StoreLogo(model,card.name);Spacer(Modifier.width(WalletGrid.M))
        Column(Modifier.weight(1f)) {
            Text(card.name,fontSize=16.sp,fontWeight=FontWeight.SemiBold,color=Ink,maxLines=2,overflow=TextOverflow.Ellipsis)
            if(card.type=="none")Text("Без кода",color=Muted,fontSize=13.sp)
            // The whole row opens the code; avoid redundant subtitles on every card.
        }
        if(star)Icon(Icons.Default.Star,"Избранная карта",tint=Accent,modifier=Modifier.size(18.dp))
        Spacer(Modifier.width(WalletGrid.S))
        Icon(if(card.type=="none") Icons.Default.KeyboardArrowRight else Icons.Default.QrCodeScanner, null,tint=Muted,modifier=Modifier.size(24.dp))
    }
    HorizontalDivider(Modifier.padding(start=WalletGrid.RowTextInset),color=Border)
}
