package ru.merrcurys.seacard.features.purchases
import org.junit.Assert.*
import org.junit.Test

class FiscalReceiptTest {
    private val qr="t=20270101T2045&s=125.50&fn=1234567890123456&i=0012&fp=1234567890&n=1"
    @Test fun exactMoneyFiscalKeyAndDate(){
        val r=FiscalReceipt.parse(qr)!!
        assertEquals(12550L,r.kopecks);assertEquals("1234567890123456:12:1234567890",r.key)
        assertEquals(2027,r.time.year);assertEquals(45,r.time.minute);assertEquals(12550L,r.netPurchase)
        assertEquals(r,FiscalReceipt.parse(qr.split('&').reversed().joinToString("&")))
    }
    @Test fun refundAndOtherOperations(){
        assertEquals(-12550L,FiscalReceipt.parse(qr.replace("n=1","n=2"))!!.netPurchase)
        assertEquals(0L,FiscalReceipt.parse(qr.replace("n=1","n=3"))!!.netPurchase)
    }
    @Test fun badDatesAmountsAndWrongQrAreRejected(){
        listOf("https://example.com",qr.replace("20270101","20270230"),qr.replace("125.50","125.501"),qr.replace("125.50","-1"),qr.replace("n=1","n=9"),qr+"&s=1",qr.replace("&fp=1234567890","")).forEach{assertNull(it,FiscalReceipt.parse(it))}
    }
}
