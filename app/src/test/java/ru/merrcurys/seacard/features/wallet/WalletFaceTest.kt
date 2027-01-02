package ru.merrcurys.seacard.features.wallet

import org.junit.Assert.*
import org.junit.Test
import ru.merrcurys.seacard.domain.entity.Card
import ru.merrcurys.seacard.features.live.LiveShop

class WalletFaceTest {
    private fun local(code: String, type: String) = WalletFace(
        Card(21, "Лента", code, type, 0, 0, 0, "cards/lenta.webp", null, "Запись")
    )

    @Test fun noPayloadOnTheFace() {
        assertEquals("•• 0128", local("1234567890128", "ean13").caption)
        assertEquals("QR-код", local("https://example.test/12345", "qr").caption)
        assertEquals("Без кода", local("0123456789", "none").caption)
        assertEquals("Штрихкод", local("XYZ12345678", "code128").caption)
        assertEquals("Data Matrix", local("XYZ12345678", "datamatrix").caption)
    }

    @Test fun twoCardsOfOneShopKeepDistinctActionsAndLabels() {
        val fixed = local("1234567890128", "ean13")
        val live = WalletFace(LiveShop.LENTA)
        assertEquals(fixed.name, live.name)
        assertNotEquals(fixed.key, live.key)
        assertNotEquals(fixed.caption, live.caption)
        assertFalse(live.square)
        assertEquals("Динамический код", live.caption)
        assertNull(live.card)
        assertTrue(WalletFace(LiveShop.X5).square)
        assertEquals("Динамический QR", WalletFace(LiveShop.X5).caption)
    }

    @Test fun previewMatchesSavedCardAndNeverRetainsRawPayload() {
        for (type in listOf("none", "qr", "code128", "aztec", "datamatrix")) {
            for (code in listOf("1234567890128", "AA-BB-CC")) {
                val draft = WalletFace.draft("Лента", type, code, 0, "cards/lenta.webp")
                val saved = local(code, type)
                assertEquals(saved.caption, draft.caption)
                assertEquals(saved.name, draft.name)
                assertEquals(saved.frontCoverPath, draft.frontCoverPath)
                assertFalse(draft.caption.contains(code))
                assertNull(draft.card)
                assertNull(draft.live)
            }
        }
    }
}
