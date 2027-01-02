package ru.merrcurys.seacard.features.purchases

data class SavedReceipt(val fiscal:FiscalReceipt,val shop:String,val lines:List<ReceiptLine> = emptyList())
