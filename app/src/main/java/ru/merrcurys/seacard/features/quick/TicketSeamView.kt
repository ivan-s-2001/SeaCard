package ru.merrcurys.seacard.features.quick

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.DashPathEffect
import android.view.View
import ru.merrcurys.seacard.core.design.wallet.WalletPalette

/** The plastic and the paper meet as one perforated, die-cut ticket. */
internal class TicketSeamView(context:Context):View(context){
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    var tone=WalletPalette.PANEL
        set(value){field=value;invalidate()}
    override fun onDraw(canvas:Canvas){
        val w=width.toFloat();val h=height.toFloat();val mid=h/2
        paint.style=Paint.Style.FILL;paint.pathEffect=null
        paint.color=tone;canvas.drawRect(0f,0f,w,mid,paint)
        paint.color=Color.WHITE;canvas.drawRect(0f,mid,w,h,paint)
        paint.color=0xFFDEDFE7.toInt();paint.strokeWidth=resources.displayMetrics.density
        paint.pathEffect=DashPathEffect(floatArrayOf(5f*resources.displayMetrics.density,5f*resources.displayMetrics.density),0f)
        canvas.drawLine(mid+4f,mid,w-mid-4f,mid,paint)
        paint.pathEffect=null;paint.color=WalletPalette.BG
        canvas.drawCircle(0f,mid,mid,paint);canvas.drawCircle(w,mid,mid,paint)
    }
}
