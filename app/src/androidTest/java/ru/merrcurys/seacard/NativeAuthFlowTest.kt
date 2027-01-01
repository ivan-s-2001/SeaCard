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
}
