package ru.merrcurys.seacard
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import ru.merrcurys.seacard.core.barcode.generateBarcodeBitmap
@RunWith(AndroidJUnit4::class)
class OriginalBarcodeTest {
 @Test fun originalEncoderPreservesCodeAndFormat(){
   val cases=listOf(Triple("qr","Тест: 12345",BarcodeFormat.QR_CODE),Triple("ean13","5901234123457",BarcodeFormat.EAN_13),Triple("ean8","12345670",BarcodeFormat.EAN_8),Triple("code128","CARD-0123456",BarcodeFormat.CODE_128),Triple("code39","ABCD1234",BarcodeFormat.CODE_39),Triple("datamatrix","DM12345",BarcodeFormat.DATA_MATRIX),Triple("aztec","AZ12345",BarcodeFormat.AZTEC))
   for((type,code,format) in cases){
     val bmp=requireNotNull(generateBarcodeBitmap(code,type)); val m=32;val w=bmp.width+2*m;val h=bmp.height+2*m;val px=IntArray(w*h){-1};bmp.getPixels(px,m*w+m,w,0,0,bmp.width,bmp.height)
     val result=MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w,h,px))),mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(format)))
     assertEquals(code,result.text);assertEquals(format,result.barcodeFormat);bmp.recycle()
   }
   assertNull(generateBarcodeBitmap("","qr"));assertNull(generateBarcodeBitmap("123","none"))
 }
}
