package ru.merrcurys.seacard.features.live

import android.content.Intent
import android.view.WindowManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreenshotPolicyTest {
    @Test fun nativeTicketsAllowCaptureAndOnlySignInIsProtected() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, LiveCardActivity::class.java).putExtra("shop", LiveShop.MAGNIT.name)
        ActivityScenario.launch<LiveCardActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val flag = WindowManager.LayoutParams.FLAG_SECURE
                assertEquals(0, activity.window.attributes.flags and flag)
                for (stage in Stage.entries) {
                    activity.window.applyCheckoutCapturePolicy(stage)
                    assertEquals(if (stage == Stage.SITE) flag else 0, activity.window.attributes.flags and flag)
                }
                // Returning to a native QR after signing in must lift the flag.
                activity.window.applyCheckoutCapturePolicy(Stage.SITE)
                activity.window.applyCheckoutCapturePolicy(Stage.CODE)
                assertEquals(0, activity.window.attributes.flags and flag)
            }
        }
    }
}
