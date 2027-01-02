package ru.merrcurys.seacard

import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.merrcurys.seacard.features.loyalty.*

/** Synthetic local HTML in a real WebView: network is blocked, no accounts or real QR. */
@RunWith(AndroidJUnit4::class)
class PortalVisibleDomTest {
    @get:Rule val ui=createComposeRule()
    @Test fun exactPublicRouteAndVisibleDomBalanceWithMissingAndAmbiguousCases(){
        val web=AtomicReference<WebView>()
        val finished=AtomicInteger(0)
        ui.setContent {
            AndroidView(factory={context->WebView(context).also{v->
                v.settings.javaScriptEnabled=true
                v.settings.blockNetworkLoads=true
                v.webViewClient=object:WebViewClient(){
                    override fun onPageFinished(view:WebView,url:String){finished.incrementAndGet()}
                }
                web.set(v)
            }},modifier=Modifier.fillMaxSize())
        }
        ui.waitUntil(10_000){web.get()!=null}
        fun load(url:String,body:String){
            val before=finished.get()
            ui.runOnIdle {
                web.get().loadDataWithBaseURL(url,
                    """<!doctype html><meta name="viewport" content="width=device-width, initial-scale=1"><body style="font:18px sans-serif;background:#fff">$body</body>""",
                    "text/html","UTF-8",url)
            }
            ui.waitUntil(10_000){finished.get()>before}
        }
        fun magnit()=runBlocking{VisibleBonusReader.magnit(web.get()).valueOrNull()}
        fun x5()=runBlocking{VisibleBonusReader.x5(web.get()).valueOrNull()}
        val balance="""<a style="display:block;width:220px;height:60px" href="/profile/mplus">Бонусы<br>12 345,67</a>"""
        load("https://my.magnit.ru/today?src=pwa",balance)
        assertEquals("12345,67",magnit())
        load("https://my.magnit.ru/today",balance+balance)
        assertNull(magnit())
        load("https://my.magnit.ru/today","<div style='opacity:0'>$balance</div>")
        assertNull(magnit())
        load("https://my.magnit.ru/login",balance)
        assertNull(magnit())
        val x5Control="""<button style="width:220px;height:60px" aria-label="Перейти к балансу">Баланс<br>0</button>"""
        load("https://x5club.ru/lk",x5Control)
        assertEquals("0",x5())
        load("https://x5club.ru/lk/home",x5Control)
        assertEquals("0",x5())
        load("https://x5club.ru/lk?state=unknown",x5Control)
        assertNull(x5())
        val selected="https://x5club.ru/lk/cards/123456789012"
        val query="cardName="+java.net.URLEncoder.encode("Карта «X5 Клуба»","UTF-8").replace("+","%20")
        load("$selected?$query",x5Control)
        assertEquals("0",x5())
        load("$selected?$query&state=unknown",x5Control)
        assertNull(x5())

        load("https://x5club.ru/lk/home",x5Control+x5Control)
        assertNull(x5())
        load("https://fixture.invalid/lk/home",x5Control)
        assertNull(x5())
        ui.runOnIdle {web.get().destroy()}
    }

