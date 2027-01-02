package ru.merrcurys.seacard.features.quick

import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import org.junit.Assert.*
import org.junit.Test

class QuickUxTest {
    @Test fun favoritesNormalizeAndBound() {
        assertEquals(listOf(7L,2L,5L,1L),QuickFavorites.parse("7,2,7,-4,abc,5,1,100"))
        assertEquals(listOf(8L,7L,2L,5L),QuickFavorites.next(listOf(7,2,5,1),8))
        assertEquals(listOf(2L,5L),QuickFavorites.next(listOf(7,2,5),7))
        assertEquals(emptyList<Long>(),QuickFavorites.parse(null))
    }

}
