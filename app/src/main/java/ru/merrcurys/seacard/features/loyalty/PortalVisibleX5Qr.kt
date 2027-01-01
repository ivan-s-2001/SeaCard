package ru.merrcurys.seacard.features.loyalty

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.webkit.WebView
import java.net.URI
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener

/** The only supported source is the visibly rendered, official same-origin QR image.
 * It remains an image, not a decoded secret or an invented QR payload. */
object X5VisibleQrPolicy {
    fun allows(url:String?):Boolean {
        if(url==null||!OfficialPortal.allows(OfficialLoyalty.X5,url))return false
        val u=runCatching{URI(url)}.getOrNull()?:return false
        return u.host=="x5club.ru"&&(u.path=="/lk/cards"||u.path.startsWith("/lk/cards/"))
    }
}
internal data class VisibleQr(val bitmap:Bitmap,val expiresAtMillis:Long)
internal object PortalVisibleX5Qr {
    private val source="""(() => {
        if(location.origin!=="https://x5club.ru" || !/^\/lk\/cards(?:\/|$)/.test(location.pathname))return null;
        if(!/Отсканируйте\s+QR-код\s+на\s+кассе/.test(document.body.innerText))return null;
        const rows=Array.from(document.images).filter(i=>{
            const r=i.getBoundingClientRect(),s=getComputedStyle(i);
            let u;try{u=new URL(i.currentSrc||i.src,location.href)}catch{return false}
            return u.origin===location.origin && u.pathname.startsWith("/qrcode/")&&
                i.complete&&i.naturalWidth>=64&&i.naturalWidth<=2048&&i.naturalHeight>=64&&i.naturalHeight<=2048&&
                r.width>0&&r.height>0&&r.bottom>0&&r.right>0&&r.top<innerHeight&&r.left<innerWidth&&
                s.display!=="none"&&s.visibility==="visible";
        });
        if(rows.length!==1)return null;
        const el=rows[0];
        try{
            const c=document.createElement("canvas");c.width=el.naturalWidth;c.height=el.naturalHeight;
            c.getContext("2d").drawImage(el,0,0);return c.toDataURL("image/png");
        }catch{return null}
    })()"""
    suspend fun read(web:WebView):VisibleQr?=readVisibleQr(web,source,X5VisibleQrPolicy::allows)
}

internal object PortalVisibleMagnitQr {
    fun allows(url:String?):Boolean{
        if(url==null||!OfficialPortal.allows(OfficialLoyalty.MAGNIT,url))return false
        val u=runCatching{URI(url)}.getOrNull()?:return false
        return u.host=="my.magnit.ru"&&u.path=="/qr"
    }
    private val source="""(() => {
        if(location.origin!=="https://my.magnit.ru"||location.pathname!=="/qr")return null;
        if(!document.body.innerText.includes("Покажите QR-код кассиру"))return null;
        const rows=Array.from(document.images).filter(i=>{
            const r=i.getBoundingClientRect(),s=getComputedStyle(i);
            return (i.currentSrc||i.src).startsWith("data:image/png;base64,")&&i.complete&&
                i.naturalWidth===640&&i.naturalHeight===640&&r.width>100&&r.height>100&&
                r.bottom>0&&r.right>0&&r.top<innerHeight&&r.left<innerWidth&&s.display!=="none"&&s.visibility==="visible";
        });
        if(rows.length!==1)return null;
        try{
            const c=document.createElement("canvas");c.width=640;c.height=640;
            c.getContext("2d").drawImage(rows[0],0,0);return c.toDataURL("image/png");
        }catch{return null}
    })()"""
    suspend fun read(web:WebView):VisibleQr?=readVisibleQr(web,source,::allows)
}

private suspend fun readVisibleQr(web:WebView,source:String,allows:(String?)->Boolean):VisibleQr?=withContext(Dispatchers.Main.immediate){

        if(!allows(web.url))return@withContext null
        val initial=web.url;val issued=System.currentTimeMillis()
        val raw=withTimeoutOrNull(4000){
            suspendCancellableCoroutine<String?>{c->
                web.evaluateJavascript(source){r->
                    if(c.isActive)c.resume(runCatching{JSONTokener(r).nextValue() as? String}.getOrNull())
                }
            }
        }?:return@withContext null
        if(!raw.startsWith("data:image/png;base64,")||raw.length>1_600_000)return@withContext null
        val bitmap=withContext(Dispatchers.Default){
            runCatching{
                val bytes=Base64.decode(raw.substringAfter(','),Base64.DEFAULT)
                val b=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,b)
                require(b.outWidth in 64..2048&&b.outHeight in 64..2048)
                require(kotlin.math.abs(b.outWidth-b.outHeight)<=b.outWidth/10)
                BitmapFactory.decodeByteArray(bytes,0,bytes.size)
            }.getOrNull()
        }?:return@withContext null
        if(!allows(web.url)||web.url!=initial)return@withContext null
        VisibleQr(bitmap,issued+20_000)
    }
