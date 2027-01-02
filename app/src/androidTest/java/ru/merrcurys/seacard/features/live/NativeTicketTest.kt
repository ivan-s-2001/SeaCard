package ru.merrcurys.seacard.features.live

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import ru.merrcurys.seacard.features.quick.CardMotionOrigin
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.design.wallet.WalletGrid

/** Only synthetic codes in the test activity. Tests never open a real store account. */
@RunWith(AndroidJUnit4::class)
class NativeTicketTest {
    @get:Rule val ui = createComposeRule()

    private fun capture(name:String){
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        android.os.ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("screencap -p /sdcard/Download/seacard-$name.png")
        ).use{it.readBytes()}
    }
    private fun displayedValue(): String {
        val bitmap = ui.onNodeWithTag("live-qr").performScrollTo().assertIsDisplayed().captureToImage()
            .asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, h, pixels)))).text
    }

    @Test fun renderedCodeChangesOnRefreshAndMissingBalanceDisappears() {
        fun sample(temporary: String, balance: Double?) = LiveReader.decode(LiveShop.MAGNIT,
            JSONObject().put("state", "ready").put("identifier", "001122334455")
                .put("temporary", temporary).put("balance", balance)) as LiveReply.Code
        val first = sample("000001", 125.5)
        val second = sample("000002", null)
        ui.setContent {
            SeaCardTheme {
                var current by remember { mutableStateOf(first) }
                var starred by remember { mutableStateOf(false) }
                Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                    .padding(WalletGrid.Edge), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LiveTicket(LiveShop.MAGNIT, current, true, starred, favoriteAction={starred=!starred}) { current = second }
                }
            }
        }
        ui.onNodeWithTag("live-balance").performScrollTo().assertTextEquals("125,5").assertIsDisplayed()
        assertEquals("E001122334455T000001", displayedValue())
        val firstCode=ui.onNodeWithTag("live-qr").getUnclippedBoundsInRoot()
        val firstPaper=ui.onNodeWithTag("live-paper").getUnclippedBoundsInRoot()
        ui.onNodeWithTag("live-ticket").performScrollTo()
        val face=ui.onNodeWithTag("live-face").getUnclippedBoundsInRoot()
        val paper=ui.onNodeWithTag("live-paper").getUnclippedBoundsInRoot()
        val seam=ui.onNodeWithTag("live-seam").getUnclippedBoundsInRoot()
        assertEquals(face.bottom,paper.top)
        check(seam.top<face.bottom&&seam.bottom>paper.top)
        check(kotlin.math.abs(((seam.top.value+seam.bottom.value)/2f)-paper.top.value)<=1f)
        // The attached face must remain coloured right down to the seam,
        // with no white corner wedge above it or artificial coloured strip below it.
        val ticket=ui.onNodeWithTag("live-ticket")
        val bounds=ticket.getUnclippedBoundsInRoot()
        val pixels=ticket.captureToImage().asAndroidBitmap()
        val scale=pixels.width/(bounds.right.value-bounds.left.value)
        val y=((paper.top.value-bounds.top.value)*scale).toInt()
        val x=(2f*scale).toInt().coerceAtLeast(1)
        val above=pixels.getPixel(x,y-(13f*scale).toInt())
        val below=pixels.getPixel(x,y+(13f*scale).toInt())
        check(android.graphics.Color.red(above)-android.graphics.Color.green(above)>=8) {
            "White wedge above seam: "+Integer.toHexString(above)
        }
        check(android.graphics.Color.red(below)>=248&&android.graphics.Color.green(below)>=248&&android.graphics.Color.blue(below)>=248) {
            "Coloured strip below seam: "+Integer.toHexString(below)
        }
        capture("live-ticket")
        for (caption in listOf("☆ Избранное", "Обновить QR")) {
            val layouts=mutableListOf<TextLayoutResult>()
            ui.onNodeWithText(caption,useUnmergedTree=true).performScrollTo()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            check(layouts.isNotEmpty()) { "No text layout for $caption" }
            for(layout in layouts){
                check(layout.lineCount>0)
                check((0 until layout.lineCount).none{layout.isLineEllipsized(it)}) { "Text ellipsized: $caption" }
                check(layout.getLineEnd(layout.lineCount-1)==caption.length) { "Text truncated: $caption" }
                check(layout.getLineBottom(layout.lineCount-1)<=layout.size.height+1f) { "Vertical text overflow: $caption ${layout.size}" }
                check((0 until layout.lineCount).all{layout.getLineLeft(it)>=-1f&&layout.getLineRight(it)<=layout.size.width+1f}) {
                    "Horizontal text overflow: $caption ${layout.size}, lines=" + (0 until layout.lineCount).map { layout.getLineLeft(it) to layout.getLineRight(it) }
                }
            }
        }
        ui.onNodeWithText("☆ Избранное").performClick()
        ui.onNodeWithText("★ Избранное").assertIsDisplayed()
        ui.onNodeWithText("Обновить QR").performScrollTo().performClick()
        ui.onNodeWithTag("live-balance").assertDoesNotExist()
        ui.onNodeWithTag("live-qr").performScrollTo()
        assertEquals("E001122334455T000002", displayedValue())
        val secondCode=ui.onNodeWithTag("live-qr").getUnclippedBoundsInRoot()
        val secondPaper=ui.onNodeWithTag("live-paper").getUnclippedBoundsInRoot()
        assertEquals((firstCode.right-firstCode.left),(secondCode.right-secondCode.left))
        assertEquals((firstCode.bottom-firstCode.top),(secondCode.bottom-secondCode.top))
        assertEquals((firstPaper.bottom-firstPaper.top),(secondPaper.bottom-secondPaper.top))
        assertEquals(firstCode.top-firstPaper.top,secondCode.top-secondPaper.top)
    }
    @Test fun loadingAndFailureKeepTheSameTicketGeometry(){
        val ready=LiveReader.decode(LiveShop.MAGNIT,JSONObject().put("state","ready")
            .put("identifier","001122334455").put("temporary","000001").put("balance",12)) as LiveReply.Code
        val current=mutableStateOf<LiveReply.Code?>(null)
        val error=mutableStateOf<String?>(null)
        ui.setContent{
            SeaCardTheme {
                Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(WalletGrid.Edge)){
                    LiveTicket(LiveShop.MAGNIT,current.value,true,error=error.value){}
                }
            }
        }
        val loading=ui.onNodeWithTag("live-paper").getUnclippedBoundsInRoot()
        ui.onNodeWithTag("live-qr").assertDoesNotExist()
        capture("live-loading")
        ui.runOnIdle{current.value=ready}
        assertEquals("E001122334455T000001",displayedValue())
        val shown=ui.onNodeWithTag("live-paper").getUnclippedBoundsInRoot()
        assertEquals((loading.bottom-loading.top),(shown.bottom-shown.top))
        ui.runOnIdle{current.value=null;error.value="Нет соединения"}
        ui.onNodeWithText("Нет соединения").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("live-qr").assertDoesNotExist()
        val failed=ui.onNodeWithTag("live-paper").getUnclippedBoundsInRoot()
        assertEquals((shown.bottom-shown.top),(failed.bottom-failed.top))
    }

    @Test fun lentaTicketPreservesTheRetailerBarcodeInsteadOfQr() {
        val payload="P001122334455;SYNTHETIC-017"
        val code=LiveReader.decode(LiveShop.LENTA,JSONObject().put("state","ready")
            .put("payload",payload).put("validMs",17000).put("balance",0)) as LiveReply.Code
        ui.setContent{
            SeaCardTheme {
                Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(WalletGrid.Edge),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(16.dp)){
                    LiveTicket(LiveShop.LENTA,code,true){}
                }
            }
        }
        ui.onNodeWithTag("live-balance").performScrollTo().assertTextEquals("0").assertIsDisplayed()
        ui.onNodeWithContentDescription("Динамический штрихкод Лента").assertIsDisplayed()
        assertEquals(payload,displayedValue())
    }

    @Test fun liveMotionSettlesAndOnlyCommitsADeliberateDownwardDrag() {
        val code = LiveReader.decode(LiveShop.MAGNIT, JSONObject().put("state", "ready")
            .put("identifier", "001122334455").put("temporary", "000001")) as LiveReply.Code
        val closed = AtomicBoolean()
        lateinit var motion: LiveTicketMotion
        ui.setContent {
            SeaCardTheme {
                val density = LocalDensity.current.density
                val scope = rememberCoroutineScope()
                motion = remember { LiveTicketMotion(CardMotionOrigin(36, 380, 568, 351, 176), density) }
                LaunchedEffect(motion) { motion.open() }
                Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                    .padding(WalletGrid.Edge)) {
                    LiveTicket(LiveShop.MAGNIT, code, true, motion = motion,
                        close = { scope.launch { motion.close(true) { closed.set(true) } } }) {}
                }
            }
        }
        ui.waitUntil(10_000) { motion.interactive && motion.attachment == 1f }
        assertEquals("E001122334455T000001", displayedValue())
        ui.onNodeWithTag("live-face").performTouchInput {
            swipe(center, center + Offset(0f, 35.dp.toPx()))
        }
        ui.waitForIdle()
        check(!closed.get())
        ui.onNodeWithTag("live-face").performTouchInput { swipeLeft() }
        ui.waitForIdle()
        check(!closed.get())
        ui.onNodeWithTag("live-face").performTouchInput {
            swipe(Offset(center.x, 12.dp.toPx()), Offset(center.x, 142.dp.toPx()))
        }
        ui.waitUntil(10_000) { closed.get() }
        check(motion.background == 0f)
    }
}
