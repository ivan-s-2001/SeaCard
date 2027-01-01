package ru.merrcurys.seacard.domain.loyalty.api

import org.json.JSONArray
import org.json.JSONObject

/** Client-side fields confirmed in public LULS7FVr3.js and DrXXMJ5d4.js.
 * No assumed private user data or real POST is used by tests.
 */
data class MagnitCategory(val id:String,val title:String,val value:String,val selected:Boolean,internal val wireId:Any)
data class MagnitCategorySnapshot(val items:List<MagnitCategory>,val limit:Int,val observedAtMillis:Long) {
    val availableCount:Int get()=(limit-items.count{it.selected}).coerceAtLeast(0)
    fun bodyForSelection(ids:List<String>,now:Long):String? {
        if(now<observedAtMillis||now-observedAtMillis>300_000||ids.isEmpty()||ids.distinct().size!=ids.size||ids.size>availableCount)return null
        val selected=ids.map{id->items.firstOrNull{it.id==id&&!it.selected}?:return null}
        return JSONObject().put("categoryIds",JSONArray().apply{selected.forEach{put(it.wireId)}}).toString()
    }
}
object MagnitCategoryCodec {
    fun decode(raw:String,now:Long):MagnitCategorySnapshot?=runCatching{
        val json=JSONObject(raw)
        val limit=json.getInt("limit")
        require(limit in 0..100)
        val accepted=mutableSetOf<String>()
        val groups=json.optJSONArray("acceptedCategories")?:JSONArray()
        for(i in 0 until groups.length()){
            val group=groups.getJSONObject(i).optJSONArray("categories")?:continue
            for(j in 0 until group.length()){
                val c=group.getJSONObject(j)
                if(c.optString("status")=="manual_accept")accepted.add(c.get("id").toString())
            }
        }
        val rows=json.getJSONArray("categories")
        require(rows.length()<=1000)
        val items=(0 until rows.length()).map{i->
            val row=rows.getJSONObject(i)
            val id=row.get("id")
            require(id is String||id is Number)
            val title=row.getString("name").trim()
            require(title.isNotEmpty()&&title.length<=240)
            MagnitCategory(id.toString(),title,row.optString("value"),id.toString() in accepted,id)
        }
        require(items.map{it.id}.distinct().size==items.size)
        // If accepted IDs are missing from the list, no POST is allowed until refreshed.
        require(accepted.all{a->items.any{it.id==a}})
        MagnitCategorySnapshot(items,limit,now)
    }.getOrNull()
}
class MagnitCategoryApi(private val engine:LoyaltyRestEngine) {
    suspend fun fetch(now:Long=System.currentTimeMillis()):Pair<ApiResult,MagnitCategorySnapshot?> {
        val result=engine.execute(MagnitApi.categories)
        val snapshot=(result as? ApiResult.Success)?.let{MagnitCategoryCodec.decode(it.body,now)}
        return if(result is ApiResult.Success&&snapshot==null)ApiResult.Failure(ApiFailure.INVALID_RESPONSE) to null else result to snapshot
    }
    suspend fun select(snapshot:MagnitCategorySnapshot,ids:List<String>,consent:MutationConsent,now:Long=System.currentTimeMillis()):ApiResult {
        val body=snapshot.bodyForSelection(ids,now)?:return ApiResult.Failure(ApiFailure.REJECTED)
        val result=engine.execute(MagnitApi.chooseCategories,body,consent)
        return if(result is ApiResult.Success&&result.body.trim()=="null")ApiResult.Failure(ApiFailure.INVALID_RESPONSE,result.status) else result
    }
}
