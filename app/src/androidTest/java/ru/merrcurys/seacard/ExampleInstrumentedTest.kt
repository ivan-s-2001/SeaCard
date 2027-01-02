package ru.merrcurys.seacard

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4

import org.junit.Test
import org.junit.runner.RunWith

import org.junit.Assert.*

/**
 * Instrumented test, which will execute on an Android device.
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun useAppContext() {
        // Context of the app under test.
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(appContext.packageName.endsWith(".seacard.quick"))
        val pm = appContext.packageManager
        @Suppress("DEPRECATION")
        val info = pm.getPackageInfo(appContext.packageName,
            android.content.pm.PackageManager.GET_ACTIVITIES or android.content.pm.PackageManager.GET_PERMISSIONS)
        assertEquals("Картёнок", pm.getApplicationLabel(appContext.applicationInfo).toString())
        assertTrue(pm.getApplicationIcon(appContext.applicationInfo) is android.graphics.drawable.AdaptiveIconDrawable)
        assertFalse(info.requestedPermissions.orEmpty().contains(android.Manifest.permission.INTERNET))
        assertTrue(info.activities.orEmpty().none { it.name.contains(".loyalty.") })
        assertTrue(info.activities.orEmpty().any { it.name.endsWith(".QuickCardActivity") })
    }
}