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
    suspend fun transactions()=engine.execute(MagnitApi.transactions)
    suspend fun coupons()=engine.execute(MagnitApi.coupons)
    suspend fun couponCategories()=engine.execute(MagnitApi.couponCategories)
    suspend fun offers()=engine.execute(MagnitApi.offers)
    suspend fun offer(id:String)=engine.execute(MagnitApi.offer(id))
    companion object{
        fun authorized(source:AuthorizedTokenSource)=MagnitDirectApi(LoyaltyRestEngine(source,MagnitApi.transport()))
    }
}
