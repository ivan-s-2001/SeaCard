package ru.merrcurys.seacard.features.quick

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.DashPathEffect
import android.view.View
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import ru.merrcurys.seacard.core.design.wallet.Bg
import ru.merrcurys.seacard.core.design.wallet.WalletPalette

/** One transparent seam, centred precisely on the boundary of the card and paper.
 * Do not paint a second flat strip: it breaks the card gradient and creates wedges.
 */
internal class TicketSeamPainter {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    fun draw(canvas:Canvas,width:Float,height:Float,density:Float,background:Int){
        if(width<=0f||height<=0f)return
        val radius=height/2f
        paint.style=Paint.Style.FILL;paint.pathEffect=null
        paint.color=background
        canvas.drawCircle(0f,radius,radius,paint)
        canvas.drawCircle(width,radius,radius,paint)
        paint.color=0xFFDEDFE7.toInt();paint.strokeWidth=density
        paint.style=Paint.Style.STROKE
        paint.pathEffect=DashPathEffect(floatArrayOf(5f*density,5f*density),0f)
        if(width>2*(radius+4f*density))
            canvas.drawLine(radius+4f*density,radius,width-radius-4f*density,radius,paint)
        paint.pathEffect=null;paint.style=Paint.Style.FILL
    }
}
internal class TicketSeamView(context:Context):View(context){
    private val painter=TicketSeamPainter()
    override fun onDraw(canvas:Canvas){
        painter.draw(canvas,width.toFloat(),height.toFloat(),resources.displayMetrics.density,WalletPalette.BG)
    }
}
@Composable
internal fun TicketSeam(modifier:Modifier=Modifier){
    val painter=remember{TicketSeamPainter()}
    val background=Bg.toArgb()
    ComposeCanvas(modifier){
        drawIntoCanvas{painter.draw(it.nativeCanvas,size.width,size.height,density,background)}
    }
}
