package ru.merrcurys.seacard.features.loyalty.portal

import java.net.URI
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.merrcurys.seacard.domain.loyalty.LoyaltyProvider

enum class PortalSection(val label:String) {
    CARD("Карта"), ACCOUNT("Баллы"), CATEGORIES("Категории"), HISTORY("История"), OFFERS("Предложения"),
    CASHBACK("Кешбэк"), COUPONS("Купоны"), PROFILE("Профиль")
}

/** Only destinations observed in the first-party cabinets. Not an OAuth client registration. */
object PortalRoutes {
    private val hosts = mapOf(
        LoyaltyProvider.X5 to setOf("x5club.ru","id.x5.ru"),
        LoyaltyProvider.MAGNIT to setOf("my.magnit.ru","id.magnit.ru")
    )
    fun sections(provider:LoyaltyProvider):List<PortalSection> = when(provider){
        LoyaltyProvider.X5->listOf(PortalSection.CARD,PortalSection.ACCOUNT,PortalSection.CATEGORIES,PortalSection.CASHBACK,PortalSection.HISTORY,PortalSection.OFFERS,PortalSection.PROFILE)
        LoyaltyProvider.MAGNIT->listOf(PortalSection.CARD,PortalSection.ACCOUNT,PortalSection.CATEGORIES,PortalSection.HISTORY,PortalSection.OFFERS,PortalSection.COUPONS,PortalSection.PROFILE)
    }
    fun url(provider:LoyaltyProvider,section:PortalSection):String = when(provider) {
        LoyaltyProvider.X5 -> "https://x5club.ru" + when(section) {
            PortalSection.CARD -> "/lk/cards"
            PortalSection.ACCOUNT -> "/lk"
            PortalSection.CATEGORIES -> "/lk/loyalty/selectionFavoriteCategories?type=D"
            PortalSection.HISTORY -> "/lk/history"
            PortalSection.OFFERS -> "/lk/partners"
            PortalSection.CASHBACK -> "/lk/cashback"
            PortalSection.PROFILE -> "/lk/profile"
            PortalSection.COUPONS -> error("X5 coupon endpoint not confirmed")
        }
        LoyaltyProvider.MAGNIT -> "https://my.magnit.ru" + when(section) {
            PortalSection.CARD -> "/qr"
            PortalSection.ACCOUNT -> "/today"
            PortalSection.CATEGORIES -> "/profile/favorite-categories?edit=true"
            PortalSection.HISTORY -> "/profile/mplus"
            PortalSection.OFFERS -> "/profile/personal-promotions"
            PortalSection.COUPONS -> "/profile/coupons"
            PortalSection.PROFILE -> "/profile"
            PortalSection.CASHBACK -> error("Magnit cashback uses categories")
        }
    }
    fun allowed(provider:LoyaltyProvider,raw:String):Boolean {
        val uri=runCatching{URI(raw)}.getOrNull() ?: return false
        return uri.scheme=="https" && uri.host in hosts.getValue(provider) &&
            (uri.port==-1||uri.port==443) && uri.userInfo==null
    }
    fun isDataPage(provider:LoyaltyProvider,raw:String):Boolean {
        if(!allowed(provider,raw))return false
        val uri=URI(raw)
        return when(provider) {
            LoyaltyProvider.X5 -> uri.host=="x5club.ru" && (uri.path=="/lk"||uri.path.startsWith("/lk/"))
            LoyaltyProvider.MAGNIT -> uri.host=="my.magnit.ru" && (uri.path=="/today"||uri.path=="/qr"||uri.path.startsWith("/profile"))
        }
    }
    /** A launch extra may name only the known section, not arbitrary URLs. */
    fun sectionFor(provider:LoyaltyProvider,requested:String):PortalSection? =
        sections(provider).firstOrNull{url(provider,it)==requested}

    /** An account-owned card detail selected by the user; no token or arbitrary query is stored. */
    fun preferredX5Url(raw:String):String? {
        if(!allowed(LoyaltyProvider.X5,raw))return null
        val u=URI(raw)
        if(u.host!="x5club.ru"||!Regex("/lk/cards/[0-9]{12,19}").matches(u.path)||u.fragment!=null)return null
        return "https://x5club.ru"+u.path
    }
}

/** Visible account summary; no card numbers, credentials, cookies or QR payloads. */
data class PortalBalance(val points:String,val equivalentRubles:String?=null,val expiringPoints:String?=null,val expiryLabel:String?=null)
data class PortalCategory(val name:String,val percent:Int)
data class PortalVisibleData(val balance:PortalBalance?,val categories:List<PortalCategory>)

object PortalVisibleParser {
    private val number="[0-9]{1,9}(?:[.,][0-9]{1,2})?"
    private fun normalized(s:String)=s.replace('\u00a0',' ').replace('\u202f',' ').trim()
    private fun balance(provider:LoyaltyProvider,text:String):PortalBalance? {
        val n=normalized(text)
        val label=if(provider==LoyaltyProvider.X5)"Баланс" else "Бонусы"
        val m=Regex("(?m)^"+label+"[ \\t\\n]+("+number+")(?![0-9.,])").find(n) ?: return null
        val eq=if(provider==LoyaltyProvider.X5) Regex("^\\s*("+number+")\\s*₽").find(n.substring(m.range.last+1))?.groupValues?.get(1) else null
        val expiry=if(provider==LoyaltyProvider.X5)
            Regex("(?m)^("+number+")\\s+сгорят\\s+([0-9]{1,2}\\s+[а-яё]{3,15})",RegexOption.IGNORE_CASE).find(n)
        else Regex("(?m)^К сгоранию\\s+("+number+")(?![0-9.,])").find(n)
        return PortalBalance(m.groupValues[1],eq,expiry?.groupValues?.getOrNull(1),expiry?.groupValues?.getOrNull(2))
    }
    fun parse(provider:LoyaltyProvider,text:String,categoryTexts:List<String> = emptyList()):PortalVisibleData {
        val categories=categoryTexts.mapNotNull { raw->
            val t=normalized(raw)
            val m=Regex("(?s)^(.+?)\\s+(?:И на товары со скидкой\\s+)?([0-9]{1,2})\\s*%$").matchEntire(t) ?: return@mapNotNull null
            val name=m.groupValues[1].replace(Regex("\\s+")," ").trim()
            val percent=m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            if(name.length !in 2..180||percent !in 1..99|| name.contains("Выбрать",ignoreCase=true))return@mapNotNull null
            PortalCategory(name,percent)
        }.distinctBy { it.name }
        return PortalVisibleData(balance(provider,text),categories)
    }
}

/** Process-only observation. Never stored in backups or sent to external servers. */
data class PortalObservation(val data:PortalVisibleData,val observedAtMillis:Long) {
    fun isFresh(now:Long)=now>=observedAtMillis && now-observedAtMillis<=300_000L
}
object PortalAccountStore {
    private val mutable=MutableStateFlow<Map<LoyaltyProvider,PortalObservation>>(emptyMap())
    val observations=mutable.asStateFlow()
    @Synchronized fun put(provider:LoyaltyProvider,value:PortalVisibleData,now:Long=System.currentTimeMillis()) {
        if(value.balance==null&&value.categories.isEmpty())return
        // Never carry old fields into another account; only show this visible page's data.
        mutable.value=mutable.value + (provider to PortalObservation(value,now))
    }
    @Synchronized fun clear(provider:LoyaltyProvider){mutable.value=mutable.value-provider}
}
