package ru.merrcurys.seacard.domain.loyalty.api
import org.junit.Test
import org.junit.Assert.*
import kotlinx.coroutines.runBlocking
import ru.merrcurys.seacard.domain.loyalty.*

class LoyaltyCheckoutHistoryTest {
    @Test fun magnitCardListIsMaskedAndNotCode(){
        val raw="""{"identifiers":[{"id":"one","identifierNo":"1234567890123456","status":"a"}]}"""
        val cards=MagnitCardListCodec.decode(raw)!!
        assertEquals("•••• 3456",cards.single().maskedNumber)
        assertFalse(cards.toString().contains("1234567890123456"))
    }
    @Test fun serverIssuedOtpNeverExportsAndExpires(){
        val decoded=MagnitCheckoutCodec.decode("""{"identifier":"1234567890123","totp":"001234"}""",10000)!!
        assertEquals("E1234567890123T001234",decoded.value)
        assertTrue(decoded.usableAt(69999));assertFalse(decoded.usableAt(70000))
        assertFalse(decoded.exportableOffline());assertFalse(decoded.toString().contains("001234"))
        assertNull(MagnitCheckoutCodec.decode("""{"identifier":"1234567890123","totp":"seed"}""",10000))
        assertNull(MagnitCheckoutCodec.decode("""{"identifier":"1234567890123"}""",10000))
    }
    @Test fun historyKeepsDisplayAmountsAndPagination(){
        val raw="""{"monthlyTotals":[{"month":"2027-01-01","transactions":[{"id":18,"header":"Покупка","date":"2027-01-01T12:05:00+03:00","money":[{"value":"450 ₽"}],"bonusChanges":[{"value":"+5"}]}]}],"nextPage":2}"""
        val page=MagnitOperationsCodec.decode(raw,1)!!
        assertEquals("450 ₽",page.items.single().amounts.single())
        assertEquals("+5",page.items.single().bonusChanges.single())
        assertEquals("01.01.2027 12:05",page.items.single().dateLabel)
        assertTrue(page.hasMore);assertEquals(2,page.nextPage)
        assertNull(MagnitOperationsCodec.decode("""{"monthlyTotals":[{"transactions":[{"header":"Покупка","date":"unknown"}]}]}""",1))
    }
    @Test fun x5PublicRouteStructuresNotLiveAuth(){
        val cards=X5PublicPayloadCodecs.cards("""{"status":200,"data":[{"cardNo":"1234567890123456","cardName":"X5 Клуб"}]}""")!!
        assertEquals("•••• 3456",cards.single().maskedNumber)
        assertEquals("10.50",X5PublicPayloadCodecs.balance("""{"data":{"balance":"10.50"}}""")!!.toPlainString())
        assertNull(X5PublicPayloadCodecs.balance("""{"data":{}}"""))
        val categories=X5PublicPayloadCodecs.selectedCategories("""{"data":{"D":{"countCategory":3,"countFactCategory":1,"category":[{"goodsGroupUID":"100","name":"Молоко"}]}}}""",X5Chain.PYATEROCHKA)!!
        assertEquals(3,categories.limit);assertEquals("Молоко",categories.items.single().title)
    }
    @Test fun dynamicCodeRequiresGrantAndExplicitRead()=runBlocking{
        val calls=mutableListOf<String>()
        val source=object:AuthorizedTokenSource{
            override suspend fun current()=AccessToken("fixture-only")
            override suspend fun refresh():AccessToken?=null
        }
        val api=MagnitDirectApi.withEngine(LoyaltyRestEngine(source,syntheticGrant(MagnitApi.balance,MagnitApi.checkout),WireTransport{req->
            calls.add(req.operation.name)
            val payload=when(req.operation.name){"balance"->"""{"totalPointBalance":0}""";"checkout"->"""{"identifier":"1234567890123","totp":"001234"}""";else->error("unexpected")}
            WireResponse(200,payload,"application/json")
        }))
        val noGrant=MagnitNativeAdapter(api,setOf(LoyaltyCapability.BALANCE)){10000}
        noGrant.account();assertNull(noGrant.checkoutCode());assertEquals(listOf("balance"),calls)
        val adapter=MagnitNativeAdapter(api,setOf(LoyaltyCapability.BALANCE,LoyaltyCapability.CARD)){10000}
        assertTrue(LoyaltyCapability.CARD in adapter.account().capabilities)
        assertEquals(listOf("balance","balance"),calls)
        assertNotNull(adapter.checkoutCode());assertNotNull(adapter.checkoutCode())
        assertEquals(listOf("balance","balance","checkout"),calls)
    }
}
