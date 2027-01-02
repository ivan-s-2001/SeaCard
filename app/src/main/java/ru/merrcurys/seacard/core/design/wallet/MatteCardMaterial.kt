package ru.merrcurys.seacard.core.design.wallet

import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.roundToInt

/** Approved material palette. It is intentionally independent of night mode:
 * the same physical card remains recognisable in the light and dark wallets.
 */
data class MatteCardColors(val accent:Int,val background:Int,val foreground:Int,val arc:Int,val rim:Int) {
    companion object {
        private val PAPER=0xFFFAFAFB.toInt()
        private val DARK_INK=0xFF17171B.toInt()
        fun mix(a:Int,b:Int,amount:Double):Int {
            fun shift(n:Int)=(((a ushr n and 255)*(1-amount)+(b ushr n and 255)*amount).roundToInt()).coerceIn(0,255)
            return 0xFF000000.toInt() or (shift(16) shl 16) or (shift(8) shl 8) or shift(0)
        }
        fun of(accent:Int):MatteCardColors {
            val bg=mix(accent,PAPER,.89)
            val requested=mix(accent,DARK_INK,.68)
            val fg=if(contrast(bg,requested)>=4.5)requested else WalletPalette.cardForeground(bg)
            return MatteCardColors(accent,bg,fg,mix(accent,PAPER,.66),mix(accent,bg,.82))
        }
        fun contrast(a:Int,b:Int):Double {
            val l=WalletPalette.luminance(a);val r=WalletPalette.luminance(b)
            return (maxOf(l,r)+.05)/(minOf(l,r)+.05)
        }
    }
}

/** One material for Compose card faces and the Android ticket header. No bitmap decode in the draw path. */
private class MattePainter(private val colors:MatteCardColors) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val arc=Path().apply {
        moveTo(470f,-70f);cubicTo(266f,-70f,262f,135f,318f,215f)
        cubicTo(358f,282f,305f,397f,395f,465f)
        lineTo(670f,465f);lineTo(670f,-70f);close()
    }
    private val contour=Path().apply {
        moveTo(483f,-40f);cubicTo(324f,-35f,312f,123f,357f,203f)
        cubicTo(401f,282f,343f,403f,428f,441f)
    }
    private val shadow=RadialGradient(432f,320f,108f,intArrayOf((colors.accent and 0xffffff) or 0x30000000,colors.accent and 0xffffff),null,Shader.TileMode.CLAMP).apply {
        setLocalMatrix(Matrix().apply{setScale(1f,.14f,432f,320f)})
    }
    private val gradient=RadialGradient(462f,133f,480f,colors.arc,colors.background,Shader.TileMode.CLAMP)
    fun draw(canvas:AndroidCanvas,width:Float,height:Float,compact:Boolean=false) {
        if(width<=0||height<=0)return
        val save=canvas.save()
        canvas.scale(width/600f,height/381f)
        paint.style=Paint.Style.FILL;paint.alpha=255;paint.shader=null
        paint.color=colors.background;canvas.drawRect(0f,0f,600f,381f,paint)
        paint.shader=gradient;canvas.drawPath(arc,paint);paint.shader=null
        paint.color=colors.accent;paint.alpha=56;paint.style=Paint.Style.STROKE;paint.strokeWidth=1.5f
        canvas.drawPath(contour,paint)
        if(!compact){paint.style=Paint.Style.FILL;paint.alpha=255;paint.shader=shadow;canvas.drawOval(324f,305f,540f,335f,paint);paint.shader=null}
        paint.color=colors.accent;paint.style=Paint.Style.STROKE;paint.alpha=255;paint.strokeWidth=5f;paint.strokeCap=Paint.Cap.ROUND
        val markerY=18f // keep the accent above the text at both card widths
        canvas.drawLine(36f,markerY,73f,markerY,paint)
        paint.style=Paint.Style.FILL;paint.strokeCap=Paint.Cap.BUTT
        canvas.restoreToCount(save)
    }
}

@Composable
fun MatteCardBackground(colors:MatteCardColors,modifier:Modifier=Modifier,compact:Boolean=false) {
    val painter=remember(colors){MattePainter(colors)}
    Canvas(modifier){drawIntoCanvas{painter.draw(it.nativeCanvas,size.width,size.height,compact)}}
}

/** Same painter used for the top segment of the QR paper ticket. */
class MatteCardHeaderDrawable(colors:MatteCardColors,private val radius:Float,private val compact:Boolean=false):Drawable() {
    private val painter=MattePainter(colors)
    private val clip=Path()
    private fun outlinePath():Path=clip.apply {
        reset()
        addRoundRect(RectF(bounds),floatArrayOf(radius,radius,radius,radius,0f,0f,0f,0f),Path.Direction.CW)
    }
    override fun draw(canvas:AndroidCanvas) {
        val save=canvas.save();canvas.clipPath(outlinePath());canvas.translate(bounds.left.toFloat(),bounds.top.toFloat())
        painter.draw(canvas,bounds.width().toFloat(),bounds.height().toFloat(),compact)
        canvas.restoreToCount(save)
    }
    override fun getOutline(outline:Outline) { @Suppress("DEPRECATION") outline.setConvexPath(outlinePath()) }
    override fun setAlpha(alpha:Int) {}
    override fun setColorFilter(colorFilter:ColorFilter?) {}
    @Deprecated("Deprecated in Android")
    override fun getOpacity()=PixelFormat.TRANSLUCENT
}
