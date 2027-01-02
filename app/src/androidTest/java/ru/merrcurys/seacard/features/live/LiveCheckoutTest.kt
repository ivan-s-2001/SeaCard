package ru.merrcurys.seacard.features.live

import android.graphics.Bitmap
import android.webkit.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.webkit.WebViewCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import ru.merrcurys.seacard.core.barcode.generateBarcodeBitmap
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList

/** All requests (including the top-level page) are served in memory. No real user or network. */
@RunWith(AndroidJUnit4::class)
class LiveCheckoutTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun scan(code: LiveReply.Code): String {
        val b = code.bitmap
        val margin = 48
        val width = b.width + 2 * margin
        val height = b.height + 2 * margin
        val pixels = IntArray(width * height) { -1 }
        b.getPixels(pixels, margin * width + margin, width, 0, 0, b.width, b.height)
        return MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(
            width, height, pixels))), mapOf(DecodeHintType.TRY_HARDER to true)).text
    }

    /**
     * Generated signed QR fixtures are already axis-aligned, without camera perspective.
     * ZXing's finder may fail on some timestamp-dependent masks even on a clean bitmap.
     * Decode the exact module grid, and independently require the original quiet zone.
     * Official images and the on-screen Magnit/Lenta tests still use normal detection.
     */
    private fun scanGeneratedQr(code: LiveReply.Code): String {
        val b=code.bitmap
        assertEquals(b.width,b.height)
        val n=b.width
        val pixels=IntArray(n*n)
        b.getPixels(pixels,0,n,0,0,n,n)
        val margin=32
        assertTrue(n>margin*2)
        assertTrue(pixels.all{it==android.graphics.Color.WHITE||it==android.graphics.Color.BLACK})
        assertTrue(pixels.any{it==android.graphics.Color.BLACK})
        assertTrue((0 until n).all{x->(0 until margin).all{y->
            pixels[y*n+x]==-1&&pixels[(n-1-y)*n+x]==-1&&
                pixels[x*n+y]==-1&&pixels[x*n+n-1-y]==-1
        }})
        val decoded=com.google.zxing.qrcode.QRCodeReader().decode(
            BinaryBitmap(HybridBinarizer(RGBLuminanceSource(n,n,pixels))),
            mapOf(DecodeHintType.PURE_BARCODE to true))
        assertEquals(BarcodeFormat.QR_CODE,decoded.barcodeFormat)
        return decoded.text
    }

    private fun fixture(shop: LiveShop, serve: (String) -> WebResourceResponse, url:String=shop.home,
                        check: suspend (LiveReader, WebView) -> Unit) = runBlocking {
        withContext(Dispatchers.Main) {
            val browser = shop.createBrowser(context)
            val ready = CompletableDeferred<Unit>()
            try {
                val profile = WebViewCompat.getProfile(browser)
                assertEquals(shop.profile, profile.name)
                assertFalse(profile.cookieManager.acceptThirdPartyCookies(browser))
                assertFalse(browser.settings.allowFileAccess)
                assertFalse(browser.settings.allowContentAccess)
                browser.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) = serve(r.url.path.orEmpty())
                    override fun onPageFinished(v: WebView, url: String) { ready.complete(Unit) }
                }
                browser.loadUrl(url)
                withTimeout(15_000) { ready.await() }
                val source = context.assets.open("live/checkout.js").bufferedReader().use { it.readText().trim() }
                check(LiveReader(shop, source), browser)
            } finally { browser.destroy() }
        }
    }

    private fun page(body: String = "") = WebResourceResponse("text/html", "utf-8",
        "<!doctype html><body>$body</body>".byteInputStream())
    private fun json(body: String, status: Int = 200) = WebResourceResponse("application/json", "utf-8",
        status, if (status == 200) "OK" else "Rejected", emptyMap(), body.byteInputStream())

    @Test fun magnitChangesCodeEvenIfBalanceFailsAndStopsOnLogout() {
        var index = 0
        val paths = CopyOnWriteArrayList<String>()
        fixture(LiveShop.MAGNIT, { path ->
            paths += path
            when (path) {
                "/profile" -> page()
                "/webgate/v1/user/totp" -> when (++index) {
                    1 -> json("""{"identifier":"001122334455","totp":"000001"}""")
                    2 -> json("""{"identifier":"001122334455","totp":"000002"}""")
                    else -> json("{}",401)
                }
                "/webgate/v3/user/balance" -> if(index == 1) json("""{"totalPointBalance":0}""") else json("{}",503)
                else -> json("{}",404)
            }
        },url="https://magnit.ru/profile") { reader, web ->
            val first = reader.read(web) as LiveReply.Code
            assertEquals("0",first.points)
            assertEquals("E001122334455T000001", scan(first))
            val second = reader.read(web) as LiveReply.Code
            assertNull(second.points)
            assertEquals("E001122334455T000002", scan(second))
            assertEquals(LiveReply.Issue.LOGIN, reader.read(web))
        }
        assertEquals(2, paths.count { it.endsWith("/balance") })
        assertFalse(paths.any { it.contains("transactions") || it.contains("receipt") })
    }

    @Test fun x5UsesOfficialImageAndUnambiguousBalance() {
        val image = ByteArrayOutputStream().apply {
            checkNotNull(generateBarcodeBitmap("fixture-card", "qr")).compress(Bitmap.CompressFormat.PNG, 100, this)
        }.toByteArray()
        fixture(LiveShop.X5, { path ->
            when (path) {
                "/lk" -> page("<img alt='qr-code' src='/qrcode/001122334455'><div role='button' aria-label='Перейти к балансу'>Баланс<br>125,5<br>0 ₽</div>")
                "/qrcode/001122334455" -> WebResourceResponse("image/png", null, image.inputStream())
                else -> json("{}",404)
            }
        }) { reader, web ->
            val reply = reader.read(web) as LiveReply.Code
            assertEquals("125,5",reply.points)
            assertEquals("fixture-card",scan(reply))
        }
    }

    @Test fun magnitPrimaryCabinetReturnsOnlyItsOfficialImage(){
        fixture(LiveShop.MAGNIT,{page("<a href='/profile/mplus'>Бонусы 125,5 К сгоранию 10</a>")}){reader,web->
            assertEquals(LiveReply.MagnitRoute("125,5"),reader.read(web))
        }
        val image=ByteArrayOutputStream().apply{
            checkNotNull(generateBarcodeBitmap("fixture-magnit-primary","qr")).compress(Bitmap.CompressFormat.PNG,100,this)
        }.toByteArray()
        val data=android.util.Base64.encodeToString(image,android.util.Base64.NO_WRAP)
        fixture(LiveShop.MAGNIT,{page("<p>Покажите QR-код кассиру</p><img src='data:image/png;base64,$data'>")},
            url="https://my.magnit.ru/qr"){reader,web->
            val result=reader.read(web) as LiveReply.Code
            assertEquals("fixture-magnit-primary",scan(result))
        }
    }

    @Test fun x5RejectsSquarePngThatIsNotQr() {
        val bitmap=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        val bytes=ByteArrayOutputStream().apply{bitmap.compress(Bitmap.CompressFormat.PNG,100,this)}.toByteArray()
        bitmap.recycle()
        val synthetic=org.json.JSONObject().put("state","ready")
            .put("png",android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP))
        assertEquals(LiveReply.Issue.UNKNOWN,LiveReader.decode(LiveShop.X5,synthetic))
    }

    @Test fun dixyScansExactSignedValueAndZeroBalance() {
        val payload=org.json.JSONObject().put("id","001122334455")
            .put("t",System.currentTimeMillis()/1000).put("h","0123456789abcdef").toString()
        val paths=CopyOnWriteArrayList<String>()
        fixture(LiveShop.DIXY,{path->
            paths+=path
            if(path=="/ajax/ajax.php")json(org.json.JSONObject().put("success",true)
                .put("template",org.json.JSONObject().put("QR",payload).put("card","001122334455").put("balance",0)).toString())
            else page()
        }){reader,web->
            val result=reader.read(web) as LiveReply.Code
            assertEquals(payload,scanGeneratedQr(result))
            assertEquals("0",result.points)
            assertTrue(result.displayMs in 1000L..45000L)
        }
        assertEquals(1,paths.count{it=="/ajax/ajax.php"})
    }

    @Test fun dixyTimestampVariantsKeepExactQrAndQuietZone() {
        val now=System.currentTimeMillis()/1000
        for(offset in 0L..11L) {
            val payload=JSONObject().put("id","001122334455").put("t",now-offset)
                .put("h","0123456789abcdef").toString()
            val reply=LiveReader.decode(LiveShop.DIXY,JSONObject().put("state","ready")
                .put("payload",payload).put("validMs",30_000).put("balance",0)) as LiveReply.Code
            assertEquals(payload,scanGeneratedQr(reply))
            assertEquals("0",reply.points)
        }
    }

    @Test fun lentaUsesPdf417NotQrAndServerLifetime() {
        val payload="P001122334455;SYNTHETIC-017"
        val calls=CopyOnWriteArrayList<String>()
        fixture(LiveShop.LENTA,{path->
            calls+=path
            when(path){
                "/api-gateway/v1/users/bonuscards"->json("""{"timeInterval":17,"cards":[{"cardStatus":"active","cardCode":"$payload"}]}""")
                "/api-gateway/v1/users/loyalty/profile"->json("""{"bonus":{"points":12.5}}""")
                else->page()
            }
        }){reader,web->
            val result=reader.read(web) as LiveReply.Code
            assertEquals("12,5",result.points)
            assertEquals(17000L,result.displayMs)
            assertEquals(payload,scan(result))
            val b=result.bitmap
            assertTrue(b.width>b.height)
            // Confirm format with quiet zone; never turn the retailer's PDF417 into QR.
            val margin=32;val w=b.width+margin*2;val h=b.height+margin*2
            val padded=IntArray(w*h){-1}
            b.getPixels(padded,w*margin+margin,w,0,0,b.width,b.height)
            val decoded=MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w,h,padded))))
            assertEquals(BarcodeFormat.PDF_417,decoded.barcodeFormat)
        }
        assertFalse(calls.any{it.contains("history")||it.contains("promotions")||it.contains("coupon")})
    }

    @Test fun x5DoesNotGuessBetweenTwoCards() {
        fixture(LiveShop.X5, { page("<a href='/lk/cards/001122334455'>A</a><a href='/lk/cards/001122334466'>B</a>") }) { reader, web ->
            assertEquals(LiveReply.Issue.CHOOSE, reader.read(web))
        }
    }
}
