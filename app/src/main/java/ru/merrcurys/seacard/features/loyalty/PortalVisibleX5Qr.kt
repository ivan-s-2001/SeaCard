package ru.merrcurys.seacard.features.loyalty

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Base64
import android.webkit.WebView
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener

/** Only a visibly rendered, official loyalty QR image is supported. Never decode or recreate it. */
object X5VisibleQrPolicy {
    fun allows(url:String?)=PortalReadContract.page(OfficialLoyalty.X5,url) in setOf(PortalReadPage.X5_HOME,PortalReadPage.X5_CARD)
}
internal class VisibleQr(val bitmap:Bitmap,val observedAtElapsedMillis:Long) {
    val displayDeadlineElapsedMillis get()=observedAtElapsedMillis+PortalFreshness.QR_DISPLAY_WINDOW_MS
    fun visibleAt(nowElapsed:Long)=PortalFreshness.current(observedAtElapsedMillis,nowElapsed,PortalFreshness.QR_DISPLAY_WINDOW_MS)
    override fun toString()="VisibleQr([redacted])"
}
private const val QR_VISIBLE_COMMON="""
    const visible=e=>{
        const r=e.getBoundingClientRect();
        if(r.width<=0||r.height<=0||r.bottom<=0||r.right<=0||r.top>=innerHeight||r.left>=innerWidth)return false;
        for(let a=e;a;a=a.parentElement){const s=getComputedStyle(a);
          if(a.hidden||a.getAttribute("aria-hidden")==="true"||s.display==="none"||s.visibility!=="visible"||Number(s.opacity)<=0)return false;}
        return true;
    };
    const nearbyLabel=(img,pattern)=>{
        for(let a=img.parentElement,depth=0;a&&depth<5&&a!==document.body;a=a.parentElement,depth++){
            if(Array.from(a.querySelectorAll("h1,h2,h3,h4,p,span,div")).some(e=>
              visible(e)&&pattern.test(e.innerText.trim())))return true;
        }
        return false;
    };
    const picture=el=>{
        try{
            const c=document.createElement("canvas");c.width=el.naturalWidth;c.height=el.naturalHeight;
            c.getContext("2d").drawImage(el,0,0);return c.toDataURL("image/png");
        }catch{return null}
    };
"""
internal object PortalVisibleX5Qr {
    internal val source="""(() => {
        if(location.origin!=="https://x5club.ru"||location.search||location.hash||
            !/^\/lk(?:\/|\/home|\/cards(?:\/[0-9]{1,32})?)?$/.test(location.pathname))return null;
        $QR_VISIBLE_COMMON
        const rows=Array.from(document.images).filter(i=>{
            let u;try{u=new URL(i.currentSrc||i.src,location.href)}catch{return false}
            return u.origin===location.origin && u.pathname.startsWith("/qrcode/")&&
                i.complete&&i.naturalWidth>=64&&i.naturalWidth<=2048&&i.naturalHeight>=64&&i.naturalHeight<=2048&&
                Math.abs(i.naturalWidth-i.naturalHeight)<=i.naturalWidth/10&&visible(i)&&
                nearbyLabel(i,/^Отсканируйте\s+QR-код\s+на\s+кассе\.?$/);
        });
        if(rows.length!==1)return null;
        return picture(rows[0]);
    })()"""
    suspend fun read(web:WebView):PortalRead<VisibleQr> =readVisibleQr(web,source,X5VisibleQrPolicy::allows)
}

internal object PortalVisibleMagnitQr {
    fun allows(url:String?)=PortalReadContract.page(OfficialLoyalty.MAGNIT,url)==PortalReadPage.MAGNIT_CARD
    internal val source="""(() => {
        if(location.origin!=="https://my.magnit.ru"||location.pathname!=="/qr"||location.search||location.hash)return null;
        $QR_VISIBLE_COMMON
        const rows=Array.from(document.images).filter(i=>{
            const r=i.getBoundingClientRect();
            return (i.currentSrc||i.src).startsWith("data:image/png;base64,")&&i.complete&&
                i.naturalWidth===640&&i.naturalHeight===640&&r.width>100&&r.height>100&&visible(i)&&
                nearbyLabel(i,/^Покажите\s+QR-код\s+кассиру\.?$/);
        });
        if(rows.length!==1)return null;
        return picture(rows[0]);
    })()"""
    suspend fun read(web:WebView):PortalRead<VisibleQr> =readVisibleQr(web,source,::allows)
}

private suspend fun readVisibleQr(web:WebView,source:String,allows:(String?)->Boolean):PortalRead<VisibleQr> =withContext(Dispatchers.Main.immediate){
    if(!allows(web.url))return@withContext PortalRead.Missing(PortalReadFailure.WRONG_PAGE)
    val initial=web.url
    val result=withTimeoutOrNull(4000){
        suspendCancellableCoroutine<Pair<Boolean,String?>>{c->
            web.evaluateJavascript(source){r->
                if(c.isActive)c.resume(true to runCatching{JSONTokener(r).nextValue() as? String}.getOrNull())
            }
        }
    }?:return@withContext PortalRead.Missing(PortalReadFailure.TIMEOUT)
    if(!allows(web.url)||web.url!=initial)return@withContext PortalRead.Missing(PortalReadFailure.PAGE_CHANGED)
    val raw=result.second?:return@withContext PortalRead.Missing(PortalReadFailure.NOT_VISIBLE)
    if(!raw.startsWith("data:image/png;base64,")||raw.length>1_600_000)
        return@withContext PortalRead.Missing(PortalReadFailure.INVALID_DATA)
    val bitmap=withContext(Dispatchers.Default){
        runCatching{
            val bytes=Base64.decode(raw.substringAfter(','),Base64.DEFAULT)
            val b=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,b)
            require(b.outWidth in 64..2048&&b.outHeight in 64..2048)
            require(kotlin.math.abs(b.outWidth-b.outHeight)<=b.outWidth/10)
            BitmapFactory.decodeByteArray(bytes,0,bytes.size)
        }.getOrNull()
    }?:return@withContext PortalRead.Missing(PortalReadFailure.INVALID_DATA)
    if(!allows(web.url)||web.url!=initial){bitmap.recycle();return@withContext PortalRead.Missing(PortalReadFailure.PAGE_CHANGED)}
    val observed=SystemClock.elapsedRealtime()
    PortalRead.Observed(VisibleQr(bitmap,observed),observed)
}
