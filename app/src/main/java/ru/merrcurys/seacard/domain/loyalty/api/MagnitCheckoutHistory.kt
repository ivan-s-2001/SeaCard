package ru.merrcurys.seacard.domain.loyalty.api

import org.json.JSONObject
import org.json.JSONArray
import java.time.OffsetDateTime
import java.time.LocalDateTime
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import ru.merrcurys.seacard.domain.loyalty.*

private fun idOf(value:Any):String {
    require(value is Number||value is String)
    return value.toString().also{require(it.length in 1..128&&it.none(Char::isISOControl))}
}
private fun display(value:Any):String{
    require(value is String||value is Number)
    return value.toString().trim().also{require(it.length in 1..500&&it.none(Char::isISOControl))}
}

/** CJY7D2_h3.js and 1KjUyuMo4.js confirm identifiers[]/identifierNo.
 * Only masked labels are returned. The card number itself is not a scannable code. */
object MagnitCardListCodec {
    fun decode(raw:String):List<LoyaltyCardSummary>?=runCatching{
        val rows=JSONObject(raw).getJSONArray("identifiers")
        require(rows.length()<=100)
        (0 until rows.length()).map{i->
            val row=rows.getJSONObject(i)
            val number=display(row.get("identifierNo"))
            require(Regex("[0-9]{6,32}").matches(number))
            LoyaltyCardSummary(idOf(row.get("id")),"Карта Магнит Плюс","•••• "+number.takeLast(4))
        }.also{require(it.map{r->r.id}.distinct().size==it.size)}
    }.getOrNull()
}

/** Public client consumes a server-issued OTP value, not a local seed.
 * It caches the already issued code for five minutes. We use a deliberately
 * shorter 60-second display window and require an independently granted CARD capability.
 * This is a conservative client lifetime, not a promise of cashier acceptance. */
object MagnitCheckoutCodec {
    fun decode(raw:String,issuedAt:Long):CheckoutCode?=runCatching{
        val r=JSONObject(raw)
        val identifier=display(r.get("identifier"));val otp=display(r.get("totp"))
        require(Regex("[0-9]{6,32}").matches(identifier))
        require(Regex("[0-9]{4,12}").matches(otp))
        require(issuedAt>0&&issuedAt<Long.MAX_VALUE-60_000)
        CheckoutCode("E"+identifier+"T"+otp,"qr",CodeKind.DYNAMIC,issuedAt+60_000)
    }.getOrNull()
}

private val dateFormat=DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
private fun dateLabel(value:Any):String {
    if(value is Number){
        val millis=value.toLong()
        require(millis in 946684800000L..4102444800000L)
        return Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).format(dateFormat)+" UTC"
    }
    val raw=display(value)
    return runCatching{OffsetDateTime.parse(raw).format(dateFormat)}
        .getOrElse{LocalDateTime.parse(raw).format(dateFormat)}
}
private fun amounts(row:JSONObject,key:String):List<String>{
    val rows=row.optJSONArray(key)?:return emptyList()
    require(rows.length()<=100)
    return (0 until rows.length()).mapNotNull{i->
        val entry=rows.getJSONObject(i)
        val value=entry.opt("value")?.takeUnless{it==JSONObject.NULL}?:return@mapNotNull null
        display(value).takeUnless{it=="0"}
    }
}
/** C5AlOIkq3.js uses monthlyTotals[].transactions[], nextPage; DowENuJF3.js
 * displays date, header, money[].value and bonusChanges[].value.
 * They are display strings, not necessarily rubles; never infer currency. */
object MagnitOperationsCodec {
    fun decode(raw:String,page:Int):LoyaltyHistoryPage?=runCatching{
        val root=JSONObject(raw);val groups=root.getJSONArray("monthlyTotals")
        require(groups.length()<=120)
        val operations=mutableListOf<LoyaltyOperation>()
        for(i in 0 until groups.length()){
            val rows=groups.getJSONObject(i).getJSONArray("transactions")
            require(rows.length()<=1000&&operations.size+rows.length()<=5000)
            for(j in 0 until rows.length()){
                val row=rows.getJSONObject(j)
                val upstream=row.opt("id")?.takeUnless{it==JSONObject.NULL}?.let(::idOf)
                val id=upstream?:"page-$page-month-$i-operation-$j"
                operations.add(LoyaltyOperation(id,display(row.get("header")),dateLabel(row.get("date")),
                    amounts(row,"money"),amounts(row,"bonusChanges")))
            }
        }
        val next=root.optInt("nextPage",0).takeIf{it>page&&it<=1000}
        LoyaltyHistoryPage(operations.distinctBy{it.id},next!=null,next)
    }.getOrNull()
}
