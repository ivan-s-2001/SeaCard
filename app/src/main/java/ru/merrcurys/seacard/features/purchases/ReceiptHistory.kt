package ru.merrcurys.seacard.features.purchases

import java.time.YearMonth
import ru.merrcurys.seacard.features.wallet.searchKey

/** The total is always for the visible receipts. A product match selects its entire receipt. */
internal class ReceiptHistory(receipts: List<SavedReceipt>, month: YearMonth?, query: String) {
    private val key = searchKey(query)
    val rows = receipts.filter { receipt ->
        (month == null || YearMonth.from(receipt.fiscal.time) == month) &&
            (key.isEmpty() || key in searchKey(receipt.shop) || receipt.lines.any { key in searchKey(it.name) })
    }
    val paid = rows.sumOf { if (it.fiscal.operation == 1) it.fiscal.kopecks else 0L }
    val returned = rows.sumOf { if (it.fiscal.operation == 2) it.fiscal.kopecks else 0L }
    val total = paid - returned
    val hasOtherOperations = rows.any { it.fiscal.operation !in 1..2 }
}

internal fun receiptMonths(receipts: List<SavedReceipt>) =
    receipts.map { YearMonth.from(it.fiscal.time) }.distinct().sortedDescending()
