package ru.merrcurys.seacard.features.wallet

import org.junit.Assert.*
import org.junit.Test
import ru.merrcurys.seacard.domain.entity.Card

class WalletSearchTest {
    private fun local(id: Long, code: String, type: String = "ean13", name: String = "Моя карта") =
        Card(id, name, code, type, 0, 0, 0, "cards/pyaterochka.webp", null, "Скрытая заметка")

    @Test fun namesAndStoreAliasesUseTheSameIndex() {
        val item = WalletItem(WalletFace.Local(local(1, "1234567890128")), false)
        for (q in listOf(" мОЯ   КАРТа ", "пятерочка", "ПЯТЁРКА", "x5", "х-5", "5ка", "pyaterochka", "0128")) {
            assertTrue(q, item.matches(searchKey(q)))
        }
        assertFalse(item.matches(searchKey("скрытая")))
        assertFalse(item.matches("8901"))
        assertTrue("зя" in storeKeys("Золотое Яблоко", "zolotoeyabloco.webp"))
    }

    @Test fun noPayloadOrStaleNumberLeaksFromQrOrNoCode() {
        val qr = WalletItem(WalletFace.Local(local(1, "https://example.test/1234", "qr")), false)
        assertFalse(qr.matches("1234"))
        assertFalse(qr.matches("example"))
        assertEquals("QR-код", qr.caption)
        val none = WalletItem(WalletFace.Local(local(2, "51234", "none")), false)
        assertFalse(none.matches("1234"))
        assertEquals("Без кода", none.caption)
    }

    @Test fun favoritesAreStableAcrossFilteringAndIdenticalNamesDoNotCollide() {
        val online = OnlineWalletCard.X5_PYATEROCHKA
        val items = walletItems(listOf(local(1,"11111",name = online.title), local(2,"12222"), local(3,"13333")),
            listOf(99L, 3L, 2L, 3L), setOf(online.name, "MAGNIT"), setOf(online.name))
        assertEquals(listOf("local:3","local:2","linked:X5_PYATEROCHKA","local:1","linked:MAGNIT"), items.map { it.face.key })
        assertEquals(listOf(true,true,true,false,false), items.map { it.favorite })
        assertEquals(2, items.count { it.face.name == online.title })
        assertEquals("Онлайн", items[2].caption)
        assertEquals("•• 1111", items[3].caption)
        assertEquals("local:1", items.single { it.matches("1111") }.face.key)
    }
}
