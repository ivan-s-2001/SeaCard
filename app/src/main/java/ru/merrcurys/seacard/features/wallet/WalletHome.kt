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
    MaterialTheme(colorScheme=darkColorScheme(
        primary=Accent,onPrimary=AccentInk,background=Bg,onBackground=Ink,surface=Panel,onSurface=Ink,
        onSurfaceVariant=Muted,outline=Border,secondary=Accent,onSecondary=AccentInk
    )) {
        Scaffold(
            containerColor=Bg,
            contentWindowInsets=WindowInsets.safeDrawing,
            topBar={
                TopAppBar(
                    title={ Column {
                        Text("Море карт",fontWeight=FontWeight.Bold,fontSize=24.sp)
                        Text("Кошелёк",fontSize=13.sp,color=Muted)
                    }},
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
                Surface(color=Bg) {
                    Button(onClick={adding=true},modifier=Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=10.dp).heightIn(min=54.dp),
                        shape=RoundedCornerShape(16.dp)) {
                        Icon(Icons.Default.Add,null,Modifier.size(24.dp));Spacer(Modifier.width(10.dp));Text("Добавить карту",fontSize=16.sp,fontWeight=FontWeight.SemiBold)
                    }
                }
            }
        ){insets->
            LazyColumn(
                modifier=Modifier.fillMaxSize().padding(insets),
                contentPadding=PaddingValues(start=20.dp,end=20.dp,top=6.dp,bottom=20.dp),
                verticalArrangement=Arrangement.spacedBy(10.dp)
            ) {
                item {
                    OutlinedTextField(
                        value=query,onValueChange={query=it},modifier=Modifier.fillMaxWidth(),
                        singleLine=true,shape=RoundedCornerShape(15.dp),
                        placeholder={Text("Найти карту",color=Muted)},
                        leadingIcon={Icon(Icons.Default.Search,null,tint=Muted)},
                        trailingIcon={if(query.isNotEmpty())IconButton(onClick={query=""}){Icon(Icons.Default.Close,"Очистить поиск")}},
                        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                        colors=OutlinedTextFieldDefaults.colors(unfocusedBorderColor=Border,focusedBorderColor=Accent)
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
                    Surface(color=Panel,shape=RoundedCornerShape(16.dp)) {
                        Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(24.dp),strokeWidth=2.dp)
                            Spacer(Modifier.width(14.dp));Text("Загружаем карты",color=Ink)
                        }
                    }
                } else if(cards.isEmpty()&&query.isBlank()) item {
                    Column(Modifier.fillMaxWidth().padding(vertical=28.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Wallet,null,Modifier.size(44.dp),tint=Muted)
                        Spacer(Modifier.height(12.dp));Text("Пока нет карт",fontSize=21.sp,fontWeight=FontWeight.SemiBold,color=Ink)
                        Spacer(Modifier.height(6.dp));Text("Добавьте дисконтную карту или выберите магазин ниже.",color=Muted,fontSize=15.sp)
                    }
                } else if(searched.isEmpty()&&shops.isEmpty()) item {
                    Text("По запросу ничего не найдено",Modifier.padding(vertical=24.dp),color=Muted,fontSize=16.sp)
                }
                if(shops.isNotEmpty()) {
                    item{Section("Онлайн-кабинеты",null)}
                    items(shops,key={it.name}){p->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Panel).padding(horizontal=12.dp,vertical=6.dp),
                            verticalAlignment=Alignment.CenterVertically
                        ) {
                            Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(role=Role.Button){openOfficial(context,p.officialCardUrl)}.padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                                StoreLogo("file:///android_asset/cards/"+p.logo,p.title)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)){
                                    Text(p.title,fontWeight=FontWeight.SemiBold,fontSize=16.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                                    Text("Открыть карту · онлайн",color=Muted,fontSize=13.sp)
                                }
                            }
                            IconButton(onClick={provider=p.name}){Icon(Icons.Default.AccountCircle,"Аккаунт "+p.title,tint=Muted)}
                        }
                    }
                }
            }
        }
        if(adding) ModalBottomSheet(onDismissRequest={adding=false},containerColor=Panel) {
            Column(Modifier.fillMaxWidth().padding(horizontal=20.dp).padding(bottom=22.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Text("Добавить карту",color=Ink,fontSize=24.sp,fontWeight=FontWeight.Bold)
                Surface(onClick={adding=false;onAdd()},shape=RoundedCornerShape(14.dp),color=Bg) {
                    Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Default.QrCodeScanner,null,Modifier.size(28.dp),tint=Accent)
                        Spacer(Modifier.width(14.dp));Column(Modifier.weight(1f)) {
                            Text("Сканировать карту",fontWeight=FontWeight.SemiBold);Text("Или ввести номер вручную",fontSize=13.sp,color=Muted)
                        }
                        Icon(Icons.Default.KeyboardArrowRight,null,tint=Muted)
                    }
                }
                Text("Аккаунты магазинов",color=Muted,fontSize=14.sp)
                PartnerProviders.entries.forEach { p->
                    Surface(onClick={adding=false;provider=p.name},shape=RoundedCornerShape(14.dp),color=Bg) {
                        Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                            StoreLogo("file:///android_asset/cards/"+p.logo,p.title)
                            Spacer(Modifier.width(12.dp));Text(p.signInLabel,Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
                            Icon(Icons.Default.KeyboardArrowRight,null,tint=Muted)
                        }
                    }
                }
            }
        }
        if(chosen!=null) ModalBottomSheet(onDismissRequest={provider=null},containerColor=Panel) {
            Column(Modifier.fillMaxWidth().padding(horizontal=20.dp).padding(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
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
    Row(Modifier.fillMaxWidth().padding(top=8.dp,bottom=2.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),fontSize=18.sp,fontWeight=FontWeight.SemiBold,color=Ink)
        if(count!=null)Text(count.toString(),fontSize=14.sp,color=Muted)
    }
}
@Composable private fun StoreLogo(model:Any?,name:String) {
    if(model!=null) AsyncImage(model=model,contentDescription=null,contentScale=ContentScale.Crop,
        modifier=Modifier.size(60.dp,44.dp).clip(RoundedCornerShape(8.dp)).background(Border))
    else Box(Modifier.size(60.dp,44.dp).clip(RoundedCornerShape(8.dp)).background(Border),contentAlignment=Alignment.Center) {
        Text(name.take(1).ifBlank{"К"},fontSize=20.sp,fontWeight=FontWeight.Bold,color=Ink)
    }
}
@Composable private fun WalletCardRow(card:Card,star:Boolean,onClick:()->Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Panel)
            .clickable(role=Role.Button,onClick=onClick).padding(horizontal=12.dp,vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically
    ) {
        val model=card.frontCoverPath?.let{if(it.startsWith("cards/"))"file:///android_asset/"+it else File(it)}
        StoreLogo(model,card.name);Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(card.name,fontSize=16.sp,fontWeight=FontWeight.SemiBold,color=Ink,maxLines=2,overflow=TextOverflow.Ellipsis)
            if(card.type=="none")Text("Без кода",color=Muted,fontSize=13.sp)
            else Text("Открыть код",color=Muted,fontSize=13.sp)
        }
        if(star)Icon(Icons.Default.Star,"Избранная карта",tint=Accent,modifier=Modifier.size(18.dp))
        Icon(Icons.Default.KeyboardArrowRight,null,tint=Muted)
    }
}
