package ru.merrcurys.seacard

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import ru.merrcurys.seacard.core.db.PrefsToRoomMigration
import ru.merrcurys.seacard.core.design.applySeaCardSystemBarColors

class SeaCardApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ru.merrcurys.seacard.core.design.wallet.WalletPalette.initialize(this)
        runBlocking {
            PrefsToRoomMigration.migrateIfNeeded(applicationContext)
        }

        // Cover-color repair is cosmetic; do not make a checkout tap wait for images/Room scans.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { PrefsToRoomMigration.repairCoverAccentColors(applicationContext) }
        }

        registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                ru.merrcurys.seacard.core.design.wallet.WalletPalette.refreshSystem(activity)
                (activity as? androidx.activity.ComponentActivity)?.applySeaCardSystemBarColors()
            }

            override fun onActivityPaused(activity: Activity) = Unit

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}
