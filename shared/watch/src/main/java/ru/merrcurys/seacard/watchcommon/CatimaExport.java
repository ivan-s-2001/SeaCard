package ru.merrcurys.seacard.watchcommon;

import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.List;
import java.util.zip.*;

// Catima backup v1 CSV format, compatible with the public Catima importer schema,
// https://github.com/CatimaLoyalty/Android (GPLv3+).
public final class CatimaExport {
    private static String quote(String s) { return "\"" + s.replace("\"","\"\"") + "\""; }
    public static String csv(List<WatchCard> cards) {
        StringBuilder out=new StringBuilder("_id,store,note,cardid,barcodeid,barcodetype,barcodeencoding\r\n");
        int id=1;
        for (WatchCard c:cards) {
            out.append(id++).append(',').append(quote(c.name)).append(",\"\",")
                .append(quote(c.code)).append(',').append(quote(c.code)).append(',')
                .append(WatchCard.format(c.type).name()).append(",UTF-8\r\n");
        }
        return out.toString();
    }
    public static void writeZip(OutputStream out,List<WatchCard> cards) throws IOException {
        try(ZipOutputStream zip=new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("catima.csv"));
            zip.write(csv(cards).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }
}
