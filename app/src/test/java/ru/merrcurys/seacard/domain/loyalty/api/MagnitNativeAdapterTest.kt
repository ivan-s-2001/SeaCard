package ru.merrcurys.seacard.domain.loyalty.api
import org.junit.Test
import org.junit.Assert.*
import kotlinx.coroutines.runBlocking
import ru.merrcurys.seacard.domain.loyalty.*

class MagnitNativeAdapterTest {
    private val now=123456789L
    private val balance="""{"totalPointBalance":1234.567,"items":[]}"""
    private val cats="""{"limit":2,"categories":[{"id":11,"name":"Молоко","value":"5%"},{"id":22,"name":"Хлеб","value":"3%"}],"acceptedCategories":[]}"""
    private val coupon="""{"coupons":[{"favoriteId":7,"favorite":false,"title":"Скидка","description":"На товар","expirationDate":"2027-01-03","items":[{"couponCode":"synthetic"}]}]}"""
    private val offer="""{"offers":[{"id":"test","title":"Предложение"}]}"""
    private val grants=setOf(LoyaltyCapability.BALANCE,LoyaltyCapability.CATEGORIES,LoyaltyCapability.COUPONS,LoyaltyCapability.OFFERS)
    @Test fun exactPublicSchemasAndNoCodeLeak(){
        assertEquals("1234.56",MagnitBalanceCodec.decode(balance)?.toPlainString())
        assertEquals("0.00",MagnitBalanceCodec.decode("""{"totalPointBalance":0}""")?.toPlainString())
        assertNull(MagnitBalanceCodec.decode("""{"bonuses":{"totalPointBalance":5}}"""))
        assertNull(MagnitBalanceCodec.decode("""{"totalPointBalance":"NaN"}"""))
        assertEquals("Скидка",MagnitCouponCodec.decode(coupon,now)?.items?.single()?.coupon?.title)
        assertFalse(MagnitCouponCodec.decode(coupon,now).toString().contains("synthetic"))
        val favoriteBody=org.json.JSONObject(MagnitCouponCodec.decode(coupon,now)!!.bodyForFavorite("7",true,now)!!)
        assertEquals(7,favoriteBody.getInt("favoriteId"));assertTrue(favoriteBody.getBoolean("favorite"))
        assertEquals("Предложение",MagnitOfferCodec.decode(offer)?.single()?.title)
        assertNull(MagnitOfferCodec.decode("""{"offers":[{"id":"x"},{"id":"x"}]}"""))
    }
    private fun source()=object:AuthorizedTokenSource{
        override suspend fun current()=AccessToken("fixture-only")
        override suspend fun refresh():AccessToken?=null
    }
    @Test fun realAdapterLoadsOnlyGrantedAndConfirmsOnePost()=runBlocking{
        val calls=mutableListOf<WireRequest>()
        val wire=WireTransport{req->
            calls.add(req)
            val body=when(req.operation.name){
                "balance"->balance;"categories"->cats;"coupons"->coupon;"offers"->offer;"chooseCategories"->"{}"
                else->error("unexpected operation")
            }
            WireResponse(200,body,"application/json")
        }
        val api=MagnitDirectApi.withEngine(LoyaltyRestEngine(source(),syntheticGrant(MagnitApi.balance,MagnitApi.categories,MagnitApi.coupons,MagnitApi.offers,MagnitApi.chooseCategories),wire))
        val adapter=MagnitNativeAdapter(api,grants,true){now}
        val account=adapter.account()
        assertEquals(LoyaltyConnection.CONNECTED,account.state)
        assertEquals(grants,account.capabilities)
        assertEquals(2,account.categoryLimit)
        assertEquals(4,calls.size)
        assertNull(adapter.checkoutCode())
        assertEquals(CategoryChange.SUCCESS,adapter.chooseConfirmedCategories(listOf("11")))
        assertEquals(CategoryChange.REFRESH,adapter.chooseConfirmedCategories(listOf("22")))
        assertEquals(1,calls.count{it.operation.method==HttpVerb.POST})
        assertEquals("""{"categoryIds":[11]}""",calls.last().body)
    }
    @Test fun authenticationStopsSubsequentRequests()=runBlocking{
        var calls=0
        val api=MagnitDirectApi.withEngine(LoyaltyRestEngine(source(),syntheticGrant(MagnitApi.balance,MagnitApi.categories,MagnitApi.coupons,MagnitApi.offers),WireTransport{calls++;WireResponse(401,"","application/json")}))
        val adapter=MagnitNativeAdapter(api,grants,true){now}
        assertEquals(LoyaltyConnection.EXPIRED,adapter.account().state)
        assertEquals(1,calls)
        assertEquals(CategoryChange.REFRESH,adapter.chooseConfirmedCategories(listOf("11")))
    }
    @Test fun noGrantedScopeNoRequest()=runBlocking{
        val api=MagnitDirectApi.withEngine(LoyaltyRestEngine(source(),ApprovedApiGrant.NONE,WireTransport{error("must not call")}))
        val adapter=MagnitNativeAdapter(api,emptySet()){now}
        assertEquals(LoyaltyConnection.NOT_CONFIGURED,adapter.account().state)
        assertEquals(CategoryChange.UNAVAILABLE,adapter.chooseConfirmedCategories(listOf("11")))
    }
}
