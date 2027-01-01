package ru.merrcurys.seacard.wear;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import com.google.zxing.*;
import com.google.zxing.common.*;
import ru.merrcurys.seacard.watchcommon.*;

public class WearContractsTest {
    @Test public void exactStaticDataRetained() throws Exception {
        WatchCard card=new WatchCard(1,"Тест, \"магазин\"","00012345","code128");
        WatchPayload snapshot=new WatchPayload(20270101L,Arrays.asList(card));
        WatchPayload decoded=WatchPayload.decode(snapshot.encode());
        assertEquals(20270101L,decoded.version);
        assertEquals(card.name,decoded.cards.get(0).name);
        assertEquals(card.code,decoded.cards.get(0).code);
        assertEquals(card.type,decoded.cards.get(0).type);
        assertEquals(0,WatchPayload.decode(new WatchPayload(20270102L,Collections.emptyList()).encode()).cards.size());
        try { new WatchPayload(1,Arrays.asList(card,card)); fail("accepted duplicates"); } catch(IllegalArgumentException expected){}
        try { WatchPayload.decode(new byte[WatchPayload.MAX_BYTES+1]); fail("accepted oversized"); }catch(IllegalArgumentException expected){}
        try { WatchPayload.decode("{\"schema\":2,\"revision\":1,\"cards\":[]}".getBytes(StandardCharsets.UTF_8));fail("accepted unknown schema"); }catch(IllegalArgumentException expected){}
        try { new WatchCard(1,"Missing","123","none");fail("accepted unsupported format"); }catch(IllegalArgumentException expected){}
    }

    @Test public void catimaExportEscapesAndPreservesCode() throws Exception {
        WatchCard card=new WatchCard(1,"Магазин, \"Один\"","00012345","code128");
        String csv=CatimaExport.csv(Collections.singletonList(card));
        assertTrue(csv.contains("\"Магазин, \"\"Один\"\"\""));
        assertTrue(csv.contains("\"00012345\",\"00012345\",CODE_128,UTF-8"));
        ByteArrayOutputStream stream=new ByteArrayOutputStream();
        CatimaExport.writeZip(stream,Collections.singletonList(card));
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(stream.toByteArray()))) {
            assertEquals("catima.csv",zip.getNextEntry().getName());
            ByteArrayOutputStream data=new ByteArrayOutputStream(); byte[] buffer=new byte[512]; int n;
            while((n=zip.read(buffer))!=-1)data.write(buffer,0,n);
            assertEquals(csv,new String(data.toByteArray(),StandardCharsets.UTF_8));assertNull(zip.getNextEntry());
        }
    }

    @Test public void codesDecodeOnCompactWatchScreens() throws Exception {
        WatchCard[] cards={
            new WatchCard(1,"A","ABC-0123","qr"),
            new WatchCard(2,"B","5901234123457","ean13"),
            new WatchCard(3,"C","ABC123","code128"),
            new WatchCard(4,"D","Test123","datamatrix"),
            new WatchCard(5,"E","Test123","aztec")
        };
        for(WatchCard c:cards) for(int side:new int[]{160,240,320}) {
            BitMatrix m=WatchBarcode.render(c,side);
            assertTrue(m.getWidth()<=side&&m.getHeight()<=side);
            int[] p=new int[m.getWidth()*m.getHeight()];
            for(int i=0;i<p.length;i++)p[i]=m.get(i%m.getWidth(),i/m.getWidth())?0xFF000000:0xFFFFFFFF;
            BinaryBitmap input=new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(m.getWidth(),m.getHeight(),p)));
            Result result=new MultiFormatReader().decode(input,Collections.singletonMap(DecodeHintType.POSSIBLE_FORMATS,Collections.singletonList(WatchCard.format(c.type))));
            assertEquals(c.type,c.code,result.getText());
            assertEquals(WatchCard.format(c.type),result.getBarcodeFormat());
        }
    }
}
