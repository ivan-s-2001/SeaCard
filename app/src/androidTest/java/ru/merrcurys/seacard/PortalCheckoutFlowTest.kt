package ru.merrcurys.seacard

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.features.loyalty.*

@RunWith(AndroidJUnit4::class)
class PortalCheckoutFlowTest {
    @get:Rule val ui=createComposeRule()
    @Test fun expiredCodeHiddenAndRefreshOnlyShowsBalanceAndCurrentCode(){
        val calls=AtomicInteger(0)
        val image=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888)
        ui.setContent { SeaCardTheme {
            PortalCheckoutPanel(OfficialLoyalty.MAGNIT,read={
                val now=SystemClock.elapsedRealtime()
                val observed=if(calls.getAndIncrement()==0)now-PortalFreshness.QR_DISPLAY_WINDOW_MS-1 else now
                PortalCheckoutData(PortalRead.Observed("55,5",now),PortalRead.Observed(VisibleQr(image,observed),observed))
            },onBack={},onOfficial={})
        } }
        ui.waitUntil(10_000){ui.onAllNodesWithText("55,5").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("55,5").assertIsDisplayed()
        ui.onNodeWithText("Код больше не отображается. Обновите карту.").assertIsDisplayed()
        ui.onNodeWithContentDescription("Код карты").assertDoesNotExist()
        ui.onNodeWithText("Обновить QR и бонусы").performClick()
        ui.waitUntil(10_000){ui.onAllNodesWithContentDescription("Код карты").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("Код карты").assertIsDisplayed()
        ui.waitUntil(10_000){ui.onAllNodesWithText("55,5").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("55,5").assertIsDisplayed()
        ui.onNodeWithText("Любимые категории").assertDoesNotExist()
        ui.onNodeWithText("История операций").assertDoesNotExist()
        ui.onNodeWithText("Купоны").assertDoesNotExist()
    }
    @Test fun missingDataNeverRendersZeroOrDummyQr(){
        ui.setContent { SeaCardTheme {
            PortalCheckoutPanel(OfficialLoyalty.X5,read={PortalCheckoutData.missing(PortalReadFailure.NOT_VISIBLE)},onBack={},onOfficial={})
        } }
        ui.waitUntil(10_000){ui.onAllNodesWithText("Нет данных").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Нет данных").assertIsDisplayed()
        ui.onNodeWithText("Актуальный QR не получен.").assertIsDisplayed()
        ui.onNodeWithContentDescription("Код карты").assertDoesNotExist()
    }
}
