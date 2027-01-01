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
import ru.merrcurys.seacard.domain.loyalty.*

object X5PageReadPolicy {
    fun allows(url:String?):Boolean {
        if(url==null||!OfficialPortal.allows(OfficialLoyalty.X5,url))return false
        val u=runCatching{URI(url)}.getOrNull()?:return false
        if(u.host!="x5club.ru")return false
        return u.path in setOf("/lk","/lk/","/lk/cards","/lk/loyalty","/lk/loyalty/selectedFavoriteCategories")||
            Regex("/lk/cards/[0-9]{6,32}").matches(u.path)
    }
}

/** Only an already hydrated official route may supply these display fields. */
object X5PageSnapshotCodec {
    fun decode(raw:String,now:Long):LoyaltyAccount?=runCatching{
        val value=JSONObject(raw)
        val balance=value.optString("balance").takeIf{it.matches(Regex("-?[0-9]{1,14}(\\.[0-9]{1,8})?"))}
            ?.let{BigDecimal(it).stripTrailingZeros().toPlainString().replace('.',',')}?:return null
        LoyaltyAccount(LoyaltyProvider.X5,LoyaltyConnection.CONNECTED,setOf(LoyaltyCapability.BALANCE),balance,fetchedAtMillis=now)
    }.getOrNull()
}

/**
 * Read only the visible balance control in the current official page.
 * Full raw page state, cookies, tokens, phone and card number
 * never leave the page. Unrecognized page/version fails closed.
 */
internal class X5PageReadAdapter(private val web:WebView):LoyaltyAdapter {
    override val provider=LoyaltyProvider.X5
    private val source=VisibleBonusReader.x5Script
    override suspend fun account():LoyaltyAccount=withContext(Dispatchers.Main.immediate){
        val url=web.url
        if(!X5PageReadPolicy.allows(url))return@withContext LoyaltyAccount(provider,LoyaltyConnection.UNAVAILABLE)
        val raw=withTimeoutOrNull(4000){
            suspendCancellableCoroutine<String?>{c->
                web.evaluateJavascript(source){r->
                    if(c.isActive)c.resume(runCatching{JSONTokener(r).nextValue() as? String}.getOrNull())
                }
            }
        }
        if(raw==null||raw.length>256||web.url!=url)return@withContext LoyaltyAccount(provider,LoyaltyConnection.UNAVAILABLE)
        X5PageSnapshotCodec.decode(raw,System.currentTimeMillis())?:LoyaltyAccount(provider,LoyaltyConnection.UNAVAILABLE)
    }
    // A native X5 image is rendered separately, from the official visible QR only.
    override suspend fun checkoutCode():CheckoutCode?=null
}
