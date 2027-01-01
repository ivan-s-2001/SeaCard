package ru.merrcurys.seacard.features.loyalty

import android.webkit.WebView
import java.net.URI
import java.math.BigDecimal
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener

/** Visible, explicitly labelled balance only. No private API call or hidden app state. */
internal object VisibleBonusReader {
    private const val COMMON="""
        const visible=e=>{
            const r=e.getBoundingClientRect(),s=getComputedStyle(e);
            return r.width>0&&r.height>0&&s.display!=="none"&&s.visibility==="visible";
        };
        const value=(e,label)=>{
            if(!visible(e))return null;
            const lines=e.innerText.split(/\r?\n/).map(x=>x.trim()).filter(Boolean);
            if(lines[0]!==label||lines.length<2)return null;
            const n=lines[1].replace(/[ \u00a0\u202f]/g,"").replace(",",".");
            return /^[0-9]{1,14}(\.[0-9]{1,8})?$/.test(n)?n:null;
        };
    """
    val x5Script="""(() => {
        if(location.origin!=="https://x5club.ru"||!/^\/lk(?:\/|$)/.test(location.pathname))return null;
        $COMMON
        const rows=Array.from(document.querySelectorAll('[role="button"][aria-label="Перейти к балансу"],button[aria-label="Перейти к балансу"]')).map(e=>value(e,"Баланс")).filter(x=>x!==null);
        return rows.length===1?JSON.stringify({balance:rows[0]}):null;
    })()"""
    val magnitScript="""(() => {
        if(location.origin!=="https://my.magnit.ru"||location.pathname!=="/today")return null;
        $COMMON
        const rows=Array.from(document.querySelectorAll('a[href]')).filter(e=>{
            try{const u=new URL(e.href,location.href);return u.origin===location.origin&&u.pathname==="/profile/mplus"}catch{return false}
        }).map(e=>value(e,"Бонусы")).filter(x=>x!==null);
        return rows.length===1?JSON.stringify({balance:rows[0]}):null;
    })()"""
    fun magnitPage(url:String?):Boolean{
        val u=runCatching{URI(url?:return false)}.getOrNull()?:return false
        return OfficialPortal.allows(OfficialLoyalty.MAGNIT,url!!)&&u.host=="my.magnit.ru"&&u.path=="/today"
    }
    fun decode(raw:String):String?=runCatching{
        val n=JSONObject(raw).optString("balance")
        require(n.matches(Regex("[0-9]{1,14}(\\.[0-9]{1,8})?")))
        BigDecimal(n).stripTrailingZeros().toPlainString().replace('.',',')
    }.getOrNull()
    suspend fun magnit(web:WebView):String?=withContext(Dispatchers.Main.immediate){
        val url=web.url
        if(!magnitPage(url))return@withContext null
        val raw=withTimeoutOrNull(2500){suspendCancellableCoroutine<String?>{c->
            web.evaluateJavascript(magnitScript){r->if(c.isActive)c.resume(runCatching{JSONTokener(r).nextValue() as? String}.getOrNull())}
        }}
        if(raw==null||raw.length>256||web.url!=url)return@withContext null
        decode(raw)
    }
}
