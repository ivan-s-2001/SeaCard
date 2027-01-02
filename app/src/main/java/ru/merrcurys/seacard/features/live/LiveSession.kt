package ru.merrcurys.seacard.features.live

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.webkit.ProfileStore
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.*
import ru.merrcurys.seacard.features.live.LiveReply.Issue

// Only opt-in and ordering flags. The cookies remain in the individual WebView profiles.
internal class LiveCards(context: Context) {
    private val flags = context.getSharedPreferences("live_card_flags", Context.MODE_PRIVATE)
    fun linked(shop: LiveShop) = flags.getBoolean(shop.name, false)
    fun favorite(shop: LiveShop) = flags.getBoolean("star-" + shop.name, false)
    fun setFavorite(shop: LiveShop, value: Boolean) =
        flags.edit().putBoolean("star-" + shop.name, value).apply()
    fun link(shop: LiveShop) = flags.edit().putBoolean(shop.name, true).apply()
    fun forget(shop: LiveShop) = flags.edit().remove(shop.name).remove("star-" + shop.name).apply()
    fun entries() = LiveShop.entries.filter(::linked).associateWith(::favorite)
}

@Composable
internal fun rememberLiveCards(context: Context): Map<LiveShop, Boolean> {
    val cards = remember(context) { LiveCards(context) }
    var entries by remember(cards) { mutableStateOf(cards.entries()) }
    LifecycleResumeEffect(cards) {
        entries = cards.entries()
        val flags = context.getSharedPreferences("live_card_flags", Context.MODE_PRIVATE)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            entries = cards.entries()
        }
        flags.registerOnSharedPreferenceChangeListener(listener)
        onPauseOrDispose { flags.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return entries
}

internal enum class Stage { INTRO, LOADING, SITE, CODE, ERROR, REMOVING }

@SuppressLint("SetJavaScriptEnabled")
internal fun LiveShop.createBrowser(context: Context): WebView {
    check(WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE))
    return WebView(context).apply {
        WebViewCompat.setProfile(this, this@createBrowser.profile)
        WebViewCompat.getProfile(this).cookieManager.setAcceptThirdPartyCookies(this, false)
        settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptEnabled = true
            domStorageEnabled = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            cacheMode = WebSettings.LOAD_NO_CACHE
            safeBrowsingEnabled = true
        }
        // The authorized document can lay out its primary QR while detached.
        val display=context.resources.displayMetrics
        measure(android.view.View.MeasureSpec.makeMeasureSpec(display.widthPixels,android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(display.heightPixels,android.view.View.MeasureSpec.EXACTLY))
        layout(0,0,display.widthPixels,display.heightPixels)
        isSaveEnabled = false
    }
}

