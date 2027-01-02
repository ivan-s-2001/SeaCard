package ru.merrcurys.seacard.features.purchases
import org.junit.Assert.*
import org.junit.Test

class ReceiptImportTest {
    private val valid="""{"document":{"receipt":{"fiscalDriveNumber":"1234567890123456","fiscalDocumentNumber":12,"fiscalSign":1234567890,"dateTime":"2027-01-01T20:45:00","totalSum":12550,"operationType":1,"user":"Тестовый магазин","items":[{"name":"Молоко","quantity":1,"sum":12550}]}}}"""
    @Test fun importKeepsExactFiscalAndItems(){
        val r=ReceiptImport.read(valid).single()
        assertEquals(12550L,r.fiscal.kopecks);assertEquals("Молоко",r.lines.single().name)
        assertEquals("1234567890123456:12:1234567890",r.fiscal.key)
        assertEquals(r.lines,ReceiptImport.decodeLines(org.json.JSONArray(ReceiptImport.encodeLines(r.lines))))
    }
    @Test fun invalidRecordsDoNotInventItems(){
        assertTrue(ReceiptImport.read(valid.replace("12550,","-1,")).isEmpty())
        assertTrue(ReceiptImport.read("{}").isEmpty())
    }

    @Test fun singlePurchaseRejectsWrongBatchOperationAndTime() {
        val fiscal = ReceiptImport.read(valid).single().fiscal
        assertEquals("Тестовый магазин", ReceiptImport.forPurchase(valid, fiscal).shop)
        val invalid = listOf("[$valid,$valid]", valid.replace("12550,", "12551,"),
            valid.replace("20:45:", "20:44:"), valid.replace("Type\":1", "Type\":2"),
            valid.replace("1234567890123456", "1234567890123457"))
        invalid.forEach { assertTrue(runCatching { ReceiptImport.forPurchase(it, fiscal) }.isFailure) }
    }
}
