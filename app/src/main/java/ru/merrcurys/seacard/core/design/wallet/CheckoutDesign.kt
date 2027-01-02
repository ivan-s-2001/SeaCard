package ru.merrcurys.seacard.core.design.wallet

/**
 * One physical ticket, independent of how its code is obtained.
 * The native static checkout and Compose live checkout use the same dp metrics.
 * White paper is intentional (scanner contrast), even in dark mode.
 */
internal object CheckoutDesign {
    const val EDGE = 18
    const val MAX_CONTENT = 560
    const val TOP = 8
    const val BOTTOM = 12
    const val GAP = 12
    const val SMALL_GAP = 8
    const val SEAM = 22
    const val PAPER_PADDING = 16
    const val META_HEIGHT = 44
    const val ACTION_RADIUS = 18
    const val CARD_RADIUS = 24
    const val ELEVATION = 3
    val PAPER = 0xFFFFFFFF.toInt()
    val PAPER_INK = 0xFF202024.toInt()
    val PAPER_MUTED = 0xFF64646D.toInt()

    fun compact(height:Int,scale:Float)=height<520||scale>1.3f
    fun edge(width:Int)=maxOf(EDGE,(width-MAX_CONTENT)/2+EDGE)
    fun contentWidth(width:Int)=(width-2*edge(width)).coerceAtLeast(1)
    fun faceHeight(width:Float,compact:Boolean=false)=if(compact)124f else (width/1.62f).coerceIn(148f,232f)
    fun actionTextSize(width:Int,scale:Float)=if(width<=340&&scale>=1.15f)13f else 14f
    fun actionHeight(scale:Float)=when{scale>2f->96;scale>1.5f->76;scale>1.15f->56;else->52}
    fun paperHeight(square:Boolean,screenHeight:Int,faceHeight:Int,compact:Boolean):Int{
        val ideal=if(square)310 else 208
        if(compact)return ideal
        val remaining=screenHeight-faceHeight-244
        return minOf(ideal,remaining.coerceAtLeast(if(square)218 else 170))
    }
}
