package ru.merrcurys.seacard.features.loyalty
import org.junit.Assert.*
import org.junit.Test
class PortalTlsPolicyTest {
    @Test fun invalidAssetDoesNotReplaceValidMainDocument(){
        val main="https://x5club.ru/lk/cards?state=synthetic"
        assertFalse(PortalTlsPolicy.isMainDocument("https://x5club.ru/assets/app.js",main))
        assertFalse(PortalTlsPolicy.isMainDocument("https://other.invalid/image",main))
        assertTrue(PortalTlsPolicy.isMainDocument("https://x5club.ru/lk/cards",main))
        assertTrue(PortalTlsPolicy.isMainDocument("https://id.x5.ru/login","https://id.x5.ru/login?state=synthetic"))
    }
    @Test fun onlySafeHostIncludedInDiagnostics(){
        assertEquals("my.magnit.ru",PortalTlsPolicy.host("https://my.magnit.ru/today?private=synthetic"))
        assertNull(PortalTlsPolicy.host("http://my.magnit.ru"))
        assertNull(PortalTlsPolicy.host("https://private@my.magnit.ru"))
    }
}
