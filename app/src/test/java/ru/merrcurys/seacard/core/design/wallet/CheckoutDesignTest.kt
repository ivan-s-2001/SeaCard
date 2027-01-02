package ru.merrcurys.seacard.core.design.wallet

import org.junit.Assert.*
import org.junit.Test

class CheckoutDesignTest {
    @Test fun phoneAndTabletUseTheSameCardSizing(){
        assertEquals(284,CheckoutDesign.contentWidth(320))
        assertEquals(354,CheckoutDesign.contentWidth(390))
        assertEquals(524,CheckoutDesign.contentWidth(800))
        assertEquals(284f/1.62f,CheckoutDesign.faceHeight(284f),0.01f)
        assertEquals(232f,CheckoutDesign.faceHeight(524f),0.01f)
    }
    @Test fun geometryIsStableAndReadableAcrossSizes(){
        for(w in 280..850 step 10)for(h in 420..1000 step 20){
            val compact=CheckoutDesign.compact(h,1f)
            val face=CheckoutDesign.faceHeight(CheckoutDesign.contentWidth(w).toFloat(),compact)
            val square=CheckoutDesign.paperHeight(true,h,face.toInt(),compact)
            val linear=CheckoutDesign.paperHeight(false,h,face.toInt(),compact)
            assertTrue(square in 218..310)
            assertTrue(linear in 170..208)
            assertTrue(square>linear)
            assertTrue(square-CheckoutDesign.META_HEIGHT-2*CheckoutDesign.PAPER_PADDING>=140)
        }
        assertEquals(13f,CheckoutDesign.actionTextSize(320,1.2f),0.01f)
        assertEquals(14f,CheckoutDesign.actionTextSize(390,1f),0.01f)
        assertTrue(CheckoutDesign.compact(800,1.4f))
        assertTrue(CheckoutDesign.actionHeight(1.2f)>CheckoutDesign.actionHeight(1f))
        assertTrue(CheckoutDesign.actionHeight(2.1f)>CheckoutDesign.actionHeight(1.6f))
    }
}
