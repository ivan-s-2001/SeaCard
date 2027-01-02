package ru.merrcurys.seacard.core.design.wallet

import android.content.Context
import android.graphics.Color
import androidx.compose.runtime.*
import org.json.JSONObject

/** New illustrated cover variants never replace a saved card's original asset reference. */
data class MascotArt(val file:String,val material:MatteCardColors){
    val background get()=material.background
    val foreground get()=material.foreground
    val coverPath get()="cards-mascot/"+file
    val mascotPath get()="mascots/"+file
}
object MascotCatalog {
    @Volatile private var catalogue:Map<String,MascotArt>?=null
    fun enabled(context:Context)=true
    @Synchronized private fun entries(context:Context):Map<String,MascotArt>{
        catalogue?.let{return it}
        val result=runCatching {
            val root=JSONObject(context.assets.open("morekart/manifest.json").bufferedReader().use{it.readText()})
            val items=root.getJSONArray("items")
            buildMap {
                for(i in 0 until items.length()){
                    val row=items.getJSONObject(i)
                    val file=row.getString("file")
                    if(file.contains('/')||file.contains('\\')||!file.endsWith(".webp"))continue
                    val accent=Color.parseColor(row.getString("brandAccent"))
                    put(file,MascotArt(file,MatteCardColors.of(accent)))
                }
            }
        }.getOrElse{emptyMap()}
        catalogue=result
        return result
    }
    fun localCatalog(context:Context):Set<String> = entries(context).keys
    fun art(context:Context,originalPath:String?):MascotArt? {
        if(originalPath==null||!originalPath.startsWith("cards/"))return null
        return entries(context)[originalPath.removePrefix("cards/")]
    }
    fun cover(context:Context,originalPath:String,illustrated:Boolean=enabled(context)):String =
        if(illustrated)art(context,originalPath)?.coverPath?:originalPath else originalPath
}
@Composable fun rememberMascotStyle():Boolean = true
