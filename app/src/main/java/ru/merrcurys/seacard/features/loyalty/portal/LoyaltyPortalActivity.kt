package ru.merrcurys.seacard.features.loyalty.portal

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import ru.merrcurys.seacard.core.design.wallet.WalletPalette
import ru.merrcurys.seacard.domain.loyalty.LoyaltyProvider
import org.json.JSONObject
import org.json.JSONTokener

/**
 * User-controlled, first-party website inside the wallet. The browser owns its
 * own session; this screen never reads or transfers OAuth state, cookies, or SMS.
 * The only data bridge reads visible labels on observed account pages.
 * Dynamic QR remains rendered by the provider: no offline copying or synthesis.
 */
class LoyaltyPortalActivity : ComponentActivity() {
    private lateinit var provider:LoyaltyProvider
    private lateinit var web:WebView
    private lateinit var summary:TextView
    private lateinit var progress:ProgressBar
    private lateinit var cardControls:LinearLayout
    private lateinit var root:LinearLayout
    private var current=PortalSection.CARD
    private val tabs=linkedMapOf<PortalSection,Button>()
    private var generation=0L

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        provider=runCatching{LoyaltyProvider.valueOf(intent.getStringExtra(EXTRA_PROVIDER).orEmpty())}.getOrElse {finish();return}
        current=runCatching{PortalSection.valueOf(intent.getStringExtra(EXTRA_SECTION).orEmpty())}.getOrDefault(PortalSection.CARD)
        if(current !in PortalRoutes.sections(provider))current=PortalSection.CARD
        root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(WalletPalette.BG)}
        ViewCompat.setOnApplyWindowInsetsListener(root){v,wi->
            val i=wi.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(i.left,i.top,i.right,i.bottom);wi
        }
        val header=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(8),0,dp(8),0)}
        header.addView(control("Назад"){finish()},LinearLayout.LayoutParams(-2,dp(48)))
        header.addView(TextView(this).apply{
            text=if(provider==LoyaltyProvider.X5)"X5 Клуб" else "Магнит"
            setTextColor(WalletPalette.INK);textSize=22f;typeface=android.graphics.Typeface.DEFAULT_BOLD
        },LinearLayout.LayoutParams(0,-2,1f))
        header.addView(control("В браузере"){openExternal(PortalRoutes.url(provider,current))},LinearLayout.LayoutParams(-2,dp(48)))
        root.addView(header)
        val scroller=HorizontalScrollView(this).apply{isHorizontalScrollBarEnabled=false}
        val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;setPadding(dp(12),0,dp(12),0)}
        PortalRoutes.sections(provider).take(3).forEach { section ->
            val button=control(section.label){go(section)}
            row.addView(button,LinearLayout.LayoutParams(-2,dp(48)))
            tabs[section]=button
        }
        val more=control("Ещё"){}
        more.setOnClickListener {
            val menu=PopupMenu(this,more)
            PortalRoutes.sections(provider).drop(3).forEach{ section->menu.menu.add(section.label).setOnMenuItemClickListener{go(section);true} }
            menu.show()
        }
        row.addView(more,LinearLayout.LayoutParams(-2,dp(48)))
        scroller.addView(row); root.addView(scroller)
        summary=TextView(this).apply{
            setTextColor(WalletPalette.MUTED);textSize=14f;setPadding(dp(16),dp(8),dp(16),dp(8))
            text="Вход и данные — на стороне магазина"
        };root.addView(summary,LinearLayout.LayoutParams(-1,-2))
        cardControls=LinearLayout(this).apply{
            orientation=LinearLayout.HORIZONTAL;visibility=View.GONE
            addView(control("Быстрая карта"){
                val valid=web.url?.let(PortalRoutes::preferredX5Url) ?: return@control
                runCatching { preferredFile().writeText(valid) }
                    .onSuccess{Toast.makeText(this@LoyaltyPortalActivity,"Карта запомнена на этом телефоне",Toast.LENGTH_SHORT).show()}
            })
            addView(control("Все карты"){web.loadUrl(PortalRoutes.url(provider,PortalSection.CARD))})
        }
        root.addView(cardControls,LinearLayout.LayoutParams(-1,-2))
        progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100;visibility=View.GONE}
        root.addView(progress,LinearLayout.LayoutParams(-1,dp(3)))
        web=WebView(this).apply{
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled=true
            settings.domStorageEnabled=true
            settings.allowFileAccess=false
            settings.allowContentAccess=false
            settings.mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.javaScriptCanOpenWindowsAutomatically=false
            settings.setSupportMultipleWindows(false)
            settings.safeBrowsingEnabled=true
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this,false)
            webViewClient=object:WebViewClient(){
                override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean{
                    if(!request.isForMainFrame)return false
                    val url=request.url.toString()
                    if(PortalRoutes.allowed(provider,url))return false
                    // No silent navigation to arbitrary hosts and no transfer of the session.
                    if(request.hasGesture() && request.url.scheme=="https")openExternal(url)
                    else summary.text="Переход не поддерживается внутри приложения. Откройте официальный кабинет в браузере."
                    return true
                }
                override fun onPageStarted(view:WebView,url:String?,favicon:android.graphics.Bitmap?){
                    generation++;summary.text="Загрузка официальной страницы";progress.visibility=View.VISIBLE
                    cardControls.visibility=View.GONE
                    if(url!=null&&!PortalRoutes.isDataPage(provider,url))PortalAccountStore.clear(provider)
                }
                override fun onPageFinished(view:WebView,url:String?){
                    if(url==null||!PortalRoutes.allowed(provider,url))return
                    val pageGeneration=generation
                    cardControls.visibility=if(provider==LoyaltyProvider.X5&&PortalRoutes.preferredX5Url(url)!=null)View.VISIBLE else View.GONE
                    updateSummary(url)
                    // Nuxt/React can finish the initial document before the account loads.
                    // Retry visible DOM only while the same page remains active, no HTTP calls.
                    for(delay in listOf(650L,1600L)) view.postDelayed({
                        if(!isFinishing&&generation==pageGeneration&&view.url==url)updateSummary(url)
                    },delay)
                    progress.visibility=View.GONE
                }
                override fun onReceivedError(view:WebView,req:WebResourceRequest,error:WebResourceError){
                    if(req.isForMainFrame){generation++;PortalAccountStore.clear(provider);summary.text="Страница не загрузилась. Попробуйте ещё раз или откройте в браузере.";progress.visibility=View.GONE}
                }
            }
            webChromeClient=object:WebChromeClient(){
                override fun onProgressChanged(view:WebView,newProgress:Int){progress.progress=newProgress;progress.visibility=if(newProgress<100)View.VISIBLE else View.GONE}
            }
        }
        root.addView(web,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
            override fun handleOnBackPressed(){if(web.canGoBack())web.goBack() else finish()}
        })
        go(current)
    }

    private fun go(section:PortalSection){
        current=section
        tabs.forEach{(key,button)->button.setTextColor(if(key==section) WalletPalette.ACCENT else WalletPalette.INK);button.isSelected=key==section}
        if(section==PortalSection.CARD)window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val saved=if(provider==LoyaltyProvider.X5&&section==PortalSection.CARD)runCatching {
            PortalRoutes.preferredX5Url(preferredFile().readText())
        }.getOrNull() else null
        web.loadUrl(saved?:PortalRoutes.url(provider,section))
    }
    private fun preferredFile()=java.io.File(noBackupFilesDir,"x5-preferred-card")


    private fun updateSummary(url:String) {
        if(!PortalRoutes.isDataPage(provider,url)){
            summary.text="Войдите на официальной странице магазина";return
        }
        val token=generation
        val origin=if(provider==LoyaltyProvider.X5)"https://x5club.ru" else "https://my.magnit.ru"
        // Reads only text presented in the currently visible account page; no
        // JavaScript bridge, no network interception or storage access.
        web.evaluateJavascript("""
          (function(){
            if(location.origin!=="$origin")return JSON.stringify({text:'',categories:[]});
            const visible=(document.body?.innerText||'').slice(0,20000);
            const label=visible.match(/(?:^|\n)(?:Баланс|Бонусы)[ \t\n]+[0-9]{1,9}(?:[.,][0-9]{1,2})?(?![0-9.,])(?:\s+[0-9]{1,9}(?:[.,][0-9]{1,2})?\s*₽)?/);
            const expiry=visible.match(/(?:^|\n)(?:К сгоранию\s+[0-9]{1,9}(?:[.,][0-9]{1,2})?(?![0-9.,])|[0-9]{1,9}\s+сгорят\s+[0-9]{1,2}\s+[а-яё]{3,15})/i);
            const text=(label?label[0].trim():'')+(expiry?'\n'+expiry[0].trim():'');
            const categoryPage=location.pathname.includes('FavoriteCategories')||location.pathname.includes('favorite-categories');
            const choices=categoryPage?Array.from(document.querySelectorAll('button,[role=button]')):[];
            if(categoryPage) for(const e of document.querySelectorAll('input[type=checkbox]')){
              const row=e.parentElement?.parentElement?.parentElement?.parentElement;
              if(row)choices.push(row);
            }
            const categories=choices.filter(e=>e.getClientRects().length && getComputedStyle(e).visibility==='visible')
              .map(e=>(e.innerText||'').trim()).filter(t=>t.length<=220&&/\d\s*%$/.test(t)).slice(0,100);
            return JSON.stringify({text,categories});
          })()
        """.trimIndent()) { encoded->
            if(token!=generation||web.url!=url||encoded==null)return@evaluateJavascript
            val visible=runCatching{
                val raw=JSONTokener(encoded).nextValue() as? String ?: return@runCatching null
                val json=JSONObject(raw)
                val arr=json.optJSONArray("categories")
                val texts=if(arr==null)emptyList() else (0 until arr.length()).map{arr.optString(it)}
                PortalVisibleParser.parse(provider,json.optString("text"),texts)
            }.getOrNull()
            if(visible!=null)PortalAccountStore.put(provider,visible)
            val parts=mutableListOf<String>()
            visible?.balance?.let {
                parts.add("Баллы: "+it.points+(it.equivalentRubles?.let{rub->" · "+rub+" ₽"}?:""))
                it.expiringPoints?.let{n->parts.add("Сгорает: "+n+(it.expiryLabel?.let{d->" "+d}?:""))}
            }
            if(current==PortalSection.CATEGORIES && !visible?.categories.isNullOrEmpty())parts.add("Категории: "+visible!!.categories.size)
            summary.text=if(parts.isEmpty())"Официальная страница · данные обновляет магазин" else parts.joinToString("     ")
        }
    }

    private fun openExternal(url:String){
        if(!url.startsWith("https://"))return
        runCatching{CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this,android.net.Uri.parse(url))}
            .onFailure{Toast.makeText(this,"Не удалось открыть браузер",Toast.LENGTH_SHORT).show()}
    }
    private fun control(title:String,action:()->Unit)=Button(this).apply{
        text=title;isAllCaps=false;setTextColor(WalletPalette.INK);textSize=14f
        minHeight=dp(48);setPadding(dp(8),0,dp(8),0)
        backgroundTintList=android.content.res.ColorStateList.valueOf(WalletPalette.PANEL);setOnClickListener{action()}
    }
    private fun dp(value:Int)=(value*resources.displayMetrics.density+0.5f).toInt()
    override fun onDestroy(){
        if(::web.isInitialized){generation++;web.stopLoading();root.removeView(web);web.destroy()}
        super.onDestroy()
    }
    companion object{
        private const val EXTRA_PROVIDER="provider"
        private const val EXTRA_SECTION="section"
        fun intent(context:Context,provider:LoyaltyProvider,section:PortalSection=PortalSection.CARD)=Intent(context,LoyaltyPortalActivity::class.java).apply{
            putExtra(EXTRA_PROVIDER,provider.name);putExtra(EXTRA_SECTION,section.name)
            if(context !is android.app.Activity)addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
