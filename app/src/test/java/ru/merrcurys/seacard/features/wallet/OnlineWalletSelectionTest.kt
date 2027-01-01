package ru.merrcurys.seacard.features.wallet
import org.junit.Assert.*
import org.junit.Test
import ru.merrcurys.seacard.features.loyalty.OfficialLoyalty

class OnlineWalletSelectionTest {
    @Test fun oneX5LoginAddsBothStorefrontShortcutsWithoutDuplicates(){
        val expected=setOf("X5_PYATEROCHKA","X5_PEREKRESTOK")
        assertEquals(expected,OnlineWalletSelection.add(emptySet(),OfficialLoyalty.X5))
        assertEquals(expected,OnlineWalletSelection.add(expected,OfficialLoyalty.X5))
        assertEquals(expected+"MAGNIT",OnlineWalletSelection.add(expected,OfficialLoyalty.MAGNIT))
        assertTrue(OnlineWalletCard.entries.filter{it.name in expected}.all{it.provider==OfficialLoyalty.X5})
    }
    @Test fun linkedFacesUseOrdinaryVisualFieldsAndDistinctIdentity(){
        val faces=OnlineWalletCard.entries.map{WalletFace.Linked(it)}
        assertEquals(3,faces.map{it.key}.distinct().size)
        assertTrue(faces.all{it.type=="qr"&&it.frontCoverPath.startsWith("cards/")})
        assertEquals("Пятёрочка",faces.first().name)
        assertEquals("Магнит",faces.last().name)
        assertEquals("cards/magnit.webp",faces.last().frontCoverPath)
    }
    @Test fun legacyEntryMigratesButRemovedStoreDoesNotReappear(){
        assertEquals(setOf("X5_PYATEROCHKA","X5_PEREKRESTOK","MAGNIT"),OnlineWalletSelection.normalize(setOf("X5","MAGNIT","unknown")))
        assertEquals(setOf("X5_PEREKRESTOK"),OnlineWalletSelection.normalize(setOf("X5_PEREKRESTOK")))
    }
}
