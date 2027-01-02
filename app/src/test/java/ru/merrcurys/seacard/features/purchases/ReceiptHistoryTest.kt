package ru.merrcurys.seacard.features.purchases

import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class ReceiptHistoryTest {
    private fun receipt(date: String, shop: String, amount: Long, operation: Int = 1, product: String? = null) =
        SavedReceipt(FiscalReceipt("1234567890123456", date, "1", LocalDateTime.parse(date), amount, operation),
            shop, listOfNotNull(product?.let { ReceiptLine(it, "2", 1500L) }))

    private val rows = listOf(
        receipt("2026-12-31T23:59","Пятёрочка",10899, product = "Чай зелёный"),
        receipt("2027-01-01T00:00","Пятёрочка",3099,2),
        receipt("2027-01-01T00:05","Магнит",9800),
        receipt("2027-01-02T18:00","Сервис",4100,3),
        receipt("2027-01-02T19:00","Сервис",4100,4)
    )
    @Test fun totalsUseOnlyVisibleRowsAndRespectYearBoundary() {
        val months = receiptMonths(rows)
        assertEquals(listOf(YearMonth.of(2027,1), YearMonth.of(2026,12)), months)
        assertEquals(17600L, ReceiptHistory(rows,null,"").total)
        val january = ReceiptHistory(rows,months.first(),"")
        assertEquals(6701L, january.total)
        assertEquals(3099L, january.returned)
        assertTrue(january.hasOtherOperations)
        assertEquals(-3099L, ReceiptHistory(rows,months.first(),"пятерочка").total)
    }
    @Test fun itemSearchSelectsTheWholeReceiptAndCombinesWithMonth() {
        assertEquals(10899L, ReceiptHistory(rows,null,"Чай зеленый").total)
        assertTrue(ReceiptHistory(rows,YearMonth.of(2027,1),"зелёный").rows.isEmpty())
        assertEquals(0L, ReceiptHistory(emptyList(),null,"").total)
    }
}
