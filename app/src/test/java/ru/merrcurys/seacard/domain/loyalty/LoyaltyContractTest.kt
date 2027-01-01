package ru.merrcurys.seacard.domain.loyalty
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LoyaltyContractTest {
    @Test fun expiredCodesAreNeverUsableOrExported() {
        val code=CheckoutCode("fixture-only","qr",CodeKind.DYNAMIC,1000L)
        assertTrue(code.usableAt(999L));assertFalse(code.usableAt(1000L))
        assertFalse(code.exportableOffline());assertFalse(code.toString().contains("fixture-only"))
        assertFalse(code.copy(expiresAtMillis=null).usableAt(0L))
    }
    @Test fun staticCodesWorkWithoutNetworkAndRespectFormat() {
        val code=CheckoutCode("1234567890128","ean13",CodeKind.STATIC)
        assertTrue(code.exportableOffline())
        assertFalse(code.copy(value="").exportableOffline())
        assertFalse(code.copy(expiresAtMillis=100L).exportableOffline())
    }
    @Test fun missingProviderDoesNotInventAccountData() = runBlocking {
        LoyaltyProvider.entries.forEach {
            val adapter=UnconfiguredLoyaltyAdapter(it)
            val snapshot=adapter.account()
            assertEquals(LoyaltyConnection.NOT_CONFIGURED,snapshot.state)
            assertTrue(snapshot.capabilities.isEmpty());assertNull(snapshot.balanceLabel)
            assertNull(adapter.checkoutCode())
        }
    }
}
