package ru.merrcurys.seacard.features.purchases

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class ReceiptLine(val name:String,val quantity:String,val kopecks:Long,val unitKopecks:Long?=null)
data class DetailedReceipt(val fiscal:FiscalReceipt,val shop:String,val lines:List<ReceiptLine>)

/** Local import of recognizable fiscal receipt JSON (no login or private endpoint). */
object ReceiptImport {
    private val timeFormat=DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss")
    fun read(text:String):List<DetailedReceipt>{
        require(text.length<=2_000_000)
        val root=JSONTokener(text).nextValue()
        val candidates=when(root){
            is JSONArray -> root
            is JSONObject -> root.optJSONArray("receipts")?:JSONArray().put(root)
            else -> error("JSON")
        }
        require(candidates.length() in 1..500)
        return (0 until candidates.length()).mapNotNull{ i->runCatching{
            val obj=candidates.getJSONObject(i)
            val receipt=obj.optJSONObject("document")?.optJSONObject("receipt")?:obj.optJSONObject("receipt")?:obj
            val date=LocalDateTime.parse(receipt.getString("dateTime").take(19))
            val amount=receipt.getLong("totalSum");require(amount>=0)
            val qr="t="+date.format(timeFormat)+"&s="+java.math.BigDecimal.valueOf(amount,2).toPlainString()+
                "&fn="+receipt.get("fiscalDriveNumber").toString()+"&i="+receipt.get("fiscalDocumentNumber").toString()+
                "&fp="+receipt.get("fiscalSign").toString()+"&n="+receipt.getInt("operationType")
            val fiscal=FiscalReceipt.parse(qr)?:error("fiscal")
            val lines=decodeLines(receipt.getJSONArray("items"));require(lines.isNotEmpty())
            DetailedReceipt(fiscal,receipt.optString("user","").trim().take(100),lines)
        }.getOrNull()}
    }
    fun decodeLines(array:JSONArray):List<ReceiptLine>{
        require(array.length() in 0..1000)
        return (0 until array.length()).map{ i->
            val o=array.getJSONObject(i)
            val name=o.getString("name").trim().take(250);require(name.isNotEmpty())
            val q=o.optString("quantity","1");require(q.length<=30&&q.toBigDecimalOrNull()?.signum()==1)
            val sum=o.getLong("sum");require(sum>=0)
            ReceiptLine(name,q,sum,if(o.has("price")&&!o.isNull("price"))o.getLong("price").takeIf{it>=0} else null)
        }
    }
    fun encodeLines(lines:List<ReceiptLine>):String=JSONArray().apply{lines.forEach{line->put(JSONObject().put("name",line.name).put("quantity",line.quantity).put("sum",line.kopecks).apply{line.unitKopecks?.let{price->put("price",price)}})}}.toString()
}
