package ru.merrcurys.seacard.features.live

import org.junit.Assert.*
import org.junit.Test
import ru.merrcurys.seacard.features.wallet.liveFaces

class LivePolicyTest {
    @Test fun loginMayNavigateButCannotReadCard() {
        for (shop in LiveShop.entries) {
            assertTrue(shop.checkout(shop.home))
            for (url in listOf("https://x5club.ru.evil.test/lk/home","https://id.x5.ru@evil.test/",
                "https://name@x5club.ru/lk/home","https://magnit.ru:8080/profile","http://magnit.ru/profile",
                "javascript:alert(1)", "file:///data/local/test", "https://evil.test/", null)) {
                assertFalse(shop.allows(url))
                assertFalse(shop.checkout(url))
            }
        }
        assertTrue(LiveShop.X5.allows("https://id.x5.ru/login"))
        assertFalse(LiveShop.X5.checkout("https://id.x5.ru/login"))
        assertFalse(LiveShop.X5.checkout("https://x5club.ru/lk/cards/001122334455?cardName=card"))
        assertTrue(LiveShop.X5.checkout("https://x5club.ru/lk"))
        assertFalse(LiveShop.X5.checkout("https://x5club.ru/lk/history"))
        assertFalse(LiveShop.X5.checkout("https://x5club.ru/lk/cards/%2f.."))
        assertFalse(LiveShop.MAGNIT.allows(LiveShop.X5.home))
        assertFalse(LiveShop.X5.allows(LiveShop.MAGNIT.home))
        assertFalse(LiveShop.MAGNIT.checkout("https://magnit.ru/profile/orders"))
    }

    @Test fun timeRunsOnlyForwardAndNeverPastLimit() {
        assertTrue(LivePolicy.current(500, 500))
        assertFalse(LivePolicy.current(500, 499))
        assertTrue(LivePolicy.current(500, 500 + LivePolicy.REFRESH_MS))
        assertFalse(LivePolicy.current(500, 500 + LivePolicy.HIDE_MS))
        assertFalse(LivePolicy.current(-1, 0))
    }

    @Test fun serverValuesKeepLeadingZerosAndNeverFallBackToPlainNumber() {
        assertEquals("E001122334455T000123", LivePolicy.magnitPayload("001122334455", "000123"))
        for (token in listOf("000", null, "", "1234.5", " 12345", "1234567890123", "123x")) {
            assertNull(LivePolicy.magnitPayload("001122334455", token))
        }
        assertNull(LivePolicy.magnitPayload("x", "000123"))
    }

    @Test fun unavailablePointsAreDistinctFromZero() {
        assertEquals("0", LivePolicy.balance(0))
        assertEquals("12,5", LivePolicy.balance(12.50))
        for (v in listOf(null, "123", Double.NaN, Double.POSITIVE_INFINITY, -2, 1e17, true))
            assertNull(LivePolicy.balance(v))
    }

    @Test fun additionalShopOriginsAndFormatsStayBounded() {
        assertFalse(LiveShop.DIXY.checkout("https://dixy.ru/history/"))
        assertFalse(LiveShop.LENTA.checkout("https://lenta.com/my-account/orders/"))
        assertFalse(LiveShop.LENTA.allows("https://lenta.com.evil.test/"))
        assertEquals("P001122334455;A",LivePolicy.lentaPayload("P001122334455;A"))
        assertNull(LivePolicy.lentaPayload("001122334455"))
        assertNull(LivePolicy.lentaPayload("P001122334455;"))
        assertEquals(17000L,LivePolicy.validDisplayMs(17000))
        assertNull(LivePolicy.validDisplayMs(100000))
        assertNull(LivePolicy.validDisplayMs(0))
    }

    @Test fun connectedOnlyOnOptInAndNotALocalPayload() {
        val shops = mapOf(LiveShop.X5 to true, LiveShop.MAGNIT to false)
        val x5 = liveFaces(shops, "х5 клуб", true).single()
        assertNull(x5.card)
        assertSame(LiveShop.X5, x5.live)
        assertSame(LiveShop.MAGNIT, liveFaces(shops, "Магнит плюс", false).single().live)
        assertTrue(liveFaces(shops, "Магнит", true).isEmpty())
        assertTrue(liveFaces(emptyMap(), "", false).isEmpty())
    }
}
