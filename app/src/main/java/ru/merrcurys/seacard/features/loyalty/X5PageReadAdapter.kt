package ru.merrcurys.seacard.features.loyalty

import android.webkit.WebView
import ru.merrcurys.seacard.domain.loyalty.*

object X5PageReadPolicy {
    fun allows(url:String?):Boolean=PortalReadContract.isCheckoutPage(OfficialLoyalty.X5,url)
}

/** Only an already hydrated official route may supply this display field. */
object X5PageSnapshotCodec {
    fun decode(raw:String,now:Long):LoyaltyAccount?=PortalReadContract.balanceLabel(raw)?.let{
        LoyaltyAccount(LoyaltyProvider.X5,LoyaltyConnection.CONNECTED,setOf(LoyaltyCapability.BALANCE),it,fetchedAtMillis=now)
    }
}

/** Read the explicit visible balance control only. Unrecognized page fails closed. */
internal class X5PageReadAdapter(private val web:WebView):LoyaltyAdapter {
    override val provider=LoyaltyProvider.X5
    suspend fun visibleBalance():PortalRead<String> = VisibleBonusReader.x5(web)
    override suspend fun account():LoyaltyAccount {
        val value=visibleBalance().valueOrNull()?:return LoyaltyAccount(provider,LoyaltyConnection.UNAVAILABLE)
        return LoyaltyAccount(provider,LoyaltyConnection.CONNECTED,setOf(LoyaltyCapability.BALANCE),value,fetchedAtMillis=System.currentTimeMillis())
    }
    // A native X5 image is rendered separately, from the official visible QR only.
    override suspend fun checkoutCode():CheckoutCode?=null
}
