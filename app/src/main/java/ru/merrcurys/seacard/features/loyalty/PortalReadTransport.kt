package ru.merrcurys.seacard.features.loyalty

import android.webkit.WebView
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import ru.merrcurys.seacard.domain.loyalty.api.*

/** Requests run only inside the user's current official Magnit origin. There is
 * no JavaScript bridge, no cookie access and no imported browser session.
 * The website's own session and its server's access checks remain authoritative. */
internal class PortalReadTransport(private val web:WebView):MagnitPortalReader {
    private suspend fun evaluate(script:String):String?=suspendCancellableCoroutine { continuation ->
        web.evaluateJavascript(script){ raw->
            if(continuation.isActive)continuation.resume(runCatching{JSONTokener(raw).nextValue() as? String}.getOrNull())
        }
    }
    override suspend fun read(op:ApiOperation):ApiResult=withContext(Dispatchers.Main.immediate){
        if(!MagnitPortalReadPolicy.operationAllowed(op)||!MagnitPortalReadPolicy.pageAllowed(web.url))
            return@withContext ApiResult.Failure(ApiFailure.NOT_CONFIGURED)
        val slot="__seacard_"+UUID.randomUUID().toString().replace("-","")
        val key=JSONObject.quote(slot)
        val path=JSONObject.quote(op.url.rawPath+(op.url.rawQuery?.let{"?"+it}.orEmpty()))
        val firstUrl=web.url
        try{
            web.evaluateJavascript("""(() => {
                if(location.origin!=="https://my.magnit.ru")return;
                const s={value:"pending",controller:new AbortController()};
                window[$key]=s;
                const publish=(v)=>{if(window[$key]===s)s.value=v};
                fetch($path,{method:"GET",credentials:"same-origin",redirect:"error",cache:"no-store",
                    headers:{Accept:"application/json"},signal:s.controller.signal}).then(async r=>{
                    const type=r.headers.get("content-type")||"";
                    if(!r.ok||!type.toLowerCase().startsWith("application/json")){
                       publish(JSON.stringify({status:r.status,type:type,body:""}));return;
                    }
                    const n=Number(r.headers.get("content-length")||"0");
                    if(n>524288){publish("size");return}
                    const body=await r.text();
                    publish(body.length>524288?"size":JSON.stringify({status:r.status,type:type,body:body}));
                }).catch(()=>publish("network"));
            })()""",null)
            withTimeoutOrNull(12_000) {
                repeat(50){
                    if(!MagnitPortalReadPolicy.pageAllowed(web.url)||web.url!=firstUrl)
                        return@withTimeoutOrNull ApiResult.Failure(ApiFailure.REJECTED)
                    val value=evaluate("window[$key]?.value || \"pending\"")
                    when{
                        value==null||value=="pending"->delay(200)
                        value=="network"->return@withTimeoutOrNull ApiResult.Failure(ApiFailure.NETWORK)
                        value=="size"->return@withTimeoutOrNull ApiResult.Failure(ApiFailure.INVALID_RESPONSE)
                        else->return@withTimeoutOrNull decode(value)
                    }
                }
                ApiResult.Failure(ApiFailure.NETWORK)
            }?:ApiResult.Failure(ApiFailure.NETWORK)
        }finally{
            runCatching{if(MagnitPortalReadPolicy.pageAllowed(web.url))web.evaluateJavascript("window[$key]?.controller?.abort(); delete window[$key]",null)}
        }
    }
    private fun decode(raw:String):ApiResult=runCatching{
        val value=JSONObject(raw);val status=value.getInt("status")
        when(status){
            401->ApiResult.Failure(ApiFailure.AUTH_REQUIRED,status)
            403->ApiResult.Failure(ApiFailure.FORBIDDEN,status)
            429->ApiResult.Failure(ApiFailure.RATE_LIMITED,status)
            in 200..299->if(value.getString("type").substringBefore(";").trim().equals("application/json",true))
                ApiResult.Success(status,value.getString("body")) else ApiResult.Failure(ApiFailure.INVALID_RESPONSE,status)
            else->ApiResult.Failure(ApiFailure.REJECTED,status)
        }
    }.getOrElse{ApiResult.Failure(ApiFailure.INVALID_RESPONSE)}
}
