package ru.merrcurys.seacard.features.loyalty

import java.net.URI
import java.math.BigDecimal
import org.json.JSONObject

/** The UI-readable page contract is deliberately narrower than navigation/OIDC. */
internal enum class PortalReadPage { X5_HOME, X5_CARD, X5_LOYALTY, MAGNIT_BALANCE, MAGNIT_CARD }
internal object PortalReadContract {
    private const val X5_CARD_NAME_QUERY="cardName=Карта «X5 Клуба»"

    // Mirrors the observed official selected-card display link; no opaque callback/credentials.
    const val X5_PAGE_GUARD_JS="""
        const x5Detail=/^\/lk\/cards\/[0-9]{1,32}$/.test(location.pathname);
        let x5DisplayQuery=false;
        if(x5Detail&&location.search){
          try{x5DisplayQuery=decodeURIComponent(location.search.slice(1).replace(/\+/g," "))==="cardName=Карта «X5 Клуба»"}catch{}
        }
        if(location.origin!=="https://x5club.ru"||location.hash||(location.search&&!x5DisplayQuery))return null;
    """
    fun page(provider:OfficialLoyalty,url:String?):PortalReadPage? {
        if(url==null||!OfficialPortal.allows(provider,url))return null
        val u=runCatching{URI(url)}.getOrNull()?:return null
        if(u.rawFragment!=null||u.rawPath!=u.path||u.rawPath.contains(".."))return null
        val path=u.rawPath
        return when(provider){
            OfficialLoyalty.X5-> {
                if(u.host!="x5club.ru")return null
                val detail=Regex("/lk/cards/[0-9]{1,32}").matches(path)
                if(u.rawQuery!=null&&(!detail||runCatching{java.net.URLDecoder.decode(u.rawQuery,"UTF-8")}.getOrNull()!=X5_CARD_NAME_QUERY))return null
                when {
                    path in setOf("/lk","/lk/","/lk/home")->PortalReadPage.X5_HOME
                    path=="/lk/cards"||detail->PortalReadPage.X5_CARD
                    path in setOf("/lk/loyalty","/lk/loyalty/selectedFavoriteCategories")->PortalReadPage.X5_LOYALTY
                    else->null
                }
            }
            OfficialLoyalty.MAGNIT-> {
                if(u.host!="my.magnit.ru")return null
                when{
                    path=="/today"&&(u.rawQuery==null||u.rawQuery=="src=pwa")->PortalReadPage.MAGNIT_BALANCE
                    path=="/qr"&&u.rawQuery==null->PortalReadPage.MAGNIT_CARD
                    else->null
                }
            }
        }
    }
    fun isCheckoutPage(provider:OfficialLoyalty,url:String?)=page(provider,url)!=null

    /**
     * Only the single field emitted by the visible-page extractor may be decoded.
     * Raw human labels must be ordinary nonnegative decimal amounts, not currency,
     * identifiers, malformed grouping or scientific notation. Missing is never zero.
     */
    fun balanceLabel(raw:String):String?=runCatching{
        if(raw.length !in 1..256)return null
        val json=JSONObject(raw)
        if(json.length()!=1||!json.has("balance"))return null
        val value=(json.get("balance") as? String)?.trim()?:return null
        if(!Regex("(?:[0-9]{1,14}|[0-9]{1,3}(?:[ \u00a0\u202f][0-9]{3}){1,4})(?:[,.][0-9]{1,8})?").matches(value))return null
        val number=value.replace(" ","").replace("\u00a0","").replace("\u202f","").replace(',','.')
        if(!Regex("[0-9]{1,14}(?:\\.[0-9]{1,8})?").matches(number))return null
        BigDecimal(number).stripTrailingZeros().toPlainString().replace('.',',')
    }.getOrNull()

    fun currentDocument(actual:String?,callback:String?,expected:String?):Boolean =
        callback!=null&&actual==callback&&expected==callback
}

internal enum class PortalReadFailure { WRONG_PAGE, NOT_VISIBLE, PAGE_CHANGED, TIMEOUT, INVALID_DATA, ERROR }
internal sealed interface PortalRead<out T> {
    class Observed<T>(val value:T,val atElapsedMillis:Long):PortalRead<T> {
        override fun toString()="Observed([redacted])"
    }
    data class Missing(val reason:PortalReadFailure):PortalRead<Nothing>
}
internal fun <T> PortalRead<T>.valueOrNull():T?=(this as? PortalRead.Observed<T>)?.value

/** A read starts on one exact navigation generation and must finish in the same one. */
internal data class PortalReadTicket(val epoch:Long,val url:String?) {
    fun stillCurrent(currentEpoch:Long,currentUrl:String?)=epoch==currentEpoch&&url!=null&&url==currentUrl
    override fun toString()="PortalReadTicket(epoch=$epoch)"
}

internal object PortalFreshness {
    const val QR_DISPLAY_WINDOW_MS=20_000L // Local display cap, never a provider TTL.
    const val BALANCE_FRESH_WINDOW_MS=120_000L // UI label only; not a provider TTL.
    fun current(observed:Long,now:Long,window:Long):Boolean=observed>=0&&now>=observed&&now-observed<window
}
