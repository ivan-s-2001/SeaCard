package ru.merrcurys.seacard.features.loyalty

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent

/** Only fixed official portals. Authentication stays in the user's browser. */
enum class OfficialLoyalty(val title: String, val url: String, val subtitle: String) {
    X5("Пятёрочка / X5", "https://x5club.ru/lk/cards", "Виртуальная карта X5"),
    MAGNIT("Магнит", "https://my.magnit.ru/qr", "Магнит Плюс");

    companion object {
        fun fromId(id: String?): OfficialLoyalty? = entries.firstOrNull { it.name == id }
    }

    fun open(context: Context) {
        val uri = Uri.parse(url)
        try {
            val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
            if (context !is Activity) tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            tab.launchUrl(context, uri)
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                    if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "Не найден браузер для входа в магазин", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun shortcut(context: Context): ShortcutInfo =
        ShortcutInfo.Builder(context, "official-loyalty-$name")
            .setShortLabel(if (this == X5) "X5 Клуб" else "Магнит")
            .setLongLabel(title)
             .setIcon(runCatching {
                val asset=if(this==X5) "cards/pyaterochka.webp" else "cards/magnit.webp"
                val bitmap=context.assets.open(asset).use { BitmapFactory.decodeStream(it) }
                    ?: error("No icon")
                val scaled=Bitmap.createScaledBitmap(bitmap,128,80,true)
                Icon.createWithBitmap(scaled)
            }.getOrElse { Icon.createWithResource(context,ru.merrcurys.seacard.R.mipmap.ic_launcher) })
            .setIntent(Intent(context, OfficialLoyaltyActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(OfficialLoyaltyActivity.EXTRA_PROVIDER, name)
            })
            .build()

    fun pin(context: Context): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return false
        return try {
            manager.isRequestPinShortcutSupported && manager.requestPinShortcut(shortcut(context), null)
        } catch (_: IllegalStateException) {
            false
        }
    }
}

/** Shortcuts accept a provider identifier, not arbitrary URLs or account data. */
class OfficialLoyaltyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OfficialLoyalty.fromId(intent.getStringExtra(EXTRA_PROVIDER))?.open(this)
        finish()
    }

    companion object {
        const val EXTRA_PROVIDER = "official_loyalty_provider"
    }
}
