package ru.merrcurys.seacard.features.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import ru.merrcurys.seacard.core.design.wallet.CheckoutDesign
import ru.merrcurys.seacard.features.quick.CardMotionOrigin
import ru.merrcurys.seacard.features.quick.TicketMotion
import kotlin.math.roundToInt

/** Coordinates only. A refresh replaces the code in place and never replays the entrance. */
internal class LiveTicketMotion(source: CardMotionOrigin?, private val density: Float) {
    private val progress = Animatable(0f)
    private var origin by mutableStateOf(source)
    private var geometry by mutableStateOf<Geometry?>(null)
    private data class Geometry(val x: Float, val y: Float, val width: Int, val height: Int, val header: Int)
    private val ready = CompletableDeferred<Unit>()
    var closing by mutableStateOf(false)
        private set
    val interactive get() = !closing && progress.value == 1f
    fun imageReady() { ready.complete(Unit) }

    val frame by derivedStateOf {
        val box = geometry ?: return@derivedStateOf null
        val start = origin
        TicketMotion.frame(progress.value, box.width, box.header, box.height,
            start?.let { it.x - box.x } ?: 0f, start?.let { it.y - box.y } ?: 18f * density,
            start?.let { it.width.toFloat() / box.width } ?: 1f,
            start?.let { it.height.toFloat() / box.header } ?: 1f,
            start?.let { (box.header * it.visibleHeight.toFloat() / it.height).roundToInt() } ?: box.header,
            start != null)
    }
    val visibleFraction get() = (frame?.clipHeight?.toFloat()?.div(geometry?.header ?: 1) ?: 0f).coerceIn(0f, 1f)
    val attachment get() = (((frame?.clipHeight ?: 0) - (geometry?.header ?: 0)) /
        (CheckoutDesign.SEAM * density)).coerceIn(0f, 1f)
    val background get() = frame?.let { if (origin != null) it.backdrop else it.alpha } ?: 0f

    suspend fun open() {
        if (origin != null && withTimeoutOrNull(TicketMotion.ART_WAIT_MS) { ready.await() } == null) origin = null
        if (!closing) progress.animateTo(1f, tween(TicketMotion.openMillis(origin != null), easing = LinearEasing))
    }

    suspend fun close(returnToSource: Boolean, done: () -> Unit) {
        if (closing) return
        closing = true
        if (progress.value == 1f && !returnToSource) origin = null
        if (progress.value > 0f) {
            progress.animateTo(0f, tween(TicketMotion.closeMillis(origin != null, progress.value), easing = LinearEasing))
        }
        done()
    }


    fun measure(header: Int): Modifier = Modifier.onGloballyPositioned {
        val point = it.positionInWindow()
        if (it.size.width > 0 && it.size.height > 0) {
            geometry = Geometry(point.x, point.y, it.size.width, it.size.height, header)
        }
    }

    fun layer(): Modifier = Modifier.graphicsLayer {
        val f = frame
        transformOrigin = TransformOrigin(0f, 0f)
        translationX = f?.x ?: 0f
        translationY = f?.y ?: 0f
        scaleX = f?.scaleX ?: 1f
        scaleY = f?.scaleY ?: 1f
        alpha = f?.alpha ?: 0f
    }.drawWithContent {
        val f = frame
        if (f != null) {
            if (f.clipHeight >= size.height) drawContent()
            else clipRect(bottom = f.clipHeight.toFloat()) { this@drawWithContent.drawContent() }
        }
    }
}

internal fun Modifier.ticketTools(motion: LiveTicketMotion?) = if (motion == null) this else graphicsLayer {
    alpha = motion.frame?.tools ?: 0f
    translationY = 10.dp.toPx() * (1f - alpha)
}
