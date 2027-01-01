package ru.merrcurys.seacard.domain.loyalty.api
import org.junit.Test
import org.junit.Assert.*
import kotlinx.coroutines.runBlocking
import ru.merrcurys.seacard.domain.loyalty.*
import java.net.URI

class MagnitPortalReadAdapterTest{
    @Test fun onlyFixedReadRoutesAndOfficialPages(){
        assertTrue(MagnitPortalReadPolicy.pageAllowed("https://my.magnit.ru/profile/mplus"))
        assertTrue(MagnitPortalReadPolicy.pageAllowed("https://my.magnit.ru/qr"))
        listOf("https://id.magnit.ru/","https://my.magnit.ru.evil.invalid/qr","http://my.magnit.ru/qr","https://my.magnit.ru/login").forEach{
            assertFalse(MagnitPortalReadPolicy.pageAllowed(it))
        }
        assertTrue(MagnitPortalReadPolicy.operationAllowed(MagnitApi.balance))
        assertFalse(MagnitPortalReadPolicy.operationAllowed(MagnitApi.transactionsPage(2,"2027-01-01T10:00:00+03:00")))
        assertFalse(MagnitPortalReadPolicy.operationAllowed(MagnitApi.categories))
        assertFalse(MagnitPortalReadPolicy.operationAllowed(MagnitApi.coupons))
        assertFalse(MagnitPortalReadPolicy.operationAllowed(MagnitApi.offers))
        assertFalse(MagnitPortalReadPolicy.operationAllowed(MagnitApi.chooseCategories))
        assertFalse(MagnitPortalReadPolicy.operationAllowed(MagnitApi.balance.copy(url=URI("https://my.magnit.ru.evil.invalid/webgate/v3/user/balance"))))
        assertFalse(MagnitPortalReadPolicy.operationAllowed(MagnitApi.balance.copy(url=URI("https://my.magnit.ru/webgate/v3/user/balance?arbitrary=1"))))
    }

    @Test fun unknownSessionStopsWithoutRequestingCode()=runBlocking{
        val calls=mutableListOf<String>()
        val adapter=MagnitPortalReadAdapter(MagnitPortalReader{op->
            calls+=op.name;ApiResult.Failure(ApiFailure.AUTH_REQUIRED,401)
        }){10000}
        assertEquals(LoyaltyConnection.SIGNED_OUT,adapter.account().state)
        assertNull(adapter.checkoutCode());assertEquals(listOf("balance"),calls)
    }

    @Test fun onlyServerResponsesBecomeNativeDataAndCodeNeedsExplicitTap()=runBlocking{
        val calls=mutableListOf<String>()
        val adapter=MagnitPortalReadAdapter(MagnitPortalReader{op->
            assertEquals(HttpVerb.GET,op.method);calls+=op.name
            ApiResult.Success(200,when(op.name){
                "balance"->"""{"totalPointBalance":55.5}"""
                "categories"->"""{"limit":1,"categories":[{"id":11,"name":"Молоко","value":"5%"}],"acceptedCategories":[]}"""
                "coupons"->"""{"coupons":[]}"""
                "offers"->"""{"offers":[]}"""
                "cards"->"""{"identifiers":[{"id":"fixture","identifierNo":"1234567890123456"}]}"""
                "transactions"->"""{"monthlyTotals":[],"nextPage":2}"""
                "checkout"->"""{"identifier":"1234567890123","totp":"001234"}"""
                else->error("unexpected")
            })
        }){10000}
        val account=adapter.account()
        assertEquals(LoyaltyConnection.CONNECTED,account.state)
        assertEquals("55,5",account.balanceLabel)
        assertEquals(setOf(LoyaltyCapability.BALANCE,LoyaltyCapability.CARD),account.capabilities)
        assertTrue(account.linkedCards.isEmpty())
        assertTrue(account.categories.isEmpty())
        assertFalse(account.historyHasMore)
        assertEquals(listOf("balance","cards"),calls)
        assertFalse(calls.contains("checkout"))
        val code=adapter.checkoutCode()!!
        assertFalse(code.exportableOffline());assertEquals("E1234567890123T001234",code.value)
        assertEquals("checkout",calls.last())
    }

    @Test fun permissionFailureStopsFurtherReads(){
        runBlocking {
            val calls=mutableListOf<String>()
            val adapter=MagnitPortalReadAdapter(MagnitPortalReader{op->
                calls+=op.name
                if(op.name=="balance")ApiResult.Success(200,"""{"totalPointBalance":1}""")
                else ApiResult.Failure(ApiFailure.FORBIDDEN,403)
            })
            val data=adapter.account()
            assertEquals(setOf(LoyaltyCapability.BALANCE),data.capabilities)
            assertNull(adapter.checkoutCode());assertEquals(listOf("balance","cards"),calls)
        }
    }
}
