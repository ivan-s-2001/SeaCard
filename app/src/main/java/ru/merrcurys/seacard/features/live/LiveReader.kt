package ru.merrcurys.seacard.features.live

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.webkit.WebView
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.coroutines.resume

internal sealed interface LiveReply {
    class Code(val bitmap: Bitmap, val points: String?, val displayMs:Long=LivePolicy.REFRESH_MS) : LiveReply
    data class MagnitRoute(val points:String?) : LiveReply
    enum class Issue : LiveReply { LOGIN, CHOOSE, BLOCKED, UNKNOWN, CHANGED, NETWORK }
}

/** Sends only a fixed reader and a sequence number to the foreground store document.
 * No JavaScript interface, cookie access or WebView navigation supplied by the caller. */
internal class LiveReader(private val shop: LiveShop, private val script: String) {
    private var sequence = 0L

    suspend fun read(web: WebView): LiveReply {
        val page = web.url
        if (!shop.checkout(page)) return LiveReply.Issue.LOGIN
        val ticket = ++sequence
        val provider = shop.name
        fun js(action: String) = "$script\n('$provider','$action',$ticket)"
        var consumed = false
        try {
            return withTimeoutOrNull(12_000) {
                var reply = web.evaluate(js("start"))
                while (reply?.optString("state") == "waiting") {
                    delay(140)
                    if (web.url != page) return@withTimeoutOrNull LiveReply.Issue.CHANGED
                    reply = web.evaluate(js("take"))
                }
                consumed = true
                if (web.url != page) return@withTimeoutOrNull LiveReply.Issue.CHANGED
                val result = withContext(Dispatchers.Default) { decode(shop, reply) }
                if (web.url == page) result else LiveReply.Issue.CHANGED
            } ?: LiveReply.Issue.NETWORK
        } finally {
            if (!consumed && web.url == page) web.evaluateJavascript(js("cancel"), null)
        }
    }

    private suspend fun WebView.evaluate(source: String): JSONObject? =
        suspendCancellableCoroutine { continuation ->
            evaluateJavascript(source) { raw ->
                if (continuation.isActive) {
                    continuation.resume(raw?.takeIf { it.length <= LivePolicy.MAX_REPLY }
                        ?.let { runCatching { JSONObject(it) }.getOrNull() })
                }
            }
        }

    companion object {
        internal fun decode(shop: LiveShop, reply: JSONObject?): LiveReply {
            when (reply?.optString("state")) {
                "magnit-qr" -> return if(shop==LiveShop.MAGNIT) LiveReply.MagnitRoute(LivePolicy.balance(reply.opt("balance"))) else LiveReply.Issue.UNKNOWN
                "page" -> return LiveReply.Issue.CHANGED
                "login" -> return LiveReply.Issue.LOGIN
                "choose" -> return LiveReply.Issue.CHOOSE
                "blocked" -> return LiveReply.Issue.BLOCKED
                "error" -> return LiveReply.Issue.NETWORK
                "ready" -> Unit
                else -> return LiveReply.Issue.UNKNOWN
            }
            val displayMs=when(shop){
                LiveShop.DIXY,LiveShop.LENTA -> LivePolicy.validDisplayMs(reply.opt("validMs"))
                    ?:return LiveReply.Issue.UNKNOWN
                else -> LivePolicy.REFRESH_MS
            }
            val bitmap=runCatching {
                when(shop){
                    LiveShop.X5 -> png(reply.getString("png"))
                    LiveShop.MAGNIT -> if(reply.has("png")) png(reply.getString("png")) else qr(LivePolicy.magnitPayload(reply.opt("identifier") as? String,
                        reply.opt("temporary") as? String)?:return LiveReply.Issue.UNKNOWN)
                    LiveShop.DIXY -> {
                        val payload=(reply.opt("payload") as? String)?:return LiveReply.Issue.UNKNOWN
                        require(payload.length<=300)
                        val signed=JSONObject(payload)
                        require(signed.optString("id").matches(Regex("[0-9]{10,24}"))&&
                            signed.optString("h").matches(Regex("[0-9a-fA-F]{16,128}")))
                        val issued=signed.opt("t") as? Number?:return LiveReply.Issue.UNKNOWN
                        val age=System.currentTimeMillis()-issued.toLong()*1000L
                        require(age in -10_000L until 45_000L)
                        qr(payload)
                    }
                    LiveShop.LENTA -> {
                        val payload=LivePolicy.lentaPayload(reply.opt("payload") as? String)?:return LiveReply.Issue.UNKNOWN
                        // PDF417, exactly the retailer-issued string, not an invented QR.
                        val matrix=com.google.zxing.pdf417.PDF417Writer().encode(payload,BarcodeFormat.PDF_417,
                            1000,240,mapOf(EncodeHintType.MARGIN to 8,EncodeHintType.CHARACTER_SET to "US-ASCII"))
                        matrixBitmap(matrix)
                    }
                }
            }.getOrNull()?:return LiveReply.Issue.UNKNOWN
            return LiveReply.Code(bitmap,LivePolicy.balance(reply.opt("balance")),displayMs)
        }

        private fun qr(value:String):Bitmap {
            val matrix=QRCodeWriter().encode(value,BarcodeFormat.QR_CODE,768,768,
                mapOf(EncodeHintType.MARGIN to 4,EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.Q))
            return matrixBitmap(matrix)
        }

        private fun matrixBitmap(matrix:com.google.zxing.common.BitMatrix):Bitmap {
            val pixels=IntArray(matrix.width*matrix.height){i->if(matrix[i%matrix.width,i/matrix.width])0xff000000.toInt() else -1}
            return Bitmap.createBitmap(pixels,matrix.width,matrix.height,Bitmap.Config.ARGB_8888)
        }

        private fun png(base64: String): Bitmap {
            require(base64.length in 100..LivePolicy.MAX_REPLY)
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            require(bounds.outMimeType == "image/png" && bounds.outWidth in 64..2048 &&
                bounds.outWidth == bounds.outHeight)
            val bitmap=requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            // A successful HTTP/PNG response can still contain a placeholder instead of a QR.
            // Verify that the exact returned image is scannable; never save the decoded payload.
            try {
                val margin=32
                val width=bitmap.width+2*margin
                val height=bitmap.height+2*margin
                val pixels=IntArray(width*height){-1}
                bitmap.getPixels(pixels,margin*width+margin,width,0,0,bitmap.width,bitmap.height)
                val result=QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width,height,pixels))),
                    mapOf(DecodeHintType.TRY_HARDER to true))
                require(result.text.isNotBlank())
                return bitmap
            } catch(e:Exception) {
                bitmap.recycle()
                throw e
            }
        }
    }
}
