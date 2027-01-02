package ru.merrcurys.seacard.core.prefs

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class WalletUpgradeTest {
    @Test fun profileCleanupLeavesCardsReceiptsAndOtherCachesAlone() {
        val data = Files.createTempDirectory("wallet-upgrade").toFile()
        try {
            val cache = data.resolve("cache")
            val preserved = listOf("databases/seacard.db", "databases/purchases.db", "files/covers/one.webp",
                "cache/covers/one.webp", "shared_prefs/quick_favorites.xml")
            val removed = listOf("app_webview/Default/Cookies", "app_webview/Default/Local Storage/data",
                "cache/WebView/Default/HTTP Cache/data")
            (preserved + removed).forEach {
                val path = data.resolve(it)
                path.parentFile.mkdirs()
                path.writeText("fixture")
            }
            repeat(2) { WalletUpgrade.removeRetiredProfile(data, cache) }
            preserved.forEach { assertEquals("fixture", data.resolve(it).readText()) }
            removed.forEach { assertFalse(data.resolve(it).exists()) }
        } finally {
            data.deleteRecursively()
        }
    }
}
