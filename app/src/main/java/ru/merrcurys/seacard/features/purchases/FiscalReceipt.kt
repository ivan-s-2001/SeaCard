package ru.merrcurys.seacard.features.purchases

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.math.BigDecimal

/** Russian KKT QR records are fiscal references, not the contents of the receipt. */
data class FiscalReceipt(val fn:String,val fd:String,val fp:String,val time:LocalDateTime,val kopecks:Long,val operation:Int){
    val key:String get()="$fn:$fd:$fp"
    val netPurchase:Long get()=when(operation){1->kopecks;2->-kopecks;else->0L}
    val operationLabel:String get()=when(operation){1->"Покупка";2->"Возврат покупки";3->"Расход";else->"Возврат расхода"}
    companion object {
        private val formats=listOf("uuuuMMdd'T'HHmm","uuuuMMdd'T'HHmmss").map{DateTimeFormatter.ofPattern(it).withResolverStyle(ResolverStyle.STRICT)}
        fun parse(input:String):FiscalReceipt?=runCatching{
            require(input.length in 20..512)
            val fields=linkedMapOf<String,String>()
            for(part in input.trim().split('&')){
                val pair=part.split('=',limit=2);require(pair.size==2&&pair[0] !in fields)
                fields[pair[0]]=pair[1]
            }
            require(fields.keys.containsAll(listOf("t","s","fn","i","fp","n")))
            val fn=fields.getValue("fn");val fd=fields.getValue("i");val fp=fields.getValue("fp")
            require(fn.matches(Regex("[0-9]{16}"))&&fd.matches(Regex("[0-9]{1,10}"))&&fp.matches(Regex("[0-9]{1,10}")))
            require(fd.toLong()>0&&fp.toLong()<=4294967295L)
            val time=formats.firstNotNullOfOrNull{runCatching{LocalDateTime.parse(fields.getValue("t"),it)}.getOrNull()}?:error("date")
            val sum=fields.getValue("s");require(sum.matches(Regex("[0-9]{1,10}(\\.[0-9]{1,2})?")))
            val kopecks=BigDecimal(sum).movePointRight(2).longValueExact()
            val n=fields.getValue("n").toInt();require(n in 1..4)
            FiscalReceipt(fn,fd.toLong().toString(),fp.toLong().toString(),time,kopecks,n)
        }.getOrNull()
    }
}
