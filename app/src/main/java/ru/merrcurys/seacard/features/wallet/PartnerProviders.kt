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
        "https://my.magnit.ru/qr","https://my.magnit.ru/today");

    val adapter: LoyaltyAdapter get() = ru.merrcurys.seacard.features.loyalty.nativeui.NativeLoyaltyRegistry.adapter(LoyaltyProvider.valueOf(name))
    fun links(): List<Pair<String,String>> = when(this) {
        X5 -> listOf("Официальная карта" to officialCardUrl,
            "Баллы и кешбэк" to officialAccountUrl,
            "Любимые категории" to "https://x5club.ru/lk/loyalty/selectionFavoriteCategories?type=D",
            "История покупок" to "https://x5club.ru/lk/history",
            "Кешбэк" to "https://x5club.ru/lk/cashback",
            "Предложения" to "https://x5club.ru/lk/partners",
            "Профиль" to "https://x5club.ru/lk/profile")
        MAGNIT -> listOf("Официальная карта" to officialCardUrl,
            "Баллы" to officialAccountUrl,
            "Любимые категории" to "https://my.magnit.ru/profile/favorite-categories?edit=true",
            "История бонусов" to "https://my.magnit.ru/profile/mplus",
            "Предложения" to "https://my.magnit.ru/profile/personal-promotions",
            "Купоны" to "https://my.magnit.ru/profile/coupons",
            "Профиль" to "https://my.magnit.ru/profile")
    }
}
