package ru.merrcurys.seacard.features.live

import java.math.BigDecimal
import java.net.URI
import java.text.NumberFormat
import java.util.Locale

internal enum class LiveShop(
    val title: String, val file: String, val color: Int, val home: String,
    private val hosts: Set<String>
) {
    X5("Пятёрочка", "pyaterochka.webp", 0xFFE61E24.toInt(), "https://x5club.ru/lk/home",
        setOf("x5club.ru", "id.x5.ru", "x5club.x5.ru", "x5id.ru")),
    MAGNIT("Магнит", "magnit.webp", 0xFFCD1028.toInt(), "https://magnit.ru/profile",
        setOf("magnit.ru", "www.magnit.ru", "id.magnit.ru", "my.magnit.ru"));

    val profile get() = "karman_live_" + name.lowercase()
    val cover get() = "cards/$file"
    val illustration get() = "file:///android_asset/live/$file"

    fun allows(url: String?): Boolean {
        val uri = runCatching { URI(url ?: return false) }.getOrNull() ?: return false
        return uri.scheme == "https" && uri.host in hosts && uri.rawUserInfo == null &&
            uri.port in listOf(-1, 443) && uri.rawAuthority in setOf(uri.host, uri.host + ":443")
    }

    /** Redirects to sign-in pages are allowed. The reader only runs on the store itself. */
    fun checkout(url: String?): Boolean {
        if (!allows(url)) return false
        val uri = URI(url)
        val path = uri.rawPath
        return when (this) {
            X5 -> uri.host == "x5club.ru" && X5_PATH.matches(path)
            MAGNIT -> (uri.host == "magnit.ru" && path in setOf("/", "/profile", "/profile/")) ||
                (uri.host == "my.magnit.ru" && path in setOf("/today", "/qr"))
        }
    }

    companion object {
        private val X5_PATH = Regex("/lk(?:/home|/cards(?:/[0-9]{10,24})?)?/?")
    }
}

internal object LivePolicy {
    // Local display safeguards. Neither retailer guarantees a particular lifetime.
    const val REFRESH_MS = 50_000L
    const val HIDE_MS = 60_000L
    const val MANUAL_MS = 5_000L
    const val MAX_REPLY = 1_500_000
    fun current(start: Long, now: Long) = start >= 0 && now - start in 0 until HIDE_MS
    fun balance(value: Any?): String? {
        if (value !is Number) return null
        val amount = value.toString().toBigDecimalOrNull() ?: return null
        if (amount < BigDecimal.ZERO || amount >= BigDecimal("1000000000000") || amount.scale() !in -12..8) return null
        return NumberFormat.getNumberInstance(Locale.forLanguageTag("ru-RU")).apply {
            maximumFractionDigits = 8
        }.format(amount)
    }

    // Only the shop issues the temporary value. No keys or offline token generator.
    fun magnitPayload(identifier: String?, temporary: String?): String? {
        if (identifier == null || temporary == null ||
            !identifier.matches(Regex("[0-9]{6,32}")) || !temporary.matches(Regex("[0-9]{4,12}"))) return null
        return "E" + identifier + "T" + temporary
    }
}
