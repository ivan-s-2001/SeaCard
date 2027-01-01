package ru.merrcurys.seacard.domain.loyalty.api

import org.json.JSONObject
import org.json.JSONArray
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.text.NumberFormat
import java.util.Locale
import ru.merrcurys.seacard.domain.loyalty.LoyaltyOffer
import ru.merrcurys.seacard.domain.loyalty.LoyaltyCoupon

/** Public frontend schema, not a live authenticated response. D_89jQwX4.js
 * stores GET /v3/user/balance directly as bonuses; totalPointBalance is at root. */
object MagnitBalanceCodec {
    fun decode(raw:String):BigDecimal?=runCatching {
        val value=JSONObject(raw).get("totalPointBalance")
        require(value is Number || value is String)
        val amount=value.toString().toBigDecimal()
        require(amount.abs()<=BigDecimal("1000000000000")&&amount.scale()<=18&&amount.scale()>=-18)
        amount.setScale(2,RoundingMode.FLOOR)
    }.getOrNull()
    fun label(value:BigDecimal):String=NumberFormat.getNumberInstance(Locale.forLanguageTag("ru-RU")).apply {
        minimumFractionDigits=0;maximumFractionDigits=2
    }.format(value)
}
data class MagnitCouponRecord(val coupon:LoyaltyCoupon,internal val wireId:Any)
data class MagnitCouponSnapshot(val items:List<MagnitCouponRecord>,val observedAtMillis:Long) {
    fun bodyForFavorite(id:String,favorite:Boolean,now:Long):String? {
        if(now<observedAtMillis||now-observedAtMillis>300_000)return null
        val row=items.firstOrNull{it.coupon.id==id&&it.coupon.favorite!=favorite}?:return null
        return JSONObject().put("favoriteId",row.wireId).put("favorite",favorite).toString()
    }
}
private fun safeId(value:Any):String {
    require(value is String||value is Number)
    return value.toString().also{require(it.isNotBlank()&&it.length<=128&&it.none(Char::isISOControl))}
}
private fun title(row:JSONObject):String=row.getString("title").trim().also {
    require(it.isNotBlank()&&it.length<=500&&it.none(Char::isISOControl))
}
private fun plainDescription(row:JSONObject)=row.optString("description","").take(1500).replace(Regex("[\\p{Cntrl}&&[^\\n\\t]]")," ")
/** zXLJKSj54.js => coupons[], favoriteId, favorite, expirationDate;
 * C0UnEg7P4.js => title, description. Never read or return couponCode. */
object MagnitCouponCodec {
    fun decode(raw:String,now:Long):MagnitCouponSnapshot?=runCatching {
        val rows=JSONObject(raw).getJSONArray("coupons")
        require(rows.length()<=1000)
        val entries=(0 until rows.length()).map { i ->
            val row=rows.getJSONObject(i);val wireId=row.get("favoriteId");val id=safeId(wireId)
            val date=row.optString("expirationDate").takeIf{it.isNotBlank()}?.let{LocalDate.parse(it).toString()}
            require(row.get("favorite") is Boolean)
            MagnitCouponRecord(LoyaltyCoupon(id,title(row),plainDescription(row),row.getBoolean("favorite"),date),wireId)
        }
        require(entries.map{it.coupon.id}.distinct().size==entries.size)
        MagnitCouponSnapshot(entries,now)
    }.getOrNull()
}
/** Public C4saifga4.js list root offers[]; C0KhfpJJ4.js item.id/item.title. */
object MagnitOfferCodec {
    fun decode(raw:String):List<LoyaltyOffer>?=runCatching{
        val rows=JSONObject(raw).getJSONArray("offers")
        require(rows.length()<=1000)
        (0 until rows.length()).map { i ->
            val row=rows.getJSONObject(i)
            LoyaltyOffer(safeId(row.get("id")),title(row),"")
        }.also{require(it.map{r->r.id}.distinct().size==it.size)}
    }.getOrNull()
}
