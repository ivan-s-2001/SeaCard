package ru.merrcurys.seacard.features.purchases

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.math.BigDecimal

/** Private local backup format, independent of the FNS electronic-receipt import. */
object ReceiptBackup {
    private val format=DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss")
    fun encode(rows:List<SavedReceipt>):String = JSONObject().put("version",1).put("receipts",JSONArray().apply{
        rows.forEach{r->
            put(JSONObject().put("fn",r.fiscal.fn).put("fd",r.fiscal.fd).put("fp",r.fiscal.fp)
                .put("time",r.fiscal.time.toString()).put("amount",r.fiscal.kopecks).put("operation",r.fiscal.operation)
                .put("shop",r.shop).put("lines",JSONArray(ReceiptImport.encodeLines(r.lines))))
        }
    }).toString()
    fun decode(value:String):List<SavedReceipt>{
        require(value.length<=20_000_000)
        val root=JSONObject(value);require(root.getInt("version")==1)
        val rows=root.getJSONArray("receipts");require(rows.length()<=10000)
        return (0 until rows.length()).map{i->
            val o=rows.getJSONObject(i)
            val date=LocalDateTime.parse(o.getString("time"))
            val fiscal=FiscalReceipt.parse("t="+date.format(format)+"&s="+BigDecimal.valueOf(o.getLong("amount"),2).toPlainString()+
                "&fn="+o.getString("fn")+"&i="+o.getString("fd")+"&fp="+o.getString("fp")+"&n="+o.getInt("operation"))
                ?:error("Некорректный чек")
            SavedReceipt(fiscal,o.optString("shop").take(100),ReceiptImport.decodeLines(o.getJSONArray("lines")))
        }
    }
}
