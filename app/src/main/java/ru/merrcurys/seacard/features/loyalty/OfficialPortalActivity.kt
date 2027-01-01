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
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.design.wallet.WalletTitle

/**
 * Official account runs in its own first-party WebView session.
 * The app never asks for the password/SMS, copies cookies, injects a JS bridge,
 * collects page contents, changes UA, or claims this is a native REST connection.
 */
class OfficialPortalActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val provider=OfficialLoyalty.fromId(intent.getStringExtra(EXTRA_PROVIDER))?:run{finish();return}
        // Protect personal account pages and temporary checkout codes.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent { SeaCardTheme { OfficialPortalScreen(provider){finish()} } }
    }
    override fun onStop(){
        runCatching { CookieManager.getInstance().flush() }
        super.onStop()
    }
    companion object{
        private const val EXTRA_PROVIDER="official_portal_provider"
        fun intent(context:Context,provider:OfficialLoyalty)=Intent(context,OfficialPortalActivity::class.java).apply {
            putExtra(EXTRA_PROVIDER,provider.name)
            if(context !is android.app.Activity)addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfficialPortalScreen(provider:OfficialLoyalty,onClose:()->Unit){
    val context=LocalContext.current
    var section by remember(provider){mutableStateOf(PortalSection.CARD)}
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
    fun navigate(target:PortalSection){
        section=target
        failure=null;notice=null;inProgress=0
        web.stopLoading()
        web.loadUrl(OfficialPortal.entry(provider,target))
    }
    fun back(){
        if(web.canGoBack()){
            failure=null;notice=null;web.goBack()
        }else onClose()
    }
    fun external(){
        // Never forward the current URL (it may contain an OAuth transaction).
        val fixed=Uri.parse(OfficialPortal.entry(provider,section))
        runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context,fixed) }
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
                failure=null
            }
            override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError){
                if(request.isForMainFrame)failure="Не удалось загрузить кабинет. Проверьте интернет или откройте в браузере."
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
        web.loadUrl(OfficialPortal.entry(provider,section))
        onDispose {
            runCatching{CookieManager.getInstance().flush()}
            web.stopLoading()
            web.webChromeClient=null
            web.webViewClient=WebViewClient()
            web.destroy()
        }
    }
    BackHandler { back() }
    Scaffold(
        contentWindowInsets=WindowInsets.safeDrawing,
        topBar={
            TopAppBar(
                title={ WalletTitle(if(provider==OfficialLoyalty.X5)"X5 Клуб" else "Магнит") },
                navigationIcon={IconButton(onClick=onClose){Icon(Icons.AutoMirrored.Filled.ArrowBack,"К кошельку")}},
                actions={ IconButton(onClick={failure=null;notice=null;if(web.url?.let{OfficialPortal.allows(provider,it)}==true)web.reload() else navigate(section)}) { Icon(Icons.Default.Refresh,"Обновить кабинет") } }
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
            if(inProgress in 0..99&&failure==null)LinearProgressIndicator(progress={inProgress/100f},modifier=Modifier.fillMaxWidth())
            notice?.let { Text(it,modifier=Modifier.padding(12.dp),style=MaterialTheme.typography.bodySmall) }
            Box(Modifier.weight(1f).fillMaxWidth()){
                AndroidView(factory={web},modifier=Modifier.fillMaxSize().testTag("official-web"))
                failure?.let { message->
                    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
                        Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
                            Text("Кабинет недоступен",style=MaterialTheme.typography.headlineSmall)
                            Text(message)
                            Button(onClick={navigate(section)},modifier=Modifier.fillMaxWidth()){Text("Повторить")}
                            OutlinedButton(onClick={external()},modifier=Modifier.fillMaxWidth()){Text("Открыть в браузере")}
                        }
                    }
                }
            }
        }
    }
}
