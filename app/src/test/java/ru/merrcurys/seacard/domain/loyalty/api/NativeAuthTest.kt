package ru.merrcurys.seacard.domain.loyalty.api
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import ru.merrcurys.seacard.domain.loyalty.*

class NativeAuthTest{
    @Test fun noBackendDoesNotSendOrCollectCode()=runBlocking{
        val result=NativePhoneAuth.begin(null,"+7 900 000 00 00",1000L)
        assertNull(result.first);assertEquals(AuthError.NOT_CONFIGURED,result.second)
        assertNull(NativePhoneAuth.normalize("abc"))
        assertEquals("+79000000000",NativePhoneAuth.normalize("8 (900) 000-00-00"))
    }
    @Test fun otpValidatedAndNeverLogged()=runBlocking{
        var requests=0;var submits=0
        val g=object:NativeAuthGateway{
            override suspend fun requestCode(phone:String):CodeReply{requests++;return CodeReply.Sent("fixture-only",120,45)}
            override suspend fun verifyCode(challenge:String,code:String):AuthReply{
                submits++;assertEquals("fixture-only",challenge)
                return AuthReply.Connected(UnconfiguredLoyaltyAdapter(LoyaltyProvider.MAGNIT))
            }
        }
        val c=NativePhoneAuth.begin(g,"9000000000",1000L).first!!
        assertEquals(1,requests);assertEquals(46000L,c.resendAtMillis)
        assertFalse(c.toString().contains("fixture-only"))
        assertEquals(AuthError.INVALID_CODE,(c.submit(g,"12",1001L) as AuthReply.Failure).message)
        assertEquals(AuthError.EXPIRED,(c.submit(g,"1234",121000L) as AuthReply.Failure).message)
        assertTrue(c.submit(g,"1234",1001L) is AuthReply.Connected)
        assertEquals(1,submits)
    }
}
