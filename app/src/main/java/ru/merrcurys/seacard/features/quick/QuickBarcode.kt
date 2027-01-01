package ru.merrcurys.seacard.features.quick
import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

object QuickBarcode {
    fun format(type: String): BarcodeFormat? = when (type.lowercase()) {
        "qr" -> BarcodeFormat.QR_CODE
        "ean13" -> BarcodeFormat.EAN_13
        "ean8" -> BarcodeFormat.EAN_8
        "code128", "barcode" -> BarcodeFormat.CODE_128
        "code39" -> BarcodeFormat.CODE_39
        "code93" -> BarcodeFormat.CODE_93
        "upca" -> BarcodeFormat.UPC_A
        "upce" -> BarcodeFormat.UPC_E
        "itf" -> BarcodeFormat.ITF
        "codabar" -> BarcodeFormat.CODABAR
        "datamatrix" -> BarcodeFormat.DATA_MATRIX
        "aztec" -> BarcodeFormat.AZTEC
        "pdf417" -> BarcodeFormat.PDF_417
        else -> null
    }
    fun matrix(code: String, type: String, requestedSide: Int): BitMatrix? {
        val f = format(type) ?: return null
        if (code.isBlank() || code.length > 4096 || requestedSide < 120) return null
        val side = requestedSide.coerceAtMost(1440)
        val square = f in setOf(BarcodeFormat.QR_CODE, BarcodeFormat.AZTEC, BarcodeFormat.DATA_MATRIX)
        val border = if (f == BarcodeFormat.AZTEC || f == BarcodeFormat.DATA_MATRIX) (side / 24).coerceAtLeast(4) else 0
        val hints = mutableMapOf<EncodeHintType, Any>(EncodeHintType.CHARACTER_SET to "UTF-8")
        if (f == BarcodeFormat.QR_CODE) {
            hints[EncodeHintType.MARGIN] = 4; hints[EncodeHintType.ERROR_CORRECTION] = ErrorCorrectionLevel.M
        } else if (border == 0) hints[EncodeHintType.MARGIN] = 10
        return runCatching {
            val maxHeight = if (square) side - 2*border else (side / 3).coerceAtLeast(100)
            val m = MultiFormatWriter().encode(code, f, side - 2*border, maxHeight, hints)
            if (m.width + 2*border > side || m.height + 2*border > side) return null
            if (border == 0) m else BitMatrix(side, side).apply {
                val dx = (side - m.width)/2; val dy = (side - m.height)/2
                for (y in 0 until m.height) for (x in 0 until m.width) if (m[x,y]) set(x+dx,y+dy)
            }
        }.getOrNull()
    }
    fun bitmap(code: String, type: String, side: Int): Bitmap? {
        val m = matrix(code,type,side) ?: return null
        val pixels = IntArray(m.width*m.height) { p ->
            if (m[p % m.width,p / m.width]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        return Bitmap.createBitmap(pixels,m.width,m.height, Bitmap.Config.ARGB_8888)
    }
}
