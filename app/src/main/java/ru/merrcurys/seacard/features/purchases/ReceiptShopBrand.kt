package ru.merrcurys.seacard.features.purchases

import ru.merrcurys.seacard.core.utils.CoverNames
import java.util.Locale

internal data class ReceiptShopBrand(val file:String,val name:String) {
    companion object {
        fun normalize(s:String)=s.lowercase(Locale.ROOT).replace('ё','е').replace(Regex("[^\\p{L}\\p{N}]+")," ").trim().replace(Regex("^(ооо|ао|пао|ип) "),"")
        fun match(shop:String): ReceiptShopBrand? {
            val key=normalize(shop)
            if(key.isBlank())return null
            val alias=when(key){"агроторг"->"pyaterochka.webp";"торговый дом перекресток","тд перекресток"->"perekrestok.webp";"тандер"->"magnit.webp";else->null}
            val file=alias?:CoverNames.coverNameMap.entries.firstOrNull{normalize(it.value)==key}?.key?:return null
            return ReceiptShopBrand(file,CoverNames.coverNameMap[file]?:shop)
        }
    }
}
