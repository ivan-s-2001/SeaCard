package ru.merrcurys.seacard.domain.loyalty.api

import org.json.JSONObject
import ru.merrcurys.seacard.domain.loyalty.LoyaltyCardSummary
import ru.merrcurys.seacard.domain.loyalty.CashbackCategory
import java.math.BigDecimal

enum class X5Chain(val code:String){PYATEROCHKA("D"),PEREKRESTOK("S")}
/** Evidence is the publicly shipped X5 web manifest and route UI modules.
 * Actual server loaders require a valid session; these codecs are not a login method. */
object X5PublicPayloadCodecs {
    fun cards(raw:String):List<LoyaltyCardSummary>?=runCatching{
        val response=JSONObject(raw)
        require(response.getInt("status")==200)
        val rows=response.getJSONArray("data");require(rows.length()<=100)
        (0 until rows.length()).map{i->
            val row=rows.getJSONObject(i);val number=row.get("cardNo").toString()
            require(Regex("[0-9]{6,32}").matches(number))
            val name=row.getString("cardName").trim()
            require(name.isNotEmpty()&&name.length<=200&&name.none(Char::isISOControl))
            LoyaltyCardSummary("x5-card-$i",name,"•••• "+number.takeLast(4))
        }
    }.getOrNull()
    /** CardDetailsPopup reads balanceResponse.data.balance. Do not assume a missing value is zero. */
    fun balance(raw:String):BigDecimal?=runCatching{
        val response=JSONObject(raw)
        require(!response.optBoolean("error",false))
        response.getJSONObject("data").get("balance").toString().toBigDecimal().also{
            require(it.abs()<=BigDecimal("1000000000000")&&it.scale()<=18&&it.scale()>=-18)
        }
    }.getOrNull()
    data class CategorySelection(val items:List<CashbackCategory>,val limit:Int,val used:Int)
    fun selectedCategories(raw:String,chain:X5Chain):CategorySelection?=runCatching{
        val r=JSONObject(raw).getJSONObject("data").getJSONObject(chain.code)
        val limit=r.getInt("countCategory");val used=r.getInt("countFactCategory")
        require(limit in 0..100&&used in 0..limit)
        val rows=r.getJSONArray("category");require(rows.length()<=500)
        val items=(0 until rows.length()).map{i->
            val row=rows.getJSONObject(i);val id=row.get("goodsGroupUID").toString();val name=row.getString("name")
            require(id.isNotBlank()&&id.length<=128&&name.isNotBlank()&&name.length<=500)
            // Percent may differ between physical and virtual cards. Do not guess its display.
            CashbackCategory(id,name,"",true)
        }
        CategorySelection(items.distinctBy{it.id},limit,used)
    }.getOrNull()
}
