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
}
