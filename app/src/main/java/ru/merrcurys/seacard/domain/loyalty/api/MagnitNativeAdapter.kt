package ru.merrcurys.seacard.domain.loyalty.api

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.merrcurys.seacard.domain.loyalty.*

/** Only permissions granted to a registered independent client are enabled.
 * Public route evidence does not grant authorization. No dynamic code seeds are used. */
class MagnitNativeAdapter(
    private val api:MagnitDirectApi,
    private val granted:Set<LoyaltyCapability>,
    private val grantedCategoryWrite:Boolean=false,
    private val clock:()->Long=System::currentTimeMillis
):LoyaltyAdapter,LoyaltyCategoryActions,LoyaltyHistoryActions {
    override val provider=LoyaltyProvider.MAGNIT
    override val supportsCategorySelection get()=grantedCategoryWrite&&LoyaltyCapability.CATEGORIES in granted
    private var categorySnapshot:MagnitCategorySnapshot?=null
    private val mutationLock=Mutex()
    private var active=false
    private var nextPage:Int?=null
    private var activeCode:CheckoutCode?=null
    private fun deviceDate()=java.time.OffsetDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX"))
    override suspend fun account():LoyaltyAccount=mutationLock.withLock {
        categorySnapshot=null;active=false;activeCode=null;nextPage=null
        val capabilities=linkedSetOf<LoyaltyCapability>()
        val errors=mutableListOf<ApiResult.Failure>()
        var balance:String?=null
        var categories=emptyList<CashbackCategory>()
        var categoryLimit:Int?=null
        var coupons=emptyList<LoyaltyCoupon>()
        var offers=emptyList<LoyaltyOffer>()
        var cards=emptyList<LoyaltyCardSummary>()
        var operations=emptyList<LoyaltyOperation>()
        val now=clock()
        fun result(raw:ApiResult):String?=when(raw){
            is ApiResult.Success->raw.body
            is ApiResult.Failure->{errors.add(raw);null}
        }
        // Only invoke endpoints for explicitly granted accessible sections.
        if(LoyaltyCapability.BALANCE in granted){
            val raw=result(api.balance())
            if(raw!=null) {
                val parsed=MagnitBalanceCodec.decode(raw)
                if(parsed!=null){balance=MagnitBalanceCodec.label(parsed);capabilities.add(LoyaltyCapability.BALANCE)}
                else errors.add(ApiResult.Failure(ApiFailure.INVALID_RESPONSE))
            }
        }
        if(errors.none{it.kind==ApiFailure.AUTH_REQUIRED||it.kind==ApiFailure.RATE_LIMITED}&&LoyaltyCapability.CATEGORIES in granted){
            val (res,snapshot)=api.categories.fetch(now)
            result(res)
            if(snapshot!=null){
                categorySnapshot=snapshot;categoryLimit=snapshot.limit
                categories=snapshot.items.map{CashbackCategory(it.id,it.title,it.value,it.selected)}
                capabilities.add(LoyaltyCapability.CATEGORIES)
            }
        }
        if(errors.none{it.kind==ApiFailure.AUTH_REQUIRED||it.kind==ApiFailure.RATE_LIMITED}&&LoyaltyCapability.COUPONS in granted){
            val raw=result(api.coupons())
            if(raw!=null){val decoded=MagnitCouponCodec.decode(raw,now)
                if(decoded!=null){coupons=decoded.items.map{it.coupon};capabilities.add(LoyaltyCapability.COUPONS)}
                else errors.add(ApiResult.Failure(ApiFailure.INVALID_RESPONSE))}
        }
        if(errors.none{it.kind==ApiFailure.AUTH_REQUIRED||it.kind==ApiFailure.RATE_LIMITED}&&LoyaltyCapability.OFFERS in granted){
            val raw=result(api.offers())
            if(raw!=null){val decoded=MagnitOfferCodec.decode(raw)
                if(decoded!=null){offers=decoded;capabilities.add(LoyaltyCapability.OFFERS)}
                else errors.add(ApiResult.Failure(ApiFailure.INVALID_RESPONSE))}
        }
        if(errors.none{it.kind==ApiFailure.AUTH_REQUIRED||it.kind==ApiFailure.RATE_LIMITED}&&LoyaltyCapability.CARDS_LIST in granted){
            val raw=result(api.cards())
            if(raw!=null){val decoded=MagnitCardListCodec.decode(raw)
                if(decoded!=null){cards=decoded;capabilities.add(LoyaltyCapability.CARDS_LIST)}
                else errors.add(ApiResult.Failure(ApiFailure.INVALID_RESPONSE))}
        }
        if(errors.none{it.kind==ApiFailure.AUTH_REQUIRED||it.kind==ApiFailure.RATE_LIMITED}&&LoyaltyCapability.HISTORY in granted){
            val raw=result(api.transactions(1,deviceDate()))
            if(raw!=null){val decoded=MagnitOperationsCodec.decode(raw,1)
                if(decoded!=null){operations=decoded.items;nextPage=decoded.nextPage;capabilities.add(LoyaltyCapability.HISTORY)}
                else errors.add(ApiResult.Failure(ApiFailure.INVALID_RESPONSE))}
        }
        val authError=errors.firstOrNull{it.kind==ApiFailure.AUTH_REQUIRED}
        if(authError!=null){
            categorySnapshot=null
            return@withLock LoyaltyAccount(provider,if(authError.status==401)LoyaltyConnection.EXPIRED else LoyaltyConnection.SIGNED_OUT)
        }
        if(capabilities.isEmpty())return@withLock LoyaltyAccount(provider,
            if(granted.isEmpty())LoyaltyConnection.NOT_CONFIGURED else LoyaltyConnection.UNAVAILABLE)
        active=true
        if(LoyaltyCapability.CARD in granted)capabilities.add(LoyaltyCapability.CARD)
        LoyaltyAccount(provider,LoyaltyConnection.CONNECTED,capabilities,balance,categories,offers,
            fetchedAtMillis=now,coupons=coupons,categoryLimit=categoryLimit,linkedCards=cards,operations=operations,historyHasMore=nextPage!=null)
    }
    /** A server-issued OTP is never generated locally, persisted or exported. */
    override suspend fun checkoutCode():CheckoutCode?=mutationLock.withLock{
        if(!active||LoyaltyCapability.CARD !in granted)return@withLock null
        val now=clock()
        activeCode?.takeIf{it.usableAt(now)}?.let{return@withLock it}
        activeCode=null
        when(val result=api.checkout()){
            is ApiResult.Success->MagnitCheckoutCodec.decode(result.body,now)?.also{activeCode=it}
            is ApiResult.Failure->{if(result.kind==ApiFailure.AUTH_REQUIRED)active=false;null}
        }
    }
    override suspend fun loadNextHistoryPage():LoyaltyHistoryPage?=mutationLock.withLock{
        if(!active||LoyaltyCapability.HISTORY !in granted)return@withLock null
        val page=nextPage?:return@withLock null
        when(val response=api.transactions(page,deviceDate())){
            is ApiResult.Success->MagnitOperationsCodec.decode(response.body,page)?.also{nextPage=it.nextPage}
            is ApiResult.Failure->{if(response.kind==ApiFailure.AUTH_REQUIRED){active=false;nextPage=null};null}
        }
    }
    override suspend fun chooseConfirmedCategories(ids:List<String>):CategoryChange {
        if(!supportsCategorySelection)return CategoryChange.UNAVAILABLE
        if(!mutationLock.tryLock())return CategoryChange.UNAVAILABLE
        try {
            val snapshot=categorySnapshot?:return CategoryChange.REFRESH
            val now=clock()
            val body=snapshot.bodyForSelection(ids,now)?:return CategoryChange.REFRESH
            categorySnapshot=null
            val consent=MutationConsent.fromExplicitConfirmation(MagnitApi.chooseCategories,body)
            return when(val result=api.categories.select(snapshot,ids,consent,now)){
                is ApiResult.Success->CategoryChange.SUCCESS
                is ApiResult.Failure->when(result.kind){
                    ApiFailure.AUTH_REQUIRED->CategoryChange.SIGNED_OUT
                    ApiFailure.RATE_LIMITED->CategoryChange.RATE_LIMITED
                    ApiFailure.REJECTED,ApiFailure.INVALID_RESPONSE->CategoryChange.REFRESH
                    else->CategoryChange.UNAVAILABLE
                }
            }
        }finally{mutationLock.unlock()}
    }
}
