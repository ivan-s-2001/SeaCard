package ru.merrcurys.seacard.domain.loyalty.api

/**
 * Native GET facade for verified public-client paths. Only a token granted to
 * the independently registered integration may be supplied. The unknown
 * response schemas intentionally remain raw and must not be shown as fake data.
 */
class MagnitDirectApi private constructor(private val engine:LoyaltyRestEngine) {
    val categories=MagnitCategoryApi(engine)
    suspend fun balance()=engine.execute(MagnitApi.balance)
    suspend fun benefits()=engine.execute(MagnitApi.benefits)
    suspend fun cards()=engine.execute(MagnitApi.cards)
    internal suspend fun checkout()=engine.execute(MagnitApi.checkout)
    suspend fun transactions(page:Int,deviceDate:String)=engine.execute(MagnitApi.transactionsPage(page,deviceDate))
    suspend fun transactions()=engine.execute(MagnitApi.transactions)
    suspend fun coupons()=engine.execute(MagnitApi.coupons)
    suspend fun couponCategories()=engine.execute(MagnitApi.couponCategories)
    suspend fun offers()=engine.execute(MagnitApi.offers)
    suspend fun offer(id:String)=engine.execute(MagnitApi.offer(id))
    suspend fun favoriteCoupon(snapshot:MagnitCouponSnapshot,id:String,favorite:Boolean,consent:MutationConsent,now:Long=System.currentTimeMillis()):ApiResult {
        val body=snapshot.bodyForFavorite(id,favorite,now)?:return ApiResult.Failure(ApiFailure.REJECTED)
        return engine.execute(MagnitApi.favoriteCoupon,body,consent)
    }
    companion object{
        internal fun withEngine(engine:LoyaltyRestEngine)=MagnitDirectApi(engine)
        fun authorized(source:AuthorizedTokenSource,grant:ApprovedApiGrant):MagnitDirectApi {
            require(grant.provider==ru.merrcurys.seacard.domain.loyalty.LoyaltyProvider.MAGNIT&&grant.isConfigured())
            return MagnitDirectApi(LoyaltyRestEngine(source,grant,MagnitApi.transport(grant)))
        }
    }
}
