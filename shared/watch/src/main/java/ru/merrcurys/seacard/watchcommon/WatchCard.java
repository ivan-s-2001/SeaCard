package ru.merrcurys.seacard.watchcommon;

import com.google.zxing.BarcodeFormat;
import java.util.Locale;

public final class WatchCard {
    public final long id;
    public final String name, code, type;

    public WatchCard(long id, String name, String code, String type) {
        this.id = id;
        this.name = name;
        this.code = code;
        this.type = type.toLowerCase(Locale.ROOT);
        if (id <= 0 || name.trim().isEmpty() || name.length() > 100 || code.trim().isEmpty() || code.length() > 512 || format(this.type) == null)
            throw new IllegalArgumentException("Invalid static card");
    }

    public static BarcodeFormat format(String type) {
        switch (type.toLowerCase(Locale.ROOT)) {
            case "qr": return BarcodeFormat.QR_CODE;
            case "ean13": return BarcodeFormat.EAN_13;
            case "ean8": return BarcodeFormat.EAN_8;
            case "barcode": case "code128": return BarcodeFormat.CODE_128;
            case "code39": return BarcodeFormat.CODE_39;
            case "code93": return BarcodeFormat.CODE_93;
            case "upca": return BarcodeFormat.UPC_A;
            case "upce": return BarcodeFormat.UPC_E;
            case "itf": return BarcodeFormat.ITF;
            case "codabar": return BarcodeFormat.CODABAR;
            case "datamatrix": return BarcodeFormat.DATA_MATRIX;
            case "aztec": return BarcodeFormat.AZTEC;
            case "pdf417": return BarcodeFormat.PDF_417;
            default: return null;
        }
    }
}
