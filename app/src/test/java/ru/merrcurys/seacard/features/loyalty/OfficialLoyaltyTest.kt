package ru.merrcurys.seacard.features.loyalty

import org.junit.Assert.*
import org.junit.Test

class OfficialLoyaltyTest {
    @Test fun onlyKnownProviderIdentifiersResolve() {
        assertEquals(OfficialLoyalty.X5, OfficialLoyalty.fromId("X5"))
        assertEquals(OfficialLoyalty.MAGNIT, OfficialLoyalty.fromId("MAGNIT"))
        listOf(null, "", "https://example.com", "../X5", "x5").forEach {
            assertNull(OfficialLoyalty.fromId(it))
        }
    }

    @Test fun linksAreOfficialHttps() {
        assertEquals("https://x5club.ru/lk/cards", OfficialLoyalty.X5.url)
        assertEquals("https://my.magnit.ru/qr", OfficialLoyalty.MAGNIT.url)
    }
    @Test fun exactProviderNavigationOnly() {
        assertTrue(OfficialPortal.allows(OfficialLoyalty.X5,"https://id.x5.ru/auth/callback?state=test"))
        assertTrue(OfficialPortal.allows(OfficialLoyalty.X5,"https://x5club.ru/lk/cards"))
        assertTrue(OfficialPortal.allows(OfficialLoyalty.MAGNIT,"https://my.magnit.ru/qr"))
        assertTrue(OfficialPortal.allows(OfficialLoyalty.MAGNIT,"https://id.magnit.ru/login"))
        listOf("http://x5club.ru","https://x5club.ru.evil.invalid","https://x5club.ru@evil.invalid",
            "https://evil.invalid@x5club.ru","https://x5club.ru:8443","file:///data/local/tmp/x",
            "intent://x5club.ru","javascript:alert(1)","https://my.magnit.ru/qr").forEach {
            assertFalse(OfficialPortal.allows(OfficialLoyalty.X5,it))
        }
        assertFalse(OfficialPortal.allows(OfficialLoyalty.MAGNIT,"https://id.x5.ru/"))
    }

    @Test fun sectionsUseFixedVerifiedOfficialRoutes() {
        OfficialLoyalty.entries.forEach { p->
            assertEquals(p.url,OfficialPortal.entry(p,PortalSection.CARD))
            assertEquals(listOf(PortalSection.CARD,PortalSection.ACCOUNT),OfficialPortal.sections(p))
            OfficialPortal.sections(p).forEach { section ->
                assertTrue(OfficialPortal.allows(p,OfficialPortal.entry(p,section)))
            }
        }
        assertEquals("https://x5club.ru/lk",OfficialPortal.firstEntry(OfficialLoyalty.X5))
        assertEquals("https://my.magnit.ru/today?src=pwa",OfficialPortal.firstEntry(OfficialLoyalty.MAGNIT))
        assertEquals("https://x5club.ru/lk/loyalty",OfficialPortal.entry(OfficialLoyalty.X5,PortalSection.CATEGORIES))
        assertEquals("https://x5club.ru/lk",OfficialPortal.entry(OfficialLoyalty.X5,PortalSection.ACCOUNT))
        assertEquals("https://my.magnit.ru/today?src=pwa",OfficialPortal.entry(OfficialLoyalty.MAGNIT,PortalSection.ACCOUNT))
    }
    @Test fun visibleX5QrOnlyOnExactHomeOrCardPage(){
        assertTrue(X5VisibleQrPolicy.allows("https://x5club.ru/lk"))
        assertTrue(X5VisibleQrPolicy.allows("https://x5club.ru/lk/"))
        assertTrue(X5VisibleQrPolicy.allows("https://x5club.ru/lk/home"))
        assertFalse(X5VisibleQrPolicy.allows("https://x5club.ru/lk?state=unknown"))
        assertFalse(X5VisibleQrPolicy.allows("https://x5club.ru/lk/loyalty"))
        assertTrue(X5VisibleQrPolicy.allows("https://x5club.ru/lk/cards"))
        assertTrue(X5VisibleQrPolicy.allows("https://x5club.ru/lk/cards/123"))
        assertFalse(X5VisibleQrPolicy.allows("https://x5club.ru/lk/cards/foo"))
        assertFalse(X5VisibleQrPolicy.allows("https://x5club.ru/lk/cards/123/payment"))
        assertFalse(X5VisibleQrPolicy.allows("https://x5club.ru/lk/cards?state=unknown"))
        assertFalse(X5VisibleQrPolicy.allows("https://x5club.ru/lk/cards#payment"))
        assertFalse(X5VisibleQrPolicy.allows("https://id.x5.ru/auth/login"))
        assertFalse(X5VisibleQrPolicy.allows("https://x5club.ru/lk/history"))
        assertFalse(X5VisibleQrPolicy.allows("https://x5club.ru.evil.invalid/lk/cards"))
    }
}
