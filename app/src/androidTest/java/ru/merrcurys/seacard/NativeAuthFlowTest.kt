package ru.merrcurys.seacard
import androidx.compose.ui.test.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.domain.loyalty.*
import ru.merrcurys.seacard.domain.loyalty.api.*
import ru.merrcurys.seacard.features.loyalty.nativeui.NativeAuthPanel
import ru.merrcurys.seacard.features.loyalty.nativeui.NativeLoyaltyScreen
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
class NativeAuthFlowTest{
    @get:Rule val ui=createComposeRule()
    private fun capture(name:String){
        ui.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(250)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /sdcard/Download/seacard-$name.png")
        ).use{it.readBytes()}
    }
    @Test fun syntheticPhoneAndOtp(){
        val connected=AtomicBoolean(false)
        val g=object:NativeAuthGateway{
            override suspend fun requestCode(phone:String)=CodeReply.Sent("fixture-only",120,45)
            override suspend fun verifyCode(challenge:String,code:String):AuthReply =
                if(code=="1234")AuthReply.Connected(UnconfiguredLoyaltyAdapter(LoyaltyProvider.MAGNIT))
                else AuthReply.Failure(AuthError.INVALID_CODE)
        }
        ui.setContent { SeaCardTheme{Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)){NativeAuthPanel(g){connected.set(true)}}}} }
        ui.onNodeWithText("Получить SMS-код").assertIsNotEnabled()
        capture("auth-phone")
        ui.onNode(hasSetTextAction()).performTextInput("9000000000")
        ui.onNodeWithText("Получить SMS-код").performClick()
        ui.waitUntil(5_000){ui.onAllNodesWithText("Введите SMS-код").fetchSemanticsNodes().isNotEmpty()}
        capture("auth-otp")
        ui.onNode(hasSetTextAction()).performTextInput("1234")
        ui.onNodeWithText("Подтвердить").performClick()
        ui.waitUntil(5_000){connected.get()}
    }
    @Test fun categoriesRequireExplicitConfirmation(){
        val writes=AtomicInteger(0)
        val adapter=object:LoyaltyAdapter,LoyaltyCategoryActions{
            override val provider=LoyaltyProvider.MAGNIT
            override val supportsCategorySelection=true
            override suspend fun account()=LoyaltyAccount(provider,LoyaltyConnection.CONNECTED,
                setOf(LoyaltyCapability.BALANCE,LoyaltyCapability.CATEGORIES,LoyaltyCapability.COUPONS),
                balanceLabel="123,45",categories=listOf(CashbackCategory("milk","Молоко","5%",false),CashbackCategory("bread","Хлеб","3%",false)),
                coupons=listOf(LoyaltyCoupon("fixture","Скидка","Тестовый купон",false,"2027-01-03")),
                categoryLimit=1)
            override suspend fun checkoutCode():CheckoutCode?=null
            override suspend fun chooseConfirmedCategories(ids:List<String>):CategoryChange{
                check(ids==listOf("milk"));writes.incrementAndGet();return CategoryChange.SUCCESS
            }
        }
        ui.setContent { SeaCardTheme{NativeLoyaltyScreen(LoyaltyProvider.MAGNIT,adapter,null,{}, {})} }
        ui.waitUntil(5_000){ui.onAllNodesWithText("Молоко").fetchSemanticsNodes().isNotEmpty()}
        capture("loyalty-account")
        ui.onNodeWithTag("loyalty-category-milk").performClick()
        ui.onNodeWithTag("loyalty-category-bread").assertIsNotEnabled()
        ui.onNodeWithText("Применить категории").performClick()
        ui.onNodeWithText("Подтвердить выбор?").assertIsDisplayed()
        check(writes.get()==0)
        capture("loyalty-confirm")
        ui.onNodeWithText("Отмена").performClick()
        check(writes.get()==0)
        ui.onNodeWithText("Применить категории").performClick()
        ui.onNodeWithText("Подтвердить").performClick()
        ui.waitUntil(5_000){writes.get()==1}
    }

}
