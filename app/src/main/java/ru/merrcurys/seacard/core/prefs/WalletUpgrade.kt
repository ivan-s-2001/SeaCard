package ru.merrcurys.seacard.core.prefs

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ShortcutManager
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/** Only the layout preference survives the retirement of the in-app merchant browser. */
internal object WalletUpgrade {
    private const val DISPLAY = "wallet-display"
    private const val PREVIOUS = "online-wallet-shortcuts"
    private const val MODE = "list-mode"

    @Synchronized
    fun displayPreferences(context: Context): SharedPreferences {
        val display = context.getSharedPreferences(DISPLAY, Context.MODE_PRIVATE)
        if (!display.contains(MODE)) {
            val old = context.getSharedPreferences(PREVIOUS, Context.MODE_PRIVATE)
            display.edit().putBoolean(MODE, old.all[MODE] as? Boolean ?: false).apply()
        }
        return display
    }

    /** IO thread. If interrupted, retry on next process start without resetting the chosen layout. */
    fun retireMerchantData(context: Context) {
        val marker = File(context.noBackupFilesDir, "wallet-v4-local")
        if (marker.exists()) return
        val display = displayPreferences(context)
        // Commit is a barrier for pending apply() writes before the old file is retired.
        if (!display.edit().putInt("layout-version", 4).commit()) return
        val old = context.deleteSharedPreferences(PREVIOUS)
        val portal = context.deleteSharedPreferences("portal-display")
        // The only WebView this app hosted was the merchant portal. Android's system browser
        // and the independent databases for cards and purchases are outside these two roots.
        removeRetiredProfile(context.dataDir, context.cacheDir)
        context.getSystemService(ShortcutManager::class.java)?.disableShortcuts(
            listOf("official-loyalty-X5", "official-loyalty-MAGNIT"),
            "Этот ярлык больше не действует. Откройте сохранённую карту в приложении «Картёнок»."
        )
        if (old && portal) marker.createNewFile()
    }

    internal fun removeRetiredProfile(dataRoot: File, cacheRoot: File) {
        for (root in listOf(File(dataRoot, "app_webview"), File(cacheRoot, "WebView"))) {
            if (!Files.exists(root.toPath(), LinkOption.NOFOLLOW_LINKS)) continue
            // walk() does not follow symlinks. Delete children before their parent.
            Files.walk(root.toPath()).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }
}
