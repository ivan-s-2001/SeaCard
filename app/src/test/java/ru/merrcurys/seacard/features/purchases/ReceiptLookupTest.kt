package ru.merrcurys.seacard.features.purchases
import org.junit.Assert.*
import org.junit.Test

class ReceiptLookupTest {
    private val fiscal=FiscalReceipt.parse("t=20270101T2045&s=125.50&fn=1234567890123456&i=12&fp=1234567890&n=1")!!
    private val response="""{"code":1,"data":{"json":{"fiscalDriveNumber":"1234567890123456","fiscalDocumentNumber":12,"fiscalSign":1234567890,"dateTime":"2027-01-01T20:45:45","totalSum":12550,"operationType":1,"user":"ООО Агроторг","items":[{"name":"Молоко","quantity":2,"price":5000,"sum":10000},{"name":"Хлеб","quantity":1,"price":2550,"sum":2550}]}}}"""
    @Test fun lookupDecodesItemsPriceAndIdentity(){
        val r=ReceiptLookup.decode(response,fiscal)
        assertEquals(2,r.lines.size);assertEquals("Молоко",r.lines[0].name);assertEquals("2",r.lines[0].quantity);assertEquals(5000L,r.lines[0].unitKopecks ?: -1L);assertEquals(10000L,r.lines[0].kopecks)
        assertEquals(r.lines,ReceiptImport.decodeLines(org.json.JSONArray(ReceiptImport.encodeLines(r.lines))))
        assertEquals(fiscal,FiscalReceipt.parse(ReceiptLookup.raw(fiscal)))
    }
    @Test fun mismatchedAndIncompleteResponsesRejected(){
        listOf(response.replace("12550","12551"),response.replace("1234567890,","1234567891,"),response.replace("20:45:45","20:46:00"),"{\"code\":2}","{\"code\":1}").forEach{assertTrue(runCatching{ReceiptLookup.decode(it,fiscal)}.isFailure)}
    }
    @Test fun exportedResponseAndNetworkUseTheSameChecks() {
        assertEquals(ReceiptLookup.decode(response, fiscal), ReceiptImport.forPurchase(response, fiscal))
        assertTrue(ReceiptImport.read(response.replace("\"code\":1", "\"code\":0")).isEmpty())
    }

    @Test fun matchedBrandsAndUnknownKeepIdentity(){
        assertEquals("pyaterochka.webp",ReceiptShopBrand.match("ООО «Агроторг»")?.file)
        assertEquals("magnit.webp",ReceiptShopBrand.match("АО Тандер")?.file)
        assertEquals("lenta.webp",ReceiptShopBrand.match("Лента")?.file)
        assertNull(ReceiptShopBrand.match("Магазин у дома"));assertNull(ReceiptShopBrand.match("Магнитное поле"))
    }
}
