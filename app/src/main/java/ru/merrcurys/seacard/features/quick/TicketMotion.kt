package ru.merrcurys.seacard.features.quick

import kotlin.math.roundToInt

/** A single reversible geometry timeline, with the paper growing from the same plastic face. */
internal data class TicketFrame(
    val x:Float,val y:Float,val scaleX:Float,val scaleY:Float,
    val clipHeight:Int,val backdrop:Float,val tools:Float,val alpha:Float,val elevation:Float
)
internal object TicketMotion {
    const val DISMISS_DP = 80
    const val RETURN_MS = 210
    const val ART_WAIT_MS = 180L
    fun openMillis(anchored: Boolean) = if (anchored) 320 else 200
    fun closeMillis(anchored: Boolean, progress: Float) =
        ((if (anchored) 260 else 170) * progress.coerceIn(0f, 1f)).roundToInt().coerceAtLeast(70)

    /** Follow the finger, then soften the overtravel past the release threshold. */
    fun dragOffset(distance: Float, threshold: Float): Float {
        val d = distance.coerceAtLeast(0f)
        return minOf(d, threshold) * .85f + (d - threshold).coerceAtLeast(0f) * .36f
    }

    private fun smooth(v:Float):Float { val p=v.coerceIn(0f,1f);return p*p*(3f-2f*p) }
    fun frame(progress:Float, width:Int, header:Int, total:Int, dx:Float, dy:Float,
              fromScaleX:Float, fromScaleY:Float, fromHeight:Int, anchored:Boolean):TicketFrame {
        val p=progress.coerceIn(0f,1f)
        val position=smooth(p)
        val reveal=smooth((p-.16f)/.84f)
        val visibleHeader=fromHeight.coerceIn(1,header)
        val plastic=visibleHeader+(header-visibleHeader)*position
        val clip=(plastic+(total-header)*reveal).roundToInt().coerceIn(1,total)
        // The entire surface shares one origin: the seam and the paper never jump.
        return TicketFrame(dx*(1-position),dy*(1-position),
            (fromScaleX+(1-fromScaleX)*position).coerceAtLeast(.01f),
            (fromScaleY+(1-fromScaleY)*position).coerceAtLeast(.01f),
            clip,if(anchored)smooth(p/.60f) else 1f,
            smooth((p-.40f)/.60f),if(anchored)1f else smooth(p/.42f),smooth(p))
    }
}
