package ru.merrcurys.seacard.features.loyalty

import android.os.SystemClock
import android.webkit.WebView
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener

/** Visible, explicitly labelled balance only. No private API call or hidden app state. */
internal object VisibleBonusReader {
    private const val COMMON="""
        const visible=e=>{
            const r=e.getBoundingClientRect();
            if(r.width<=0||r.height<=0||r.bottom<=0||r.right<=0||r.top>=innerHeight||r.left>=innerWidth)return false;
            for(let a=e;a;a=a.parentElement){const s=getComputedStyle(a);
              if(a.hidden||a.getAttribute("aria-hidden")==="true"||s.display==="none"||s.visibility!=="visible"||Number(s.opacity)<=0)return false;}
            return true;
        };
        const value=(e,label)=>{
            if(!visible(e))return null;
            const lines=e.innerText.split(/\r?\n/).map(x=>x.trim()).filter(Boolean);
            if(lines[0]!==label||lines.length<2)return null;
            const n=lines[1];
            return /^(?:[0-9]{1,14}|[0-9]{1,3}(?:[ \u00a0\u202f][0-9]{3}){1,4})(?:[,.][0-9]{1,8})?$/.test(n)?n:null;
        };
    """
    val x5Script="""(() => {
        if(location.origin!=="https://x5club.ru"||location.search||location.hash||
          !(/^\/lk(?:\/|\/home|\/cards|\/cards\/[0-9]{1,32}|\/loyalty|\/loyalty\/selectedFavoriteCategories)?$/.test(location.pathname)))return null;
        $COMMON
        const rows=Array.from(document.querySelectorAll('[role="button"][aria-label="Перейти к балансу"],button[aria-label="Перейти к балансу"]')).filter(visible);
        if(rows.length!==1)return null;
        const n=value(rows[0],"Баланс");return n===null?null:JSON.stringify({balance:n});
    })()"""
    val magnitScript="""(() => {
        if(location.origin!=="https://my.magnit.ru"||location.pathname!=="/today"||
            (location.search&&location.search!=="?src=pwa")||location.hash)return null;
        $COMMON
        const rows=Array.from(document.querySelectorAll('a[href]')).filter(e=>{
            try{const u=new URL(e.href,location.href);return visible(e)&&u.origin===location.origin&&u.pathname==="/profile/mplus"}catch{return false}
        });
        if(rows.length!==1)return null;
        const n=value(rows[0],"Бонусы");return n===null?null:JSON.stringify({balance:n});
    })()"""
    fun magnitPage(url:String?)=PortalReadContract.page(OfficialLoyalty.MAGNIT,url)==PortalReadPage.MAGNIT_BALANCE
    fun decode(raw:String):String?=PortalReadContract.balanceLabel(raw)

    suspend fun x5(web:WebView):PortalRead<String> = read(web,x5Script,X5PageReadPolicy::allows)
    suspend fun magnit(web:WebView):PortalRead<String> = read(web,magnitScript,::magnitPage)
    private suspend fun read(web:WebView,script:String,allowed:(String?)->Boolean):PortalRead<String> = withContext(Dispatchers.Main.immediate){
        val url=web.url
        if(!allowed(url))return@withContext PortalRead.Missing(PortalReadFailure.WRONG_PAGE)
        val result=withTimeoutOrNull(2500){suspendCancellableCoroutine<Pair<Boolean,String?>>{c->
            web.evaluateJavascript(script){r->if(c.isActive)c.resume(true to runCatching{JSONTokener(r).nextValue() as? String}.getOrNull())}
        }}?:return@withContext PortalRead.Missing(PortalReadFailure.TIMEOUT)
        if(web.url!=url||!allowed(web.url))return@withContext PortalRead.Missing(PortalReadFailure.PAGE_CHANGED)
        val raw=result.second?:return@withContext PortalRead.Missing(PortalReadFailure.NOT_VISIBLE)
        val value=decode(raw)?:return@withContext PortalRead.Missing(PortalReadFailure.INVALID_DATA)
        PortalRead.Observed(value,SystemClock.elapsedRealtime())
    }
}
