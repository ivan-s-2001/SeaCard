package ru.merrcurys.seacard.features.loyalty
import org.junit.Assert.*
import org.junit.Test
import ru.merrcurys.seacard.domain.loyalty.*

class X5PageReadAdapterTest {
    @Test fun onlyKnownDisplayRoutes(){
        assertTrue(X5PageReadPolicy.allows("https://x5club.ru/lk/cards/123456789012"))
        assertTrue(X5PageReadPolicy.allows("https://x5club.ru/lk/loyalty/selectedFavoriteCategories"))
        assertFalse(X5PageReadPolicy.allows("https://id.x5.ru/auth/login"))
        assertFalse(X5PageReadPolicy.allows("https://x5club.ru/lk/profile"))
        assertFalse(X5PageReadPolicy.allows("https://x5club.ru.evil.invalid/lk/cards"))
    }
    @Test fun sanitizedDisplayDataNeverIncludesFullCard(){
        val data=X5PageSnapshotCodec.decode("""{"balance":"25.40","cards":[{"name":"X5 Клуб","last4":"1234"}],"categories":[{"chain":"Пятёрочка","name":"Молоко"}]}""",10000)!!
        assertEquals("25,4",data.balanceLabel)
        assertEquals("•••• 1234",data.linkedCards.single().maskedNumber)
        assertEquals("Пятёрочка · Молоко",data.categories.single().title)
        assertEquals(setOf(LoyaltyCapability.BALANCE,LoyaltyCapability.CARDS_LIST,LoyaltyCapability.CATEGORIES),data.capabilities)
        assertFalse(LoyaltyCapability.CARD in data.capabilities)
    }
    @Test fun missingOrUnmaskedFieldsFailClosed(){
        assertNull(X5PageSnapshotCodec.decode("{}",10000))
        assertNull(X5PageSnapshotCodec.decode("""{"balance":"NaN"}""",10000))
        assertNull(X5PageSnapshotCodec.decode("""{"cards":[{"name":"X5","last4":"1234567890123456"}]}""",10000))
    }
}