/** A single foreground checkout. Only a fully decoded QR creates a wallet entry. */
internal class LiveSession(
    private val context: Context,
    val shop: LiveShop,
    private val scope: CoroutineScope
) {
    private val cards = LiveCards(context)
    private val reader by lazy {
        LiveReader(shop, context.assets.open("live/checkout.js").bufferedReader().use { it.readText().trim() })
    }
    var linked by mutableStateOf(cards.linked(shop))
        private set
    var favorite by mutableStateOf(cards.favorite(shop))
        private set
    var stage by mutableStateOf(if (linked) Stage.LOADING else Stage.INTRO)
        private set
    var web by mutableStateOf<WebView?>(null)
        private set
    var code by mutableStateOf<LiveReply.Code?>(null)
        private set
    var domain by mutableStateOf("")
        private set
    var message by mutableStateOf("")
        private set
    var canRefresh by mutableStateOf(false)
        private set
    private var reading: Job? = null
    private var foreground = false
    private var navigating = false
    private var closed = false
    private var manualSite = false
    private var rejected = false
    private var version = 0L
    private var magnitPoints:String? = null

    private fun invalidate() {
        version++
        reading?.cancel()
        reading = null
        code = null
        canRefresh = false
    }

    private fun fail(reason: String) {
        invalidate()
        stage = Stage.ERROR
        message = reason
    }

    private fun site(reason: String) {
        invalidate()
        message = reason
        stage = Stage.SITE
    }

    fun resume() {
        foreground = true
        web?.onResume()
        if (closed || stage == Stage.INTRO || stage == Stage.ERROR) return
        if (web == null) open()
        else if (!navigating && !manualSite) inspect()
        else if (navigating) timeout()
    }

    fun pause() {
        foreground = false
        invalidate()
        if (stage == Stage.CODE) stage = Stage.LOADING
        web?.onPause()
    }

    private fun timeout() {
        reading?.cancel()
        reading = scope.launch {
            delay(25_000)
            if (foreground && navigating) fail("Магазин не ответил. Проверьте подключение и повторите попытку.")
        }
    }

    fun open() {
        if (closed || !foreground) return
        invalidate()
        rejected = false
        magnitPoints = null
        manualSite = false
        navigating = true
        stage = Stage.LOADING
        val browser = web ?: runCatching { shop.createBrowser(context) }.getOrNull()?.also {
            it.webViewClient = client
            web = it
        }
        if (browser == null) {
            fail("Для раздельного входа в магазины обновите Android System WebView или Chrome.")
            return
        }
        timeout()
        browser.loadUrl(shop.home)
    }

    fun showSite() {
        val browser = web
        if (browser == null || rejected || !shop.allows(browser.url)) return open()
        manualSite = true
        site("Войдите в аккаунт магазина.")
    }

    fun refresh() {
        if (closed || !foreground) return
        manualSite = false
        if (shop==LiveShop.MAGNIT || shop==LiveShop.X5 || rejected || !shop.checkout(web?.url)) open() else {
            stage = Stage.LOADING
            inspect()
        }
    }

    fun toggleFavorite() {
        if (!linked || closed) return
        favorite = !favorite
        cards.setFavorite(shop, favorite)
    }

    private fun inspect() {
        val browser = web ?: return
        if (!foreground || navigating || rejected || closed || manualSite) return
        if (!shop.checkout(browser.url)) {
            if(linked) fail("Нужно повторно войти в магазин.") else site("Войдите в аккаунт магазина.")
            return
        }
        invalidate()
        val document = version
        stage = Stage.LOADING
        reading = scope.launch {
            // Let the official page finish routing, including sign-in redirects.
            delay(300)
            while (isActive && foreground && document == version) {
                val started = SystemClock.elapsedRealtime()
                var displayMs=LivePolicy.REFRESH_MS
                var reply = reader.read(browser)
                // Client-side rendering can insert the X5 card after onPageFinished.
                for (wait in listOf(400L, 900L, 1500L, 2200L, 2800L)) {
                    if (reply != Issue.CHOOSE || shop !in setOf(LiveShop.X5,LiveShop.MAGNIT)) break
                    delay(wait)
                    reply = reader.read(browser)
                }
                if (!foreground || document != version || !isActive) return@launch
                when (reply) {
                    Issue.CHOOSE -> return@launch if(linked) fail("Магазин не показал основной код. Повторите или войдите заново.") else site("Войдите в аккаунт магазина.")
                    Issue.LOGIN -> return@launch if(linked) fail("Нужно повторно войти в магазин.") else site("Войдите в аккаунт магазина.")
                    Issue.CHANGED -> return@launch fail("Страница магазина изменилась. Повторите попытку.")
                    is LiveReply.MagnitRoute -> {
                        magnitPoints=reply.points
                        navigating=true
                        timeout()
                        browser.loadUrl("https://my.magnit.ru/qr")
                        return@launch
                    }
                    Issue.BLOCKED -> return@launch fail("Магазин временно ограничил запросы. Попробуйте позже.")
                    Issue.NETWORK -> return@launch fail("Не удалось обновить QR. Проверьте интернет.")
                    Issue.UNKNOWN -> return@launch fail("Магазин не вернул код. Проверьте карту на сайте.")
                    is LiveReply.Code -> {
                        val now = SystemClock.elapsedRealtime()
                        displayMs=reply.displayMs
                        if (!LivePolicy.current(started, now) || started+displayMs-now<1000)
                            return@launch fail("Обновите код перед показом.")
                        code = if(shop==LiveShop.MAGNIT) LiveReply.Code(reply.bitmap,reply.points?:magnitPoints,reply.displayMs) else reply
                        stage = Stage.CODE
                        if (!linked) {
                            cards.link(shop)
                            linked = true
                        }
                    }
                }
                delay(minOf(LivePolicy.MANUAL_MS,(started+displayMs-SystemClock.elapsedRealtime()).coerceAtLeast(0)))
                canRefresh = true
                delay((started + displayMs - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                code = null
                canRefresh = false
                stage = Stage.LOADING
                if(shop==LiveShop.MAGNIT && browser.url?.startsWith("https://my.magnit.ru/")==true){open();return@launch}
            }
        }
    }

    private val client = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            request.isForMainFrame && !shop.allows(request.url.toString())

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (closed) return
            invalidate()
            rejected = !shop.allows(url)
            if (rejected) {
                view.stopLoading()
                fail("Переход за пределы сайта магазина заблокирован.")
                return
            }
            domain = android.net.Uri.parse(url).host.orEmpty()
            navigating = true
            if (stage != Stage.SITE) stage = Stage.LOADING
            if (foreground) timeout()
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (closed || rejected || url != view.url || !shop.allows(url)) return
            domain = android.net.Uri.parse(url).host.orEmpty()
            navigating = false
            if (!manualSite) inspect() else invalidate()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (closed || navigating || rejected || view.url != url) return
            invalidate()
            if (!manualSite) inspect()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!closed && request.isForMainFrame) {
                rejected = true
                fail("Не удалось открыть магазин. Проверьте интернет.")
            }
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (!closed && request.isForMainFrame) {
                rejected = true
                fail("Сайт магазина временно недоступен. Попробуйте позднее.")
            }
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            if (!closed && error.url == view.url) {
                rejected = true
                fail("Не удалось подтвердить защищённое соединение с магазином.")
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (web === view) {
                invalidate()
                web = null
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
                if (!closed) fail("Страница магазина закрылась. Откройте её ещё раз.")
            }
            return true
        }
    }

    private fun disposeBrowser() {
        invalidate()
        web?.let { view ->
            web = null
            view.webViewClient = WebViewClient()
            view.stopLoading()
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
    }

    fun close(forget: Boolean = false, done: () -> Unit = {}) {
        if (closed) return
        closed = true
        stage = Stage.REMOVING
        // Even if the renderer exited, disconnect must clear just this store.
        val profile = web?.let { WebViewCompat.getProfile(it) } ?: if (forget &&
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            ProfileStore.getInstance().getProfile(shop.profile)
        } else null
        disposeBrowser()
        if (forget) cards.forget(shop)
        if (profile == null || (linked && !forget)) {
            profile?.cookieManager?.flush()
            done()
            return
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) {
            WebStorageCompat.deleteBrowsingData(profile.webStorage) { done() }
        } else {
            profile.webStorage.deleteAllData()
            profile.cookieManager.removeAllCookies { profile.cookieManager.flush(); done() }
        }
    }
}
