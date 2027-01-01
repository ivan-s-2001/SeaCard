package ru.merrcurys.seacard.features.wallet

import ru.merrcurys.seacard.domain.loyalty.*

/**
 * Identity access and loyalty access are separate. A reachable login page is not
 * evidence of a registered third-party client or of access to the virtual QR.
 */
enum class PartnerProviders(
    val title:String,
    val signInLabel:String,
    val logo:String,
    val issuer:String?,
    val docs:String,
    val officialCardUrl:String,
    val officialAccountUrl:String
) {
    X5("Пятёрочка / Перекрёсток","X5 ID","pyaterochka.webp",
        "https://id.x5.ru/auth/realms/ssox5id","https://x5id.ru/partners",
        "https://x5club.ru/lk/cards","https://x5club.ru/lk"),
    MAGNIT("Магнит","Магнит ID","magnit.webp",null,"https://id.magnit.ru/",
        "https://my.magnit.ru/qr","https://my.magnit.ru/");

    val adapter: LoyaltyAdapter get() = UnconfiguredLoyaltyAdapter(LoyaltyProvider.valueOf(name))
    fun links(): List<Pair<String,String>> = when(this) {
        X5 -> listOf("Официальная карта" to officialCardUrl,
            "Баллы и кешбэк" to "https://x5club.ru/lk/cashback",
            "Любимые категории" to "https://x5club.ru/lk/loyalty/selectedFavoriteCategories",
            "История покупок" to "https://x5club.ru/lk/history")
        MAGNIT -> listOf("Официальная карта" to officialCardUrl,
            "Баллы, категории и предложения" to officialAccountUrl,
            "Личный профиль" to "https://my.magnit.ru/profile")
    }
}

