package ru.merrcurys.seacard.domain.loyalty.api
import java.net.URI
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LoyaltyRestTest{
    private class Tokens(var value:String?="test-access") : AuthorizedTokenSource {
        var refreshed=0
        override suspend fun current()=value?.let(::AccessToken)
        override suspend fun refresh():AccessToken?{refreshed++;return AccessToken("test-replacement")}
    }
    private fun response(status:Int,body:String="{}")=WireResponse(status,body,"application/json")
    @Test fun noTokenNoNetwork()=runBlocking{
        val t=Tokens(null);var calls=0
        val e=LoyaltyRestEngine(t,syntheticGrant(MagnitApi.balance)){calls++;response(200)}
        assertEquals(ApiFailure.AUTH_REQUIRED,(e.execute(MagnitApi.balance) as ApiResult.Failure).kind)
        assertEquals(0,calls)
    }
    @Test fun readRefreshesOnceAndNoSecretsInLogs()=runBlocking{
        val t=Tokens();val calls=mutableListOf<WireRequest>()
        val e=LoyaltyRestEngine(t,syntheticGrant(MagnitApi.cards)){calls+=it;response(if(calls.size==1)401 else 200)}
        assertTrue(e.execute(MagnitApi.cards) is ApiResult.Success)
        assertEquals(2,calls.size);assertEquals(1,t.refreshed)
        assertFalse(calls.first().toString().contains("test-access"))
    }
    @Test fun deniedOrRateLimitedDoesNotRetry()=runBlocking{
        for(status in listOf(403,429)){
            val t=Tokens();var n=0
            val e=LoyaltyRestEngine(t,syntheticGrant(MagnitApi.categories)){n++;WireResponse(status,"","application/json","60")}
            val result=e.execute(MagnitApi.categories) as ApiResult.Failure
            assertEquals(if(status==403)ApiFailure.FORBIDDEN else ApiFailure.RATE_LIMITED,result.kind)
            assertEquals(1,n);assertEquals(0,t.refreshed)
        }
    }
    @Test fun unverifiedPostNeverCallsProvider()=runBlocking{
        var calls=0
        val e=LoyaltyRestEngine(Tokens()){calls++;response(200)}
        val body="{\"selection\":[\"fixture\"]}"
        val op=MagnitApi.redeemCoupon
        val result=e.execute(op,body,MutationConsent.fromExplicitConfirmation(op,body)) as ApiResult.Failure
        assertEquals(ApiFailure.NOT_CONFIGURED,result.kind);assertEquals(0,calls)
    }
    @Test fun verifiedPostNeedsOneExactConsentAndNeverReplays()=runBlocking{
        val t=Tokens();var calls=0
        val op=ApiOperation("fixture",HttpVerb.POST,URI("https://fixture.invalid/v1/selection"),ApiEvidence.VERIFIED_RESPONSE_CONTRACT)
        val e=LoyaltyRestEngine(t,syntheticGrant(op)){calls++;response(401)}
        val body="{\"selection\":[\"A\"]}"
        assertEquals(ApiFailure.CONSENT_REQUIRED,(e.execute(op,body) as ApiResult.Failure).kind)
        val consent=MutationConsent.fromExplicitConfirmation(op,body)
        assertEquals(ApiFailure.CONSENT_REQUIRED,(e.execute(op,body+" ",consent) as ApiResult.Failure).kind)
        assertEquals(ApiFailure.AUTH_REQUIRED,(e.execute(op,body,consent) as ApiResult.Failure).kind)
        assertEquals(ApiFailure.CONSENT_REQUIRED,(e.execute(op,body,consent) as ApiResult.Failure).kind)
        assertEquals(1,calls);assertEquals(0,t.refreshed)
    }
    @Test fun observedPublicRouteWithoutGrantDoesNotReadTokenOrWire()=runBlocking{
        var tokenCalls=0;var wireCalls=0
        val source=object:AuthorizedTokenSource{
            override suspend fun current():AccessToken?{tokenCalls++;return AccessToken("fixture")}
            override suspend fun refresh():AccessToken?{tokenCalls++;return null}
        }
        val e=LoyaltyRestEngine(source){wireCalls++;response(200)}
        assertEquals(ApiFailure.NOT_CONFIGURED,(e.execute(MagnitApi.balance) as ApiResult.Failure).kind)
        assertEquals(0,tokenCalls);assertEquals(0,wireCalls)
        assertTrue(runCatching{ApprovedApiGrant.ofVerifiedContracts(ru.merrcurys.seacard.domain.loyalty.LoyaltyProvider.MAGNIT,listOf(MagnitApi.balance))}.isFailure)
    }
    @Test fun grantIsExactAndNoResponseNeverMeansZero()=runBlocking{
        val op=MagnitApi.balance
        var calls=0
        val e=LoyaltyRestEngine(Tokens(),syntheticGrant(op)){calls++;WireResponse(204,"","application/json")}
        val wrong=op.copy(url=URI(op.url.toString()+"?extra=1"))
        assertEquals(ApiFailure.NOT_CONFIGURED,(e.execute(wrong) as ApiResult.Failure).kind)
        assertEquals(ApiFailure.INVALID_RESPONSE,(e.execute(op) as ApiResult.Failure).kind)
        assertEquals(1,calls)
        val problem=LoyaltyRestEngine(Tokens(),syntheticGrant(op)){WireResponse(200,"{}","application/problem+json")}
        assertEquals(ApiFailure.INVALID_RESPONSE,(problem.execute(op) as ApiResult.Failure).kind)
        val html=LoyaltyRestEngine(Tokens(),syntheticGrant(op)){WireResponse(200,"<html>login</html>","text/html")}
        assertEquals(ApiFailure.INVALID_RESPONSE,(html.execute(op) as ApiResult.Failure).kind)
    }
    @Test fun retryAfterIsBoundedWithoutRetry()=runBlocking{
        var count=0
        val e=LoyaltyRestEngine(Tokens(),syntheticGrant(MagnitApi.balance)){count++;WireResponse(429,"",null,"999999999")}
        val r=e.execute(MagnitApi.balance) as ApiResult.Failure
        assertEquals(ApiFailure.RATE_LIMITED,r.kind);assertEquals(86400L,r.retryAfterSeconds);assertEquals(1,count)
    }
    @Test fun actualRoutesAndSafeIdentifiers(){
        assertEquals("https://my.magnit.ru/webgate/v3/user/balance",MagnitApi.balance.url.toString())
        assertEquals(HttpVerb.POST,MagnitApi.chooseCategories.method)
        assertEquals(ApiEvidence.VERIFIED_PUBLIC_REQUEST,MagnitApi.chooseCategories.evidence)
        assertEquals("https://my.magnit.ru/webgate/promoter-v2/v1/offers/abc-123/activate",MagnitApi.activateOffer("abc-123").url.toString())
        assertTrue(runCatching{MagnitApi.activateOffer("../another")}.isFailure)
        assertTrue(runCatching{MagnitApi.offer("https://other.invalid")}.isFailure)
    }
}
