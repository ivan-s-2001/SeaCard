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
):LoyaltyAdapter,LoyaltyCategoryActions {
    override val provider=LoyaltyProvider.MAGNIT
    override val supportsCategorySelection get()=grantedCategoryWrite&&LoyaltyCapability.CATEGORIES in granted
    private var categorySnapshot:MagnitCategorySnapshot?=null
    private val mutationLock=Mutex()
    override suspend fun account():LoyaltyAccount=mutationLock.withLock {
        categorySnapshot=null
        val capabilities=linkedSetOf<LoyaltyCapability>()
        val errors=mutableListOf<ApiResult.Failure>()
        var balance:String?=null
        var categories=emptyList<CashbackCategory>()
        var categoryLimit:Int?=null
        var coupons=emptyList<LoyaltyCoupon>()
        var offers=emptyList<LoyaltyOffer>()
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
        val authError=errors.firstOrNull{it.kind==ApiFailure.AUTH_REQUIRED}
        if(authError!=null){
            categorySnapshot=null
            return@withLock LoyaltyAccount(provider,if(authError.status==401)LoyaltyConnection.EXPIRED else LoyaltyConnection.SIGNED_OUT)
        }
        if(capabilities.isEmpty())return@withLock LoyaltyAccount(provider,
            if(granted.isEmpty())LoyaltyConnection.NOT_CONFIGURED else LoyaltyConnection.UNAVAILABLE)
        LoyaltyAccount(provider,LoyaltyConnection.CONNECTED,capabilities,balance,categories,offers,
            fetchedAtMillis=now,coupons=coupons,categoryLimit=categoryLimit)
    }
    /** Static/rotating checkout code is deliberately disabled until provider supplies
     * an approved read contract including expiration. Never generate from a secret seed. */
    override suspend fun checkoutCode():CheckoutCode?=null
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
