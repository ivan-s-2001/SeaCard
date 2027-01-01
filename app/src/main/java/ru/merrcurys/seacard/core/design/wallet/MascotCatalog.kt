package ru.merrcurys.seacard.core.design.wallet

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import org.json.JSONObject

/** New illustrated cover variants never replace a saved card's original asset reference. */
data class MascotArt(val file:String,val background:Int,val foreground:Int){
    val coverPath get()="cards-mascot/"+file
    val mascotPath get()="mascots/"+file
}
object MascotCatalog {
    private const val PREFS="settings"
    private const val KEY="mascot_card_style"
    @Volatile private var catalogue:Map<String,MascotArt>?=null
    private fun prefs(context:Context)=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
    fun enabled(context:Context)=prefs(context).getBoolean(KEY,true)
    fun setEnabled(context:Context,enabled:Boolean){prefs(context).edit().putBoolean(KEY,enabled).apply()}
    fun observe(context:Context,update:(Boolean)->Unit):SharedPreferences.OnSharedPreferenceChangeListener {
        val listener=SharedPreferences.OnSharedPreferenceChangeListener { _,key->if(key==KEY)update(enabled(context)) }
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
        return listener
    }
    fun unobserve(context:Context,listener:SharedPreferences.OnSharedPreferenceChangeListener){prefs(context).unregisterOnSharedPreferenceChangeListener(listener)}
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
                    val bg=Color.parseColor(row.getString("background"))
                    val preferred=runCatching{Color.parseColor(row.getString("foreground"))}.getOrElse{WalletPalette.cardForeground(bg)}
                    val l1=WalletPalette.luminance(bg);val l2=WalletPalette.luminance(preferred)
                    // Bold 20sp+ headlines may use the approved palette if contrast is at least 3:1.
                    val contrast=(maxOf(l1,l2)+0.05)/(minOf(l1,l2)+0.05)
                    val fg=if(contrast>=3.0)preferred else WalletPalette.cardForeground(bg)
                    put(file,MascotArt(file,bg,fg))
                }
            }
        }.getOrElse{emptyMap()}
        catalogue=result
        return result
    }
    fun art(context:Context,originalPath:String?):MascotArt? {
        if(originalPath==null||!originalPath.startsWith("cards/"))return null
        return entries(context)[originalPath.removePrefix("cards/")]
    }
    fun cover(context:Context,originalPath:String,illustrated:Boolean=enabled(context)):String =
        if(illustrated)art(context,originalPath)?.coverPath?:originalPath else originalPath
}
@Composable fun rememberMascotStyle():Boolean {
    val context=LocalContext.current
    var style by remember(context){mutableStateOf(MascotCatalog.enabled(context))}
    DisposableEffect(context){
        val listener=MascotCatalog.observe(context){style=it}
        onDispose{MascotCatalog.unobserve(context,listener)}
    }
    return style
}
