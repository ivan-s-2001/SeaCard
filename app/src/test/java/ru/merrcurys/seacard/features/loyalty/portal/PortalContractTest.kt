package ru.merrcurys.seacard.features.loyalty.portal
import org.junit.Assert.*
import org.junit.Test
import ru.merrcurys.seacard.domain.loyalty.LoyaltyProvider

class PortalContractTest {
    @Test fun exactProviderOriginsAndSections() {
        for(p in LoyaltyProvider.entries) for(s in PortalRoutes.sections(p)) {
            val url=PortalRoutes.url(p,s)
            assertTrue(PortalRoutes.allowed(p,url))
            assertEquals(s,PortalRoutes.sectionFor(p,url))
            assertTrue(PortalRoutes.isDataPage(p,url))
        }
        assertFalse(PortalRoutes.allowed(LoyaltyProvider.X5,"https://x5club.ru.attacker.test/lk"))
        assertFalse(PortalRoutes.allowed(LoyaltyProvider.X5,"https://x5club.ru@attacker.test/lk"))
        assertFalse(PortalRoutes.allowed(LoyaltyProvider.X5,"https://x5club.ru:8443/lk"))
        assertFalse(PortalRoutes.allowed(LoyaltyProvider.X5,"http://x5club.ru/lk"))
        assertFalse(PortalRoutes.isDataPage(LoyaltyProvider.X5,"https://id.x5.ru/auth"))
        assertFalse(PortalRoutes.isDataPage(LoyaltyProvider.MAGNIT,"https://my.magnit.ru/login"))
    }
    @Test fun observationsExpireAndClear() {
        val p=LoyaltyProvider.X5
        PortalAccountStore.put(p,PortalVisibleData(PortalBalance("123"),emptyList()),1000L)
        val seen=PortalAccountStore.observations.value[p]!!
        assertTrue(seen.isFresh(301000L));assertFalse(seen.isFresh(301001L))
        PortalAccountStore.clear(p);assertNull(PortalAccountStore.observations.value[p])
    }
    @Test fun parsesVisibleDataOnly() {
        val x=PortalVisibleParser.parse(LoyaltyProvider.X5,"Баланс\n123\n12.3 ₽\nКатегории",listOf("Чай\nИ на товары со скидкой\n30\n%","Молоко 12%","Выбрать 3 98%"))
        assertEquals(PortalBalance("123","12.3"),x.balance)
        assertEquals(listOf(PortalCategory("Чай",30),PortalCategory("Молоко",12)),x.categories)
        val m=PortalVisibleParser.parse(LoyaltyProvider.MAGNIT,"Бонусы\n123,45\nК сгоранию\n0")
        assertEquals(PortalBalance("123,45",expiringPoints="0"),m.balance)
        val expiring=PortalVisibleParser.parse(LoyaltyProvider.X5,"Баланс\n123\n12.3 ₽\n10\nсгорят 24 июня")
        assertEquals(PortalBalance("123","12.3","10","24 июня"),expiring.balance)
        assertEquals("https://x5club.ru/lk/cards/1234567890123456",PortalRoutes.preferredX5Url("https://x5club.ru/lk/cards/1234567890123456?cardName=Test"))
        assertNull(PortalRoutes.preferredX5Url("https://x5club.ru/lk/cards/1234567890123456/disable"))
        assertNull(PortalVisibleParser.parse(LoyaltyProvider.X5,"Введите номер телефона\n1234567890").balance)
        assertNull(PortalVisibleParser.parse(LoyaltyProvider.X5,"Баланс\n1234567890123456").balance)
    }
}
