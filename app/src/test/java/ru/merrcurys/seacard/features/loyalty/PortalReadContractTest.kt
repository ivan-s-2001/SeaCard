package ru.merrcurys.seacard.features.loyalty

import org.junit.Assert.*
import org.junit.Test

class PortalReadContractTest {
    @Test fun exactVerifiedRoutesAndNoOpaqueCallbacks(){
        assertEquals(PortalReadPage.X5_HOME,PortalReadContract.page(OfficialLoyalty.X5,"https://x5club.ru/lk/home"))
        assertEquals(PortalReadPage.X5_HOME,PortalReadContract.page(OfficialLoyalty.X5,"https://x5club.ru/lk"))
        assertEquals(PortalReadPage.MAGNIT_BALANCE,PortalReadContract.page(OfficialLoyalty.MAGNIT,"https://my.magnit.ru/today?src=pwa"))
        for(url in listOf("https://x5club.ru/lk/cards/foo","https://x5club.ru/lk/cards/%31","https://x5club.ru/lk/cards/1/payment","https://x5club.ru/lk/home?state=abc","https://x5club.ru/lk/cards#hidden","https://my.magnit.ru/qr","http://x5club.ru/lk/home","https://x5club.ru.evil.invalid/lk/home"))
            assertNull(url,PortalReadContract.page(OfficialLoyalty.X5,url))
        for(url in listOf("https://my.magnit.ru/login","https://id.magnit.ru/today","https://my.magnit.ru/today?x=1","https://my.magnit.ru/qr#x","https://my.magnit.ru/qr?state=abc"))
            assertNull(url,PortalReadContract.page(OfficialLoyalty.MAGNIT,url))
    }
    @Test fun realSelectedX5CardDisplayQueryIsNotAnAuthCallback(){
        val base="https://x5club.ru/lk/cards/123456789012"
        val query="cardName="+java.net.URLEncoder.encode("Карта «X5 Клуба»","UTF-8").replace("+","%20")
        assertEquals(PortalReadPage.X5_CARD,PortalReadContract.page(OfficialLoyalty.X5,"$base?$query"))
        assertTrue(X5VisibleQrPolicy.allows("$base?$query"))
        assertTrue(X5VisibleQrPolicy.allows("$base?${query.replace("%20","+")}"))
        for(url in listOf("$base?$query&state=secret","$base?$query&$query","$base?cardName=Апельсин",
            "https://x5club.ru/lk?$query","https://x5club.ru/lk/cards?$query","$base?$query#payment",
            "https://x5club.ru/lk/cards/not-a-card?$query")){
            assertNull(url,PortalReadContract.page(OfficialLoyalty.X5,url))
            assertFalse(url,X5VisibleQrPolicy.allows(url))
        }
    }
    @Test fun balanceStrictAndZeroIsNotUnknown(){
        for(x in listOf("12 345,67","12 345,67","12 345,67","12345.670"))assertEquals("12345,67",PortalReadContract.balanceLabel("""{"balance":"$x"}"""))
        assertEquals("0",PortalReadContract.balanceLabel("""{"balance":"0"}"""))
        for(x in listOf("-1","12 ₽","1 2 3","1,2.3","1e7","NaN","123456789012345","x<script>"))
            assertNull(x,PortalReadContract.balanceLabel("""{"balance":"$x"}"""))
        assertNull(PortalReadContract.balanceLabel("""{"balance":12}"""))
        assertNull(PortalReadContract.balanceLabel("""{"balance":"12","extra":0}"""))
    }
    @Test fun staleNavigationAndMonotonicAgeFailClosed(){
        val ticket=PortalReadTicket(2,"https://my.magnit.ru/qr")
        assertTrue(ticket.stillCurrent(2,"https://my.magnit.ru/qr"))
        assertFalse(ticket.stillCurrent(3,"https://my.magnit.ru/qr"))
        assertFalse(ticket.stillCurrent(2,"https://my.magnit.ru/today"))
        assertFalse(PortalReadContract.currentDocument("new","old","new"))
        assertTrue(PortalReadContract.currentDocument("new","new","new"))
        assertTrue(PortalFreshness.current(1000,20999,PortalFreshness.QR_DISPLAY_WINDOW_MS))
        assertFalse(PortalFreshness.current(1000,21000,PortalFreshness.QR_DISPLAY_WINDOW_MS))
        assertFalse(PortalFreshness.current(1000,999,PortalFreshness.QR_DISPLAY_WINDOW_MS))
    }
}
