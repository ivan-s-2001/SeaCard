package ru.merrcurys.seacard.features.purchases

import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class ReceiptBackupTest {
    @Test fun purchasesReturnsAndEmptyLinesRoundTrip(){
        val t=LocalDateTime.parse("2027-01-02T12:00:00")
        val rows=listOf(
            SavedReceipt(FiscalReceipt("1234567890123456","12","34",t,15000,1),"Магазин"),
            SavedReceipt(FiscalReceipt("1234567890123456","13","35",t,3000,2),"Магазин",listOf(ReceiptLine("Хлеб","1",3000)))
        )
        assertEquals(rows,ReceiptBackup.decode(ReceiptBackup.encode(rows)))
        assertEquals(emptyList<SavedReceipt>(),ReceiptBackup.decode(ReceiptBackup.encode(emptyList())))
    }
    @Test fun invalidFormatRejected(){
        assertTrue(runCatching{ReceiptBackup.decode("{\"version\":2,\"receipts\":[]}")}.isFailure)
    }
}
