package ru.merrcurys.seacard.features.loyalty

import java.net.URI
import java.util.Locale

/** Navigation stays on an explicitly selected official provider. Never parse/import a session. */
enum class PortalSection(val label:String) { CARD("Карта"), ACCOUNT("Кабинет"), CATEGORIES("Категории"), HISTORY("История"), COUPONS("Купоны"), OFFERS("Акции") }

object OfficialPortal {
    fun firstEntry(provider:OfficialLoyalty)=when(provider){
        OfficialLoyalty.X5 -> "https://x5club.ru/lk/home"
        OfficialLoyalty.MAGNIT -> "https://my.magnit.ru/today?src=pwa"
    }
    fun sections(provider:OfficialLoyalty)=listOf(PortalSection.CARD,PortalSection.ACCOUNT)
    fun entry(provider:OfficialLoyalty,section:PortalSection):String = when(provider) {
        OfficialLoyalty.X5 -> when(section) {
            PortalSection.CARD -> provider.url
            PortalSection.ACCOUNT -> "https://x5club.ru/lk/home"
            PortalSection.CATEGORIES -> "https://x5club.ru/lk/loyalty"
            PortalSection.HISTORY -> "https://x5club.ru/lk/history"
            PortalSection.COUPONS,PortalSection.OFFERS -> "https://x5club.ru/lk/partners"
        }
        OfficialLoyalty.MAGNIT -> when(section){
            PortalSection.CARD -> provider.url
            PortalSection.ACCOUNT -> "https://my.magnit.ru/today?src=pwa"
            PortalSection.CATEGORIES -> "https://my.magnit.ru/profile/favorite-categories?edit=true"
            PortalSection.HISTORY -> "https://my.magnit.ru/profile/mplus"
            PortalSection.COUPONS -> "https://my.magnit.ru/profile/coupons"
            PortalSection.OFFERS -> "https://my.magnit.ru/profile/personal-promotions"
        }
    }

    /** Exact hosts only; no suffix matching, custom schemes, credentials or cleartext. */
    fun allows(provider:OfficialLoyalty,url:String):Boolean {
        val uri=runCatching{URI(url)}.getOrNull()?:return false
        if(!uri.scheme.equals("https",ignoreCase=true)||uri.userInfo!=null||uri.port !in listOf(-1,443))return false
        val host=uri.host?.lowercase(Locale.ROOT)?:return false
        return when(provider){
            OfficialLoyalty.X5 -> host in setOf("x5club.ru","x5club.x5.ru","id.x5.ru")
            OfficialLoyalty.MAGNIT -> host in setOf("my.magnit.ru","id.magnit.ru","magnit.ru","www.magnit.ru")
        }
    }
}
