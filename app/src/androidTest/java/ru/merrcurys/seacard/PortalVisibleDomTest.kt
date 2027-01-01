package ru.merrcurys.seacard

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
        load("https://x5club.ru/lk/home",x5Control+x5Control)
        assertNull(x5())
        load("https://fixture.invalid/lk/home",x5Control)
        assertNull(x5())
        ui.runOnIdle {web.get().destroy()}
    }
}
