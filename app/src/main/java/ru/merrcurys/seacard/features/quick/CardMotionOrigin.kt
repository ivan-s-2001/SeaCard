package ru.merrcurys.seacard.features.quick

import android.content.Intent
import kotlin.math.roundToInt

/** Coordinates only, never card data. The visible header height is separate from the full plastic. */
data class CardMotionOrigin(val x:Int,val y:Int,val width:Int,val height:Int,val visibleHeight:Int){
    fun valid()=width in 24..4000&&height in 24..4000&&visibleHeight in 1..height&&x in -4000..4000&&y in -4000..6000
    fun writeTo(intent:Intent)=intent.putExtra(KEY,intArrayOf(x,y,width,height,visibleHeight))
    companion object{
        private const val KEY="wallet_card_motion_origin"
        fun from(intent:Intent):CardMotionOrigin?=intent.getIntArrayExtra(KEY)?.takeIf{it.size==5}?.let{CardMotionOrigin(it[0],it[1],it[2],it[3],it[4])}?.takeIf{it.valid()}
        fun of(x:Float,y:Float,width:Int,height:Int,visibleHeight:Float)=
            if(!x.isFinite()||!y.isFinite()||!visibleHeight.isFinite())null else CardMotionOrigin(x.roundToInt(),y.roundToInt(),width,height,visibleHeight.roundToInt().coerceIn(1,height.coerceAtLeast(1))).takeIf{it.valid()}
    }
}