    @Test fun selectedX5CardReadsOnlyTheVisibleLabelledOfficialImage(){
        val web=AtomicReference<WebView>()
        val finished=AtomicInteger(0)
        val imageReady=AtomicInteger(0)
        val documentReady=AtomicInteger(0)
        val html=AtomicReference("")
        val png=ByteArrayOutputStream().use{out->
            val bitmap=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            bitmap.compress(Bitmap.CompressFormat.PNG,100,out);bitmap.recycle();out.toByteArray()
        }
        // This is a blank, synthetic PNG, not a QR code. Every resource receives a local
        // response; no real client IDs, authentication, card identifiers or network calls.
        ui.setContent{
            AndroidView(factory={context->WebView(context).also{v->
                v.settings.javaScriptEnabled=true
                v.settings.cacheMode=android.webkit.WebSettings.LOAD_NO_CACHE
                v.settings.blockNetworkLoads=false
                v.settings.loadsImagesAutomatically=true
                v.webViewClient=object:WebViewClient(){
                    override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest):WebResourceResponse{
                        if(request.url.scheme=="https"&&request.url.host=="x5club.ru"&&request.url.path=="/qrcode/fixture"){
                            imageReady.incrementAndGet()
                            return WebResourceResponse("image/png",null,200,"OK",mapOf("Cache-Control" to "no-store"),ByteArrayInputStream(png))
                        }
                        if(request.isForMainFrame&&request.url.scheme=="https"&&request.url.host=="x5club.ru"){
                            documentReady.incrementAndGet()
                            return WebResourceResponse("text/html","UTF-8",200,"OK",mapOf("Cache-Control" to "no-store"),ByteArrayInputStream(html.get().toByteArray(Charsets.UTF_8)))
                        }
                        return WebResourceResponse("text/plain","UTF-8",404,"Not found",emptyMap(),ByteArrayInputStream(ByteArray(0)))
                    }
                    override fun onPageFinished(view:WebView,url:String){finished.incrementAndGet()}
                }
                web.set(v)
            }},modifier=Modifier.fillMaxSize())
        }
        ui.waitUntil(10_000){web.get()!=null}
        val selected="https://x5club.ru/lk/cards/123456789012"
        val query="cardName="+java.net.URLEncoder.encode("Карта «X5 Клуба»","UTF-8").replace("+","%20")
        val photo="""<img alt="Qr код" src="https://x5club.ru/qrcode/fixture" width="160" height="160">"""
        val qr="""<section><h4>Отсканируйте QR-код на кассе</h4>$photo</section>"""
        fun load(url:String,body:String){
            // Use an intercepted top-level navigation, not loadDataWithBaseURL (its
            // subresource request was never issued by the CI WebView).
            val before=finished.get()
            val requests=documentReady.get()
            html.set("""<!doctype html><meta name="viewport" content="width=device-width, initial-scale=1"><body style="font:18px sans-serif;margin:8px">$body</body>""")
            ui.runOnIdle{web.get().loadUrl(url)}
            ui.waitUntil(10_000){finished.get()>before&&documentReady.get()>requests}
        }
        fun read()=runBlocking{PortalVisibleX5Qr.read(web.get()).valueOrNull()}
        try{
            load("$selected?$query",qr)
            ui.waitUntil(10_000){imageReady.get()>0}
            val present=read()!!
            assertEquals(256,present.bitmap.width)
            present.bitmap.recycle()
            load("$selected?$query",photo)
            assertNull(read())
            load("$selected?$query","<div style='display:none'>$qr</div>")
            assertNull(read())
            load("$selected?$query&state=unknown",qr)
            assertNull(read())
            // Regression: opening the real official QR can take longer than the old
            // four-second deadline, while a visible modal is still pending.
            load("$selected?$query","<template id='source'>$qr</template><div id='late'></div><script>setTimeout(()=>{document.getElementById('late').append(document.getElementById('source').content.cloneNode(true))},5500)</script>")
            val late=runBlocking{awaitPortalVisible(15_000){PortalVisibleX5Qr.read(web.get())}}.valueOrNull()
            assertNotNull(late);late!!.bitmap.recycle()
            load("https://x5club.ru/lk",qr)
            val home=read()!!
            assertEquals(256,home.bitmap.height)
            home.bitmap.recycle()
        }finally{ui.runOnIdle{web.get().destroy()}}
    }
    @Test fun delayedMagnitQrAndResponsiveMissingAreNotTransportTimeouts(){
        val web=AtomicReference<WebView>()
        val finished=AtomicInteger(0)
        val html=AtomicReference("")
        val png=ByteArrayOutputStream().use{out->
            val bitmap=Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            bitmap.compress(Bitmap.CompressFormat.PNG,100,out);bitmap.recycle();out.toByteArray()
        }
        val uri="data:image/png;base64,"+android.util.Base64.encodeToString(png,android.util.Base64.NO_WRAP)
        ui.setContent{
            AndroidView(factory={context->WebView(context).also{v->
                v.settings.javaScriptEnabled=true
                v.settings.cacheMode=android.webkit.WebSettings.LOAD_NO_CACHE
                v.webViewClient=object:WebViewClient(){
                    override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest):WebResourceResponse{
                        if(request.isForMainFrame&&request.url.scheme=="https"&&request.url.host=="my.magnit.ru"){
                            return WebResourceResponse("text/html","UTF-8",200,"OK",mapOf("Cache-Control" to "no-store"),ByteArrayInputStream(html.get().toByteArray(Charsets.UTF_8)))
                        }
                        return WebResourceResponse("text/plain","UTF-8",404,"Not found",emptyMap(),ByteArrayInputStream(ByteArray(0)))
                    }
                    override fun onPageFinished(view:WebView,url:String){finished.incrementAndGet()}
                }
                web.set(v)
            }},modifier=Modifier.fillMaxSize())
        }
        ui.waitUntil(10_000){web.get()!=null}
        fun load(body:String){
            val before=finished.get()
            html.set("""<!doctype html><meta name="viewport" content="width=device-width, initial-scale=1"><body style="font:18px sans-serif;margin:8px">$body</body>""")
            ui.runOnIdle{web.get().loadUrl("https://my.magnit.ru/qr")}
            ui.waitUntil(10_000){finished.get()>before}
        }
        try{
            val qr="""<section><h4>Покажите QR-код кассиру</h4><img src="$uri" width="160" height="160"></section>"""
            load("<template id='source'>$qr</template><div id='late'></div><script>setTimeout(()=>{document.getElementById('late').append(document.getElementById('source').content.cloneNode(true))},7500)</script>")
            val late=runBlocking{awaitPortalVisible(20_000){PortalVisibleMagnitQr.read(web.get())}}.valueOrNull()
            assertNotNull(late);assertEquals(640,late!!.bitmap.width);late.bitmap.recycle()
            load("<p>QR пока не открыт</p>")
            val missing=runBlocking{awaitPortalVisible(1400){PortalVisibleMagnitQr.read(web.get())}}
            assertEquals(PortalRead.Missing(PortalReadFailure.NOT_VISIBLE),missing)
            val timeout=runBlocking{awaitPortalVisible<String>(700){kotlinx.coroutines.delay(3000);error("late callback")}}
            assertEquals(PortalRead.Missing(PortalReadFailure.TIMEOUT),timeout)
        }finally{ui.runOnIdle{web.get().destroy()}}
    }

}
