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

    @Test fun barcodeRoundTripsOriginalValueAndSymbology() {
        val cases=listOf("qr" to "Тест: 12345", "ean13" to "5901234123457",
            "ean8" to "12345670", "code128" to "CARD-0123456", "code39" to "ABCD1234",
            "datamatrix" to "DM12345", "aztec" to "AZ12345")
        for((type,code) in cases) {
            for(side in listOf(320,480,1080)) {
                val m=requireNotNull(QuickBarcode.matrix(code,type,side)) { type }
                assertTrue(m.width<=side && m.height<=side)
                val px=IntArray(m.width*m.height) { p -> if(m[p%m.width,p/m.width]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
                val image=BinaryBitmap(HybridBinarizer(RGBLuminanceSource(m.width,m.height,px)))
                val result=MultiFormatReader().decode(image,mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(QuickBarcode.format(type))))
                assertEquals(type,code,result.text)
                assertEquals(QuickBarcode.format(type),result.barcodeFormat)
            }
        }
        assertNull(QuickBarcode.matrix("1234","none",320))
        assertNull(QuickBarcode.matrix("","qr",320))
        assertNull(QuickBarcode.matrix("1234","ean13",320))
        assertNull(QuickBarcode.matrix("1234","qr",100))
    }
}
