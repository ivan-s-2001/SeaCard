package ru.merrcurys.seacard.features.quick

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class TicketMotionTest {
    @Test fun exactEndpointsAndPaperNeverJumps() {
        for (height in listOf(70, 165, 230)) {
            val total=height+330
            val start=TicketMotion.frame(0f,320,height,total,8f,260f,.95f,1.05f,50,true)
            val end=TicketMotion.frame(1f,320,height,total,8f,260f,.95f,1.05f,50,true)
            assertEquals(50,start.clipHeight)
            assertEquals(total,end.clipHeight)
            assertEquals(260f,start.y,0.001f)
            assertEquals(0f,end.y,0.001f)
            assertEquals(1f,end.scaleY,0.001f)
            assertEquals(0f,start.backdrop,0.001f)
            assertEquals(1f,end.backdrop,0.001f)
            var last=start
            for (i in 1..240) {
                val next=TicketMotion.frame(i/240f,320,height,total,8f,260f,.95f,1.05f,50,true)
                assertTrue(next.clipHeight>=last.clipHeight)
                assertTrue(next.clipHeight-last.clipHeight<=5)
                assertTrue(abs(next.y-last.y)<3f)
                assertTrue(next.backdrop>=last.backdrop)
                assertTrue(next.tools>=last.tools)
                last=next
            }
        }
    }
    @Test fun reversibleAtAnyFrameAndFallbackDoesNotFlash() {
        val frames=(0..60).map{TicketMotion.frame(it/60f,280,148,420,0f,-165f,1f,1f,65,true)}
        for(i in frames.indices.reversed()) {
            assertEquals(frames[i],TicketMotion.frame(i/60f,280,148,420,0f,-165f,1f,1f,65,true))
        }
        val fallback=TicketMotion.frame(0f,280,148,420,0f,18f,1f,1f,148,false)
        assertEquals(0f,fallback.alpha,0.001f)
        assertEquals(1f,fallback.backdrop,0.001f)
        assertEquals(0f,fallback.tools,0.001f)
    }

    @Test fun fingerTrackingIsContinuousAndOvertravelIsDamped() {
        val threshold = 160f
        assertEquals(0f, TicketMotion.dragOffset(-10f, threshold), .001f)
        for (i in 1..900) {
            val step = TicketMotion.dragOffset(i.toFloat(), threshold) -
                TicketMotion.dragOffset(i - 1f, threshold)
            assertTrue(step > 0f && step < 1f)
            if (i > threshold) assertTrue(step < .5f)
        }
        for (anchored in listOf(true, false)) {
            assertTrue(TicketMotion.closeMillis(anchored, .35f) < TicketMotion.closeMillis(anchored, 1f))
            assertTrue(TicketMotion.closeMillis(anchored, 1f) < TicketMotion.openMillis(anchored))
        }
    }
}
