package ru.merrcurys.seacard.domain.loyalty.api

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.merrcurys.seacard.domain.loyalty.*

/** A first-party site session may execute only these already observed read routes.
 * No token, secret, credential or mutable request is exposed to this adapter. */
object MagnitPortalReadPolicy {
    private val fixed=listOf(MagnitApi.balance,MagnitApi.categories,MagnitApi.coupons,MagnitApi.offers,MagnitApi.cards,MagnitApi.checkout)
    fun pageAllowed(url:String?):Boolean {
        val u=runCatching{URI(url?:return false)}.getOrNull()?:return false
        return u.scheme=="https"&&u.host=="my.magnit.ru"&&u.userInfo==null&&u.port in listOf(-1,443)&&
            (u.path=="/"||u.path=="/qr"||u.path=="/today"||u.path=="/profile"||u.path.startsWith("/profile/"))
    }
    fun operationAllowed(op:ApiOperation):Boolean{
        if(op.method!=HttpVerb.GET||op.url.scheme!="https"||op.url.host!="my.magnit.ru"||
            op.url.userInfo!=null||op.url.port !in listOf(-1,443)||op.url.fragment!=null)return false
        if(fixed.any{it.name==op.name&&it.url==op.url})return true
        if(op.name!=MagnitApi.transactions.name||op.url.path!=MagnitApi.transactions.url.path)return false
        return runCatching{
            val parts=(op.url.rawQuery?:return false).split("&")
            if(parts.size!=2)return false
            val values=parts.associate{part->
                val kv=part.split("=",limit=2);require(kv.size==2)
                kv[0] to URLDecoder.decode(kv[1],StandardCharsets.UTF_8.name())
            }
            if(values.keys!=setOf("page","deviceDate"))return false
            val page=values.getValue("page").toInt()
            MagnitApi.transactionsPage(page,values.getValue("deviceDate")).url==op.url
        }.getOrDefault(false)
    }
}
fun interface MagnitPortalReader { suspend fun read(op:ApiOperation):ApiResult }

/** Read-only, user-invoked mirror of an authenticated official page. A failed
 * session check never creates a connected account. Only the server issues QR data.
 */
class MagnitPortalReadAdapter(
    private val reader:MagnitPortalReader,
    private val clock:()->Long=System::currentTimeMillis
):LoyaltyAdapter,LoyaltyHistoryActions {
    override val provider=LoyaltyProvider.MAGNIT
    private val lock=Mutex()
    private var active=false
    private var cardAvailable=false
    private var nextPage:Int?=null
    private fun date()=java.time.OffsetDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX"))
    private fun blocked(result:ApiResult):Boolean=result is ApiResult.Failure&&result.kind in
        setOf(ApiFailure.AUTH_REQUIRED,ApiFailure.FORBIDDEN,ApiFailure.RATE_LIMITED)
    private fun authState(result:ApiResult)=if(result is ApiResult.Failure&&result.kind==ApiFailure.AUTH_REQUIRED)LoyaltyConnection.SIGNED_OUT else LoyaltyConnection.UNAVAILABLE

    override suspend fun account():LoyaltyAccount=lock.withLock{
        active=false;cardAvailable=false;nextPage=null
        val now=clock()
        val first=reader.read(MagnitApi.balance)
        val balance=(first as? ApiResult.Success)?.let{MagnitBalanceCodec.decode(it.body)}
            ?:return@withLock LoyaltyAccount(provider,authState(first))
        val capabilities=linkedSetOf(LoyaltyCapability.BALANCE)
        var categories=emptyList<CashbackCategory>();var limit:Int?=null
        var coupons=emptyList<LoyaltyCoupon>();var offers=emptyList<LoyaltyOffer>()
        var cards=emptyList<LoyaltyCardSummary>();var operations=emptyList<LoyaltyOperation>()
        var stop:ApiResult?=null
        suspend fun get(op:ApiOperation):String?{
            if(stop!=null)return null
            val result=reader.read(op)
            if(blocked(result))stop=result
            return (result as? ApiResult.Success)?.body
        }
        get(MagnitApi.categories)?.let{raw->MagnitCategoryCodec.decode(raw,now)?.let{snapshot->
            categories=snapshot.items.map{CashbackCategory(it.id,it.title,it.value,it.selected)};limit=snapshot.limit
            capabilities+=LoyaltyCapability.CATEGORIES
        }}
        get(MagnitApi.coupons)?.let{raw->MagnitCouponCodec.decode(raw,now)?.let{
            coupons=it.items.map{item->item.coupon};capabilities+=LoyaltyCapability.COUPONS
        }}
        get(MagnitApi.offers)?.let{raw->MagnitOfferCodec.decode(raw)?.let{offers=it;capabilities+=LoyaltyCapability.OFFERS}}
        get(MagnitApi.cards)?.let{raw->MagnitCardListCodec.decode(raw)?.let{
            cards=it;capabilities+=LoyaltyCapability.CARDS_LIST
            if(it.isNotEmpty()){cardAvailable=true;capabilities+=LoyaltyCapability.CARD}
        }}
        get(MagnitApi.transactionsPage(1,date()))?.let{raw->MagnitOperationsCodec.decode(raw,1)?.let{
            operations=it.items;nextPage=it.nextPage;capabilities+=LoyaltyCapability.HISTORY
        }}
        if((stop as? ApiResult.Failure)?.kind==ApiFailure.AUTH_REQUIRED){
            cardAvailable=false;nextPage=null;return@withLock LoyaltyAccount(provider,LoyaltyConnection.SIGNED_OUT)
        }
        active=stop==null
        if(!active){cardAvailable=false;nextPage=null;capabilities.remove(LoyaltyCapability.CARD)}
        LoyaltyAccount(provider,LoyaltyConnection.CONNECTED,capabilities,MagnitBalanceCodec.label(balance),categories,offers,
            fetchedAtMillis=now,coupons=coupons,categoryLimit=limit,linkedCards=cards,operations=operations,historyHasMore=nextPage!=null)
    }

    override suspend fun checkoutCode():CheckoutCode?=lock.withLock{
        if(!active||!cardAvailable)return@withLock null
        val issued=clock()
        val result=reader.read(MagnitApi.checkout)
        if(blocked(result)){active=false;cardAvailable=false;nextPage=null}
        (result as? ApiResult.Success)?.let{MagnitCheckoutCodec.decode(it.body,issued)}
    }
    override suspend fun loadNextHistoryPage():LoyaltyHistoryPage?=lock.withLock{
        if(!active)return@withLock null
        val page=nextPage?:return@withLock null
        val response=reader.read(MagnitApi.transactionsPage(page,date()))
        if(blocked(response)){active=false;cardAvailable=false;nextPage=null}
        (response as? ApiResult.Success)?.let{MagnitOperationsCodec.decode(it.body,page)}?.also{nextPage=it.nextPage}
    }
}
