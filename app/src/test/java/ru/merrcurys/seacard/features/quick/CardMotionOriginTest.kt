package ru.merrcurys.seacard.features.quick
import org.junit.Assert.*
import org.junit.Test
class CardMotionOriginTest {
    @Test fun exposedSlotAndFullPlasticRemainSeparate(){
        val origin=CardMotionOrigin.of(18f,250f,354,218,72f)!!
        assertEquals(218,origin.height);assertEquals(72,origin.visibleHeight)
        assertTrue(origin.valid())
        assertEquals(218,CardMotionOrigin.of(18f,250f,354,218,300f)!!.visibleHeight)
    }
    @Test fun invalidGeometryDoesNotTriggerTransition(){
        assertNull(CardMotionOrigin.of(Float.NaN,20f,354,218,72f))
        assertNull(CardMotionOrigin.of(18f,20f,0,218,72f))
        assertFalse(CardMotionOrigin(0,0,100,100,101).valid())
    }
}
