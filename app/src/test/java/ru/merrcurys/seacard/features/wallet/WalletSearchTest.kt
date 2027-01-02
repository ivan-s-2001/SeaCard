package ru.merrcurys.seacard.features.wallet

import org.junit.Assert.*
import org.junit.Test
import ru.merrcurys.seacard.domain.entity.Card

class WalletSearchTest {
    private fun local(id: Long, code: String, type: String = "ean13", name: String = "Моя карта") =
        Card(id, name, code, type, 0, 0, 0, "cards/pyaterochka.webp", null, "Скрытая заметка")

    @Test fun namesAndStoreAliasesUseTheSameIndex() {
        val item = WalletItem(local(1, "1234567890128"), false)
        for (q in listOf(" мОЯ   КАРТа ", "пятерочка", "ПЯТЁРКА", "x5", "х-5", "5ка", "pyaterochka", "0128")) {
            assertTrue(q, item.matches(searchKey(q)))
        }
        assertFalse(item.matches(searchKey("скрытая")))
        assertFalse(item.matches("8901"))
        assertTrue("зя" in storeKeys("Золотое Яблоко", "zolotoeyabloco.webp"))
    }

    @Test fun noPayloadOrStaleNumberLeaksFromQrOrNoCode() {
        val qr = WalletItem(local(1, "https://example.test/1234", "qr"), false)
        assertFalse(qr.matches("1234"))
        assertFalse(qr.matches("example"))
        assertEquals("QR-код", qr.caption)
        val none = WalletItem(local(2, "51234", "none"), false)
        assertFalse(none.matches("1234"))
        assertEquals("Без кода", none.caption)
    }

    @Test fun favoritesAreStableAcrossFilteringAndIdenticalNamesDoNotCollide() {
        val name = "Пятёрочка"
        val items = walletItems(listOf(local(1, "11111", name = name), local(2, "12222"), local(3, "13333", name = name)),
            listOf(99L, 3L, 2L, 3L))
        assertEquals(listOf(3L, 2L, 1L), items.map { it.card.id })
        assertEquals(listOf(true, true, false), items.map { it.favorite })
        assertEquals(2, items.count { it.card.name == name })
        assertEquals("•• 1111", items[2].caption)
        assertEquals(1L, items.single { it.matches("1111") }.card.id)
    }

    @Test fun noSyntheticCardsAndNoAccountAliases() {
        assertTrue(walletItems(emptyList(), listOf(1L, 3L)).isEmpty())
        val cards = listOf(local(5, "1234567890128", name = "Пятёрочка"),
            local(6, "5901234123457", name = "Магнит").copy(frontCoverPath = "cards/magnit.webp"))
        val items = walletItems(cards, emptyList())
        assertEquals(cards, items.map { it.card })
        assertTrue(items.none { it.matches(searchKey("X5 ID")) || it.matches(searchKey("Магнит ID")) })
        assertEquals(6L, items.single { it.matches("3457") }.card.id)
    }
}
