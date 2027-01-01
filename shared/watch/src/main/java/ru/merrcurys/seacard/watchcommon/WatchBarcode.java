package ru.merrcurys.seacard.watchcommon;

import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.util.EnumMap;

public final class WatchBarcode {
    public static BitMatrix render(WatchCard c, int side) throws WriterException {
        if (side < 64 || side > 1024) throw new IllegalArgumentException("Invalid screen");
        BarcodeFormat format = WatchCard.format(c.type);
        boolean square = format == BarcodeFormat.QR_CODE || format == BarcodeFormat.AZTEC || format == BarcodeFormat.DATA_MATRIX;
        EnumMap<EncodeHintType,Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET,"UTF-8");
        // Preserve the quiet zone; never resample bars or modules to squeeze a code.
        if (format == BarcodeFormat.QR_CODE) {
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.MARGIN,4);
        } else if (format != BarcodeFormat.AZTEC && format != BarcodeFormat.DATA_MATRIX) {
            hints.put(EncodeHintType.MARGIN,10);
        }
        BitMatrix encoded = new MultiFormatWriter().encode(c.code,format,side,square ? side: Math.max(50,side/3),hints);
        if (encoded.getWidth() > side || encoded.getHeight() > side) throw new WriterException("Code too dense for watch");
        if (square && format != BarcodeFormat.QR_CODE) {
            int w=encoded.getWidth(), h=encoded.getHeight();
            int border=Math.max(2,side/30);
            if (w + 2*border > side || h+2*border > side) {
                encoded=new MultiFormatWriter().encode(c.code,format,side-2*border,side-2*border,hints);
                w=encoded.getWidth(); h=encoded.getHeight();
            }
            if (w+2*border > side || h+2*border > side) throw new WriterException("Code too dense for watch");
            BitMatrix padded=new BitMatrix(side,side);
            for (int y=0;y<h;y++) for (int x=0;x<w;x++) if(encoded.get(x,y)) padded.set(x+(side-w)/2,y+(side-h)/2);
            return padded;
        }
        return encoded;
    }
}
