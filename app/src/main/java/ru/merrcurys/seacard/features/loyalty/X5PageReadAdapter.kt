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
        val cap=linkedSetOf<LoyaltyCapability>()
        val balance=value.optString("balance").takeIf{it.matches(Regex("-?[0-9]{1,14}(\\.[0-9]{1,8})?"))}
            ?.let{BigDecimal(it).stripTrailingZeros().toPlainString().replace('.',',')}
        if(balance!=null)cap+=LoyaltyCapability.BALANCE
        val cards=value.optJSONArray("cards")
        val mappedCards=if(cards!=null){
            require(cards.length()<=100)
            (0 until cards.length()).map{i->
                val row=cards.getJSONObject(i)
                val label=row.getString("name");val tail=row.getString("last4")
                require(label.length in 1..160&&tail.matches(Regex("[0-9]{4}")))
                LoyaltyCardSummary("x5-card-"+i,label,"•••• "+tail)
            }.also{cap+=LoyaltyCapability.CARDS_LIST}
        }else emptyList()
        val categories=value.optJSONArray("categories")
        val mappedCategories=if(categories!=null){
            require(categories.length()<=500)
            (0 until categories.length()).map{i->
                val row=categories.getJSONObject(i);val chain=row.getString("chain")
                val name=row.getString("name")
                require(chain in setOf("Пятёрочка","Перекрёсток")&&name.length in 1..240)
                CashbackCategory("x5-category-"+i,chain+" · "+name,"",true)
            }.also{cap+=LoyaltyCapability.CATEGORIES}
        }else emptyList()
        if(cap.isEmpty())return null
        LoyaltyAccount(LoyaltyProvider.X5,LoyaltyConnection.CONNECTED,cap,balance,mappedCategories,
            fetchedAtMillis=now,linkedCards=mappedCards)
    }.getOrNull()
}

/**
 * Read only the explicitly known display keys already loaded by the current
 * official route. Full raw loader state, cookies, tokens, phone and card number
 * never leave the page. Unrecognized page/version fails closed.
 */
internal class X5PageReadAdapter(private val web:WebView):LoyaltyAdapter {
    override val provider=LoyaltyProvider.X5
    private val source="""(() => {
        if(location.origin!=="https://x5club.ru"||!/^\/lk(?:\/|$)/.test(location.pathname))return null;
        const state=window.__reactRouterDataRouter?.state;
        if(!state||state.location?.pathname!==location.pathname||!state.loaderData)return null;
        const out={};
        const ids=["routes/_auth.lk","routes/_auth.lk.cards","routes/_auth.lk.cards._index",
            "routes/_auth.lk.cards.${'$'}cardNo","routes/_auth.lk.loyalty","routes/_auth.lk.loyalty.selectedFavoriteCategories"];
        const text=(x,max)=>typeof x==="string"&&x.length>0&&x.length<=max&&!/[\x00-\x1f]/.test(x)?x:null;
        for(const id of ids){
            const d=state.loaderData[id];if(!d||typeof d!=="object")continue;
            const b=d.balanceResponse;
            if(b&&b.error!==true&&b.data&&typeof b.data.balance!=="undefined"){
                const v=String(b.data.balance);if(/^-?[0-9]{1,14}(\.[0-9]{1,8})?$/.test(v))out.balance=v;
            }
            const c=d.cardsResponse;
            if(c&&c.status===200&&Array.isArray(c.data)&&c.data.length<=100){
                out.cards=c.data.flatMap(x=>{
                    const n=String(x.cardNo??""),label=text(x.cardName,160);
                    return /^[0-9]{6,32}$/.test(n)&&label?[{name:label,last4:n.slice(-4)}]:[];
                });
            }
            const cat=d.selectedCategoriesResponse;
            if(cat&&cat.data){
                const rows=[];
                for(const [code,label] of [["D","Пятёрочка"],["S","Перекрёсток"]]){
                    const g=cat.data[code];if(!g||!Array.isArray(g.category)||g.category.length>250)continue;
                    for(const item of g.category){const n=text(item.name,240);if(n)rows.push({chain:label,name:n})}
                }
                if(rows.length)out.categories=rows;
            }
        }
        return Object.keys(out).length?JSON.stringify(out):null;
    })()"""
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
        if(raw==null||raw.length>100_000||web.url!=url)return@withContext LoyaltyAccount(provider,LoyaltyConnection.UNAVAILABLE)
        X5PageSnapshotCodec.decode(raw,System.currentTimeMillis())?:LoyaltyAccount(provider,LoyaltyConnection.UNAVAILABLE)
    }
    // A native X5 image is rendered separately, from the official visible QR only.
    override suspend fun checkoutCode():CheckoutCode?=null
}
