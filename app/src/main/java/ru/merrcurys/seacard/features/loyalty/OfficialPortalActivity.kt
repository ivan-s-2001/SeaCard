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
import ru.merrcurys.seacard.domain.loyalty.api.MagnitPortalReadPolicy
import kotlinx.coroutines.withTimeoutOrNull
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
    var section by remember(provider){mutableStateOf(if(prefs.getBoolean(key,false))PortalSection.CARD else PortalSection.ACCOUNT)}
    var attempt by remember { mutableIntStateOf(0) }
    var pageReady by remember { mutableStateOf(false) }
    var autoFallbackUsed by remember { mutableStateOf(false) }
    var browserOpened by remember { mutableStateOf(false) }
    var currentPage by remember { mutableStateOf<String?>(null) }
    var showNative by remember { mutableStateOf(false) }
    var magnitStage by remember { mutableStateOf(MagnitCheckoutStage.IDLE) }
    var pendingBalance by remember { mutableStateOf<String?>(null) }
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
    DisposableEffect(lifecycle){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP){showNative=false;magnitStage=MagnitCheckoutStage.IDLE;pendingBalance=null;magnitData=null}}
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    fun navigate(target:PortalSection,checkoutFlow:Boolean=false){
        if(!checkoutFlow){magnitStage=MagnitCheckoutStage.IDLE;pendingBalance=null;magnitData=null}
        section=target
        if(target==PortalSection.CARD)prefs.edit().putBoolean(key,true).apply()
        browserOpened=false;showNative=false;currentPage=null
        failure=null;notice=null;inProgress=0;pageReady=false;attempt++
        web.stopLoading()
        web.loadUrl(if(checkoutFlow&&provider==OfficialLoyalty.MAGNIT&&target==PortalSection.ACCOUNT)"https://my.magnit.ru/today" else if(target==PortalSection.ACCOUNT&&!prefs.getBoolean(key,false))OfficialPortal.firstEntry(provider) else OfficialPortal.entry(provider,target))
    }
    fun beginMagnitCheckout(){
        showNative=false;pendingBalance=null;magnitData=null;magnitStage=MagnitCheckoutStage.BALANCE
        if(!pageReady||!VisibleBonusReader.magnitPage(currentPage))navigate(PortalSection.ACCOUNT,checkoutFlow=true)
    }
    // The user's one explicit checkout request navigates the two observed official pages.
    // Only read what those currently rendered pages already show; no credentials or private endpoints.
    LaunchedEffect(magnitStage,pageReady,currentPage,attempt,failure){
        if(magnitStage==MagnitCheckoutStage.IDLE)return@LaunchedEffect
        if(failure!=null){magnitStage=MagnitCheckoutStage.IDLE;pendingBalance=null;return@LaunchedEffect}
        if(!pageReady)return@LaunchedEffect
        if(magnitStage==MagnitCheckoutStage.BALANCE&&VisibleBonusReader.magnitPage(currentPage)){
            val balance=withTimeoutOrNull(6000){
                repeat(12){VisibleBonusReader.magnit(web)?.let{return@withTimeoutOrNull it};delay(350)}
                null
            }
            pendingBalance=balance;magnitStage=MagnitCheckoutStage.CARD
            navigate(PortalSection.CARD,checkoutFlow=true)
        }else if(magnitStage==MagnitCheckoutStage.CARD&&PortalVisibleMagnitQr.allows(currentPage)){
            val qr=withTimeoutOrNull(6500){
                repeat(12){PortalVisibleMagnitQr.read(web)?.let{return@withTimeoutOrNull it};delay(350)}
                null
            }
            magnitData=PortalCheckoutData(pendingBalance,qr);pendingBalance=null;magnitStage=MagnitCheckoutStage.IDLE;showNative=true
        }
    }
    fun back(){
        magnitStage=MagnitCheckoutStage.IDLE;pendingBalance=null;magnitData=null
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
                    view.stopLoading()
                    failure="Переход за пределы официального кабинета остановлен."
                    return
                }
                // OIDC redirects remain within the provider, with the original session.
                failure=null;pageReady=false;currentPage=null;showNative=false
            }
            override fun onPageCommitVisible(view:WebView,url:String){
                if(OfficialPortal.allows(provider,url)){pageReady=true;currentPage=url}
            }
            override fun doUpdateVisitedHistory(view:WebView,url:String,isReload:Boolean){
                if(OfficialPortal.allows(provider,url))currentPage=url
            }
            override fun onPageFinished(view:WebView,url:String){
                if(OfficialPortal.allows(provider,url)&&failure==null){inProgress=100;pageReady=true;currentPage=url}
            }
            override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError){
                if(request.isForMainFrame){
                    failure=when(error.errorCode){
                        WebViewClient.ERROR_HOST_LOOKUP->"Не найден адрес магазина. Проверьте интернет."
                        WebViewClient.ERROR_CONNECT->"Не удалось подключиться к магазину."
                        WebViewClient.ERROR_TIMEOUT->"Магазин не ответил вовремя."
                        else->"Не удалось загрузить кабинет (код ${error.errorCode})."
                    };inProgress=100
                }
            }
            override fun onReceivedHttpError(view:WebView,request:WebResourceRequest,errorResponse:WebResourceResponse){
                if(request.isForMainFrame&&errorResponse.statusCode>=400)
                    failure="Кабинет ответил ошибкой ${errorResponse.statusCode}. Попробуйте ещё раз или откройте в браузере."
            }
            override fun onReceivedSslError(view:WebView,handler:SslErrorHandler,error:SslError){
                handler.cancel()
                failure="Защищённое соединение не удалось установить."
            }
        }
        web.webChromeClient=object:WebChromeClient(){
            override fun onProgressChanged(view:WebView,newProgress:Int){inProgress=newProgress}
        }
        web.loadUrl(if(section==PortalSection.ACCOUNT)OfficialPortal.firstEntry(provider) else OfficialPortal.entry(provider,section))
        onDispose {
            runCatching{CookieManager.getInstance().flush()}
            web.stopLoading()
            web.webChromeClient=null
            web.webViewClient=WebViewClient()
            web.destroy()
        }
    }
    // Bounded wait: no permanent spinner when the provider never paints a page.
    LaunchedEffect(attempt){
        delay(15_000)
        if(!pageReady&&failure==null&&inProgress<100){
            web.stopLoading();inProgress=100
            failure="Встроенное окно не ответило за 15 секунд."
            if(!autoFallbackUsed&&!browserOpened){autoFallbackUsed=true;external()}
        }
    }
    BackHandler { if(showNative){showNative=false;magnitData=null}else back() }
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
                TextButton(onClick={external()}){Text("В браузере")}
            }
            val canRead=pageReady&&failure==null&&when(provider){
                OfficialLoyalty.MAGNIT->MagnitPortalReadPolicy.pageAllowed(currentPage)
                OfficialLoyalty.X5->X5PageReadPolicy.allows(currentPage)
            }
            if(magnitStage!=MagnitCheckoutStage.IDLE){
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(if(magnitStage==MagnitCheckoutStage.BALANCE)"Получаем бонусы…" else "Открываем QR…",modifier=Modifier.weight(1f))
                    TextButton(onClick={magnitStage=MagnitCheckoutStage.IDLE;pendingBalance=null}){Text("Отмена")}
                }
            }else if(canRead){
                Button(onClick={if(provider==OfficialLoyalty.MAGNIT)beginMagnitCheckout() else showNative=true},modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp)){
                    Text("QR и бонусы")
                }
            }
            if(inProgress in 0..99&&failure==null)LinearProgressIndicator(progress={inProgress/100f},modifier=Modifier.fillMaxWidth())
            notice?.let { Text(it,modifier=Modifier.padding(12.dp),style=MaterialTheme.typography.bodySmall) }
            Box(Modifier.weight(1f).fillMaxWidth()){
                AndroidView(factory={web},modifier=Modifier.fillMaxSize().testTag("official-web"))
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
                    magnitData?:PortalCheckoutData(null,null)
                }else{
                    val account=x5Native.account()
                    val qr=PortalVisibleX5Qr.read(web)
                    PortalCheckoutData(account.balanceLabel,qr)
                }
            },onBack={showNative=false;magnitData=null},onOfficial={if(provider==OfficialLoyalty.X5&&X5VisibleQrPolicy.allows(currentPage)){showNative=false;notice="Откройте свежий QR выбранной карты X5."}else navigate(PortalSection.CARD)},onRefresh=if(provider==OfficialLoyalty.MAGNIT)({beginMagnitCheckout()}) else null,storefront=storefront)
        }
    }
    }
}
