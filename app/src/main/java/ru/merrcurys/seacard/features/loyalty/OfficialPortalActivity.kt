package ru.merrcurys.seacard.features.loyalty

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.design.wallet.WalletTitle

/**
 * Official account runs in its own first-party WebView session.
 * The app never asks for the password/SMS, copies cookies, injects a JS bridge,
 * changes UA, or claims this is a native REST connection. Reads only the two user-requested visible fields.
 */
private enum class MagnitCheckoutStage { IDLE, BALANCE, CARD }


class OfficialPortalActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val provider=OfficialLoyalty.fromId(intent.getStringExtra(EXTRA_PROVIDER))?:run{finish();return}
        // Protect personal account pages and temporary checkout codes.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val storefront=X5Storefront.fromId(intent.getStringExtra(EXTRA_STOREFRONT))
        setContent { SeaCardTheme { OfficialPortalScreen(provider,storefront){finish()} } }
    }
    override fun onStop(){
        runCatching { CookieManager.getInstance().flush() }
        super.onStop()
    }
    companion object{
        private const val EXTRA_PROVIDER="official_portal_provider"
        private const val EXTRA_STOREFRONT="x5_storefront"
        fun intent(context:Context,provider:OfficialLoyalty,storefront:X5Storefront=X5Storefront.PYATEROCHKA)=Intent(context,OfficialPortalActivity::class.java).apply {
            putExtra(EXTRA_PROVIDER,provider.name)
            putExtra(EXTRA_STOREFRONT,storefront.name)
            if(context !is android.app.Activity)addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfficialPortalScreen(provider:OfficialLoyalty,storefront:X5Storefront=X5Storefront.PYATEROCHKA,onClose:()->Unit){
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("portal-display",Context.MODE_PRIVATE)}
    val key="card-requested-"+provider.name
    val verifiedMagnitKey="magnit-checkout-verified"
    val returningMagnit=remember(provider){provider==OfficialLoyalty.MAGNIT&&prefs.getBoolean(verifiedMagnitKey,false)}
    var section by remember(provider){mutableStateOf(PortalSection.ACCOUNT)}
    var attempt by remember { mutableIntStateOf(0) }
    var navigationEpoch by remember { mutableLongStateOf(0L) }
    var pageReady by remember { mutableStateOf(false) }
    var browserOpened by remember { mutableStateOf(false) }
    var currentPage by remember { mutableStateOf<String?>(null) }
    var expectedMainUrl by remember { mutableStateOf<String?>(null) }
    var showNative by remember { mutableStateOf(false) }
    var magnitStage by remember { mutableStateOf(if(provider==OfficialLoyalty.MAGNIT)MagnitCheckoutStage.BALANCE else MagnitCheckoutStage.IDLE) }
    var compactProgress by remember { mutableStateOf(provider==OfficialLoyalty.MAGNIT) }
    var pendingBalance by remember { mutableStateOf<PortalRead<String>?>(null) }
    var magnitData by remember { mutableStateOf<PortalCheckoutData?>(null) }
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var inProgress by remember { mutableIntStateOf(0) }
    var failure by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val web=remember(provider) {
        WebView(context).apply {
            settings.javaScriptEnabled=true // Actual official website requires JS.
            settings.domStorageEnabled=true
            settings.allowFileAccess=false
            settings.allowContentAccess=false
            settings.allowFileAccessFromFileURLs=false
            settings.allowUniversalAccessFromFileURLs=false
            settings.mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.safeBrowsingEnabled=true
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically=false
            settings.mediaPlaybackRequiresUserGesture=true
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this,false)
            // Default platform UA; no request interception, no injected script or fake identity.
        }
    }
    val x5Native=remember(web){X5PageReadAdapter(web)}
    // Home may expose both values in one official mobile layout. Never auto-select a card.
    var x5Automatic by remember { mutableStateOf<Pair<PortalReadTicket,PortalCheckoutData>?>(null) }
    var x5Loading by remember { mutableStateOf(provider==OfficialLoyalty.X5) }
    var x5WatchRequest by remember { mutableIntStateOf(0) }
    var x5Watching by remember { mutableStateOf(false) }
    var x5Balance by remember { mutableStateOf<PortalRead.Observed<String>?>(null) }
    var x5UserRequested by remember { mutableStateOf(false) }
    var x5NeedsReload by remember { mutableStateOf(false) }
    fun watchX5(){
        // Leave the official page interactive. The user can open its real QR control.
        showNative=false;x5Automatic=null;x5UserRequested=true;x5WatchRequest++
        notice="Откройте QR-код на этой странице или выберите действующую карту X5."
        if(x5NeedsReload&&X5VisibleQrPolicy.allows(web.url)){
            // Explicit refresh after a previously displayed code must not grant an
            // old still-open modal a new local freshness window.
            x5NeedsReload=false;pageReady=false;currentPage=null;navigationEpoch++;attempt++
            web.reload()
        }
    }
    LaunchedEffect(provider,pageReady,currentPage,attempt,failure,x5WatchRequest){
        if(provider!=OfficialLoyalty.X5)return@LaunchedEffect
        if(failure!=null){x5Loading=false;x5Watching=false;x5Balance=null;return@LaunchedEffect}
        if(!pageReady)return@LaunchedEffect
        x5Loading=false // Never cover the official QR button while waiting for it.
        val page=PortalReadContract.page(provider,currentPage)
        if(page==null){x5Balance=null;x5Watching=false;x5NeedsReload=false;return@LaunchedEffect}
        val acceptsQr=X5VisibleQrPolicy.allows(currentPage)
        if(!acceptsQr)return@LaunchedEffect
        val ticket=PortalReadTicket(navigationEpoch,currentPage)
        if(!ticket.stillCurrent(navigationEpoch,web.url))return@LaunchedEffect
        val userRequested=x5UserRequested
        val selected=page==PortalReadPage.X5_CARD&&
            runCatching{java.net.URI(currentPage!!).path.matches(Regex("/lk/cards/[0-9]{1,32}"))}.getOrDefault(false)
        x5Watching=true
        try {
            val balance=awaitPortalVisible(8_000){
                if(ticket.stillCurrent(navigationEpoch,web.url))x5Native.visibleBalance()
                else PortalRead.Missing(PortalReadFailure.PAGE_CHANGED)
            }
            if(!ticket.stillCurrent(navigationEpoch,web.url)||showNative)return@LaunchedEffect
            if(balance is PortalRead.Observed<String>)x5Balance=balance
            // A modal can obscure the balance control; retain only a freshly observed
            // shared X5 balance from this official session, entirely in memory.
            val qr=awaitPortalVisible(if(selected||userRequested)60_000 else 15_000){
                if(ticket.stillCurrent(navigationEpoch,web.url))PortalVisibleX5Qr.read(web)
                else PortalRead.Missing(PortalReadFailure.PAGE_CHANGED)
            }
            if(!ticket.stillCurrent(navigationEpoch,web.url)||showNative)return@LaunchedEffect
            val recent=x5Balance?.takeIf{PortalFreshness.current(it.atElapsedMillis,android.os.SystemClock.elapsedRealtime(),PortalFreshness.BALANCE_FRESH_WINDOW_MS)}
            val data=PortalCheckoutData(recent?:balance,qr)
            if(data.qr!=null){
                x5Automatic=ticket to data
                x5NeedsReload=true;x5UserRequested=false;notice=null;showNative=true
            }else if(userRequested){
                notice=if((qr as? PortalRead.Missing)?.reason==PortalReadFailure.TIMEOUT)
                    "QR не загрузился. Повторите открытие кода в кабинете."
                else "Код пока не открыт. Нажмите QR-код карты в кабинете и повторите."
            }
        }finally{x5Watching=false}
    }

    LaunchedEffect(navigationEpoch){
        if(x5Automatic?.first?.stillCurrent(navigationEpoch,web.url)!=true)x5Automatic=null
    }
    DisposableEffect(lifecycle){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP){navigationEpoch++;showNative=false;magnitStage=MagnitCheckoutStage.IDLE;compactProgress=false;pendingBalance=null;magnitData=null;x5Balance=null;x5UserRequested=false;x5Automatic=null}}
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    fun navigate(target:PortalSection,checkoutFlow:Boolean=false){
        if(!checkoutFlow){magnitStage=MagnitCheckoutStage.IDLE;compactProgress=false;pendingBalance=null;magnitData=null}
        section=target
        if(target==PortalSection.CARD)prefs.edit().putBoolean(key,true).apply()
        browserOpened=false;showNative=false;currentPage=null;navigationEpoch++;magnitData=null;x5NeedsReload=false
        failure=null;notice=null;inProgress=0;pageReady=false;attempt++
        web.stopLoading()
        val destination=if(checkoutFlow&&provider==OfficialLoyalty.MAGNIT&&target==PortalSection.ACCOUNT)"https://my.magnit.ru/today" else if(target==PortalSection.ACCOUNT&&!prefs.getBoolean(key,false))OfficialPortal.firstEntry(provider) else OfficialPortal.entry(provider,target)
        expectedMainUrl=destination;web.loadUrl(destination)
    }
    fun beginMagnitCheckout(){
        showNative=false;pendingBalance=null;magnitData=null;compactProgress=true;magnitStage=MagnitCheckoutStage.BALANCE
        if(!pageReady||!VisibleBonusReader.magnitPage(currentPage))navigate(PortalSection.ACCOUNT,checkoutFlow=true)
    }
    // The user's one explicit checkout request navigates the two observed official pages.
    // Only read what those currently rendered pages already show; no credentials or private endpoints.
    LaunchedEffect(magnitStage,pageReady,currentPage,attempt,failure,navigationEpoch){
        if(magnitStage==MagnitCheckoutStage.IDLE)return@LaunchedEffect
        if(failure!=null){magnitStage=MagnitCheckoutStage.IDLE;compactProgress=false;pendingBalance=null;prefs.edit().remove(verifiedMagnitKey).apply();return@LaunchedEffect}
        if(!pageReady)return@LaunchedEffect
        if((magnitStage==MagnitCheckoutStage.BALANCE&&!VisibleBonusReader.magnitPage(currentPage))||(magnitStage==MagnitCheckoutStage.CARD&&!PortalVisibleMagnitQr.allows(currentPage))){
            // Authentication or another official screen must remain visible to the user.
            compactProgress=false;magnitStage=MagnitCheckoutStage.IDLE;pendingBalance=null;prefs.edit().remove(verifiedMagnitKey).apply();return@LaunchedEffect
        }
        val ticket=PortalReadTicket(navigationEpoch,currentPage)
        if(!ticket.stillCurrent(navigationEpoch,web.url)){
            magnitStage=MagnitCheckoutStage.IDLE;compactProgress=false;pendingBalance=null
            notice="Страница кабинета изменилась. Откройте QR и бонусы снова."
            return@LaunchedEffect
        }
        if(magnitStage==MagnitCheckoutStage.BALANCE&&VisibleBonusReader.magnitPage(currentPage)){
            val balance=awaitPortalVisible(8000){
                if(!ticket.stillCurrent(navigationEpoch,web.url)) PortalRead.Missing(PortalReadFailure.PAGE_CHANGED)
                else VisibleBonusReader.magnit(web)
            }
            if(!ticket.stillCurrent(navigationEpoch,web.url))return@LaunchedEffect
            pendingBalance=balance;magnitStage=MagnitCheckoutStage.CARD
            navigate(PortalSection.CARD,checkoutFlow=true)
        }else if(magnitStage==MagnitCheckoutStage.CARD&&PortalVisibleMagnitQr.allows(currentPage)){
            val qr=awaitPortalVisible(20_000){
                if(!ticket.stillCurrent(navigationEpoch,web.url)) PortalRead.Missing(PortalReadFailure.PAGE_CHANGED)
                else PortalVisibleMagnitQr.read(web)
            }
            if(!ticket.stillCurrent(navigationEpoch,web.url))return@LaunchedEffect
            val data=PortalCheckoutData(pendingBalance?:PortalRead.Missing(PortalReadFailure.NOT_VISIBLE),qr)
            // This persistent preference is only a UX hint, never a proof of an authenticated session.
            prefs.edit().putBoolean(verifiedMagnitKey,data.state==PortalCheckoutState.READY).apply()
            magnitData=data;pendingBalance=null;compactProgress=false;magnitStage=MagnitCheckoutStage.IDLE;showNative=true
        }
    }
    fun back(){
        navigationEpoch++;showNative=false;pageReady=false;currentPage=null
        magnitStage=MagnitCheckoutStage.IDLE;compactProgress=false;pendingBalance=null;magnitData=null
        if(web.canGoBack()){
            failure=null;notice=null;web.goBack()
        }else onClose()
    }
    fun external(){
        // Never forward the current URL (it may contain an OAuth transaction).
        val fixed=Uri.parse(OfficialPortal.entry(provider,section))
        runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context,fixed) }
            .onSuccess { browserOpened=true }
            .onFailure { notice="Не удалось открыть браузер." }
    }

    DisposableEffect(web,provider){
        web.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean{
                if(!request.isForMainFrame)return false
                val allowed=OfficialPortal.allows(provider,request.url.toString())
                if(!allowed)notice="Ссылка ведёт за пределы кабинета. Откройте официальный кабинет в браузере."
                return !allowed
            }
            override fun onPageStarted(view:WebView,url:String?,favicon:Bitmap?){
                if(url==null||!OfficialPortal.allows(provider,url)){
                    view.stopLoading();navigationEpoch++;pageReady=false;currentPage=null;showNative=false;magnitData=null
                    failure="Переход за пределы официального кабинета остановлен."
                    return
                }
                // OIDC redirects remain within the provider, with the original session.
                navigationEpoch++;attempt++;expectedMainUrl=url
                failure=null;pageReady=false;currentPage=null;showNative=false;magnitData=null;inProgress=0
            }
            override fun onPageCommitVisible(view:WebView,url:String){
                if(OfficialPortal.allows(provider,url)&&PortalReadContract.currentDocument(view.url,url,expectedMainUrl)&&failure==null){
                    pageReady=true;currentPage=url
                }
            }
            override fun doUpdateVisitedHistory(view:WebView,url:String,isReload:Boolean){
                if(OfficialPortal.allows(provider,url)&&view.url==url){
                    if(pageReady&&currentPage!=url){
                        // Same-document SPA navigation invalidates all pending reader results.
                        navigationEpoch++;showNative=false;magnitData=null;currentPage=url
                    }
                    expectedMainUrl=url
                }
            }
            override fun onPageFinished(view:WebView,url:String){
                if(OfficialPortal.allows(provider,url)&&failure==null&&PortalReadContract.currentDocument(view.url,url,expectedMainUrl)){
                    inProgress=100;pageReady=true;currentPage=url
                }
            }
            override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError){
                if(request.isForMainFrame&&request.url.toString()==expectedMainUrl){
                    navigationEpoch++;pageReady=false;showNative=false;magnitData=null
                    failure=when(error.errorCode){
                        WebViewClient.ERROR_HOST_LOOKUP->"Не найден адрес магазина. Проверьте интернет."
                        WebViewClient.ERROR_CONNECT->"Не удалось подключиться к магазину."
                        WebViewClient.ERROR_TIMEOUT->"Магазин не ответил вовремя."
                        else->"Не удалось загрузить кабинет (код ${error.errorCode})."
                    };inProgress=100
                }
            }
            override fun onReceivedHttpError(view:WebView,request:WebResourceRequest,errorResponse:WebResourceResponse){
                if(request.isForMainFrame&&request.url.toString()==expectedMainUrl&&errorResponse.statusCode>=400){
                    navigationEpoch++;pageReady=false;showNative=false;magnitData=null
                    failure=when(errorResponse.statusCode){
                        401->"Требуется повторный официальный вход."
                        403->"Доступ к кабинету отклонён магазином."
                        429->"Слишком много запросов. Попробуйте позже."
                        else->"Кабинет ответил ошибкой ${errorResponse.statusCode}. Попробуйте ещё раз или откройте в браузере."
                    }
                }
            }
            override fun onReceivedSslError(view:WebView,handler:SslErrorHandler,error:SslError){
                // Never proceed past an invalid certificate, including third-party assets.
                handler.cancel()
                if(PortalTlsPolicy.isMainDocument(error.url,expectedMainUrl,view.url,currentPage)){
                    navigationEpoch++;pageReady=false;showNative=false;magnitData=null
                    val detail=when(error.primaryError){
                        SslError.SSL_EXPIRED->"Срок действия сертификата истёк."
                        SslError.SSL_NOTYETVALID,SslError.SSL_DATE_INVALID->"Проверьте автоматическую дату и время телефона."
                        SslError.SSL_IDMISMATCH->"Сертификат не соответствует адресу магазина."
                        SslError.SSL_UNTRUSTED->"Телефон не доверяет сертификату магазина."
                        else->"Не удалось подтвердить сертификат магазина."
                    }
                    val host=PortalTlsPolicy.host(error.url)
                    failure="Не удалось установить защищённое соединение"+(host?.let{" с "+it}.orEmpty())+". "+detail
                    inProgress=100
                } // An optional resource failure does not invalidate the main document.
            }
        }
        web.webChromeClient=object:WebChromeClient(){
            override fun onProgressChanged(view:WebView,newProgress:Int){inProgress=newProgress}
        }
        val first=if(returningMagnit)"https://my.magnit.ru/today" else if(section==PortalSection.ACCOUNT)OfficialPortal.firstEntry(provider) else OfficialPortal.entry(provider,section)
        expectedMainUrl=first;web.loadUrl(first)
        onDispose {
            runCatching{CookieManager.getInstance().flush()}
            web.stopLoading()
            web.webChromeClient=null
            web.webViewClient=WebViewClient()
            web.destroy()
        }
    }
    // Bounded wait: no permanent spinner when the provider never paints a page.
    LaunchedEffect(attempt,pageReady){
        if(pageReady)return@LaunchedEffect
        delay(15_000)
        if(!pageReady&&failure==null){
            web.stopLoading();inProgress=100;navigationEpoch++;showNative=false;magnitData=null
            failure="Встроенное окно не ответило за 15 секунд."
            // No automatic second browser window; user can open the official site explicitly.
        }
    }
    BackHandler { if(showNative){navigationEpoch++;showNative=false;magnitData=null}else back() }
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        contentWindowInsets=WindowInsets.safeDrawing,
        topBar={
            TopAppBar(
                title={ WalletTitle(if(provider==OfficialLoyalty.X5)storefront.title else "Магнит") },
                navigationIcon={IconButton(onClick=onClose){Icon(Icons.AutoMirrored.Filled.ArrowBack,"К кошельку")}},
                actions={ IconButton(onClick={navigate(section)}) { Icon(Icons.Default.Refresh,"Обновить кабинет") } }
            )
        }
    ){padding->
        Column(Modifier.fillMaxSize().padding(padding)){
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),
                horizontalArrangement=Arrangement.spacedBy(8.dp)
            ){
                OfficialPortal.sections(provider).forEach { tab->
                    FilterChip(selected=section==tab,onClick={navigate(tab)},label={Text(tab.label)},modifier=Modifier.testTag("portal-section-"+tab.name))
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                Text("Официальный кабинет",style=MaterialTheme.typography.labelMedium,modifier=Modifier.weight(1f),color=MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick={external()}){Text("Официальный сайт")}
            }
            val canRead=pageReady&&failure==null&&currentPage==web.url&&PortalReadContract.isCheckoutPage(provider,currentPage)
            if(x5Loading){
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }else if(magnitStage!=MagnitCheckoutStage.IDLE){
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(if(magnitStage==MagnitCheckoutStage.BALANCE)"Получаем бонусы…" else "Открываем QR…",modifier=Modifier.weight(1f))
                    TextButton(onClick={navigationEpoch++;magnitStage=MagnitCheckoutStage.IDLE;compactProgress=false;pendingBalance=null;magnitData=null}){Text("Отмена")}
                }
            }else if(canRead){
                Button(onClick={if(provider==OfficialLoyalty.MAGNIT)beginMagnitCheckout() else if(X5VisibleQrPolicy.allows(currentPage))watchX5() else navigate(PortalSection.CARD)},modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp)){
                    Text(if(provider==OfficialLoyalty.X5&&x5Watching)"Ожидаем QR — открыть код" else "QR и бонусы")
                }
            }
            if(inProgress in 0..99&&failure==null)LinearProgressIndicator(progress={inProgress/100f},modifier=Modifier.fillMaxWidth())
            notice?.let { Text(it,modifier=Modifier.padding(12.dp),style=MaterialTheme.typography.bodySmall) }
            Box(Modifier.weight(1f).fillMaxWidth()){
                AndroidView(factory={web},modifier=Modifier.fillMaxSize().testTag("official-web"))
                if((x5Loading||(compactProgress&&magnitStage==MagnitCheckoutStage.BALANCE))&&failure==null){
                    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
                        Column(Modifier.fillMaxSize().padding(20.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                            OnlineCheckoutTicket(provider,storefront,null,null,false)
                        }
                    }
                }
                failure?.let { message->
                    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
                        Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
                            Text(if(browserOpened)"Кабинет открыт в браузере" else "Кабинет недоступен",style=MaterialTheme.typography.headlineSmall)
                            Text(message)
                            Button(onClick={external()},modifier=Modifier.fillMaxWidth()){Text("Открыть в браузере")}
                            OutlinedButton(onClick={navigate(section)},modifier=Modifier.fillMaxWidth()){Text("Повторить встроенный вход")}
                        }
                    }
                }
            }
        }
    }
    if(showNative){
        // Keep the official WebView attached behind the native read-only screen.
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            PortalCheckoutPanel(provider,read={
                if(provider==OfficialLoyalty.MAGNIT){
                    magnitData?:PortalCheckoutData.missing(PortalReadFailure.PAGE_CHANGED)
                }else{
                    val auto=x5Automatic?.takeIf{it.first.stillCurrent(navigationEpoch,web.url)}?.second
                    if(auto?.qr?.visibleAt(android.os.SystemClock.elapsedRealtime())==true)auto
                    else PortalCheckoutData.missing(PortalReadFailure.PAGE_CHANGED)
                }
            },onBack={navigationEpoch++;showNative=false;magnitData=null},onOfficial={if(provider==OfficialLoyalty.X5&&X5VisibleQrPolicy.allows(currentPage)){navigationEpoch++;watchX5()}else navigate(PortalSection.CARD)},onRefresh=if(provider==OfficialLoyalty.MAGNIT)({beginMagnitCheckout()}) else null,storefront=storefront)
        }
    }
    }
}
