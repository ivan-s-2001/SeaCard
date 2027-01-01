package ru.merrcurys.seacard.domain.loyalty

/** Provider-neutral, UI-independent contract. Upstream data must be authenticated and verified. */
enum class LoyaltyProvider { X5, MAGNIT }
enum class LoyaltyCapability { CARD, BALANCE, CATEGORIES, OFFERS, HISTORY, COUPONS, CARDS_LIST }
enum class LoyaltyConnection { NOT_CONFIGURED, SIGNED_OUT, CONNECTED, EXPIRED, UNAVAILABLE }
enum class CodeKind { STATIC, DYNAMIC }

data class CheckoutCode(
    val value: String,
    val format: String,
    val kind: CodeKind,
    val expiresAtMillis: Long? = null
) {
    fun usableAt(nowMillis: Long): Boolean =
        value.isNotBlank() && value.length <= 4096 && format.isNotBlank() &&
            when (kind) {
                CodeKind.STATIC -> expiresAtMillis == null
                CodeKind.DYNAMIC -> expiresAtMillis?.let { it > nowMillis } == true
            }
    /** Do not send dynamic session data to an offline watch or widget. */
    fun exportableOffline(): Boolean = kind == CodeKind.STATIC && usableAt(0L)
    override fun toString(): String = "CheckoutCode(format=$format, kind=$kind, expiresAtMillis=$expiresAtMillis)"
}

data class CashbackCategory(val id: String, val title: String, val rateLabel: String, val selected: Boolean)
data class LoyaltyOffer(val id: String, val title: String, val description: String)
data class LoyaltyCoupon(val id:String,val title:String,val description:String,val favorite:Boolean,val expiresOn:String?)
data class LoyaltyCardSummary(val id:String,val title:String,val maskedNumber:String)
data class LoyaltyOperation(val id:String,val title:String,val dateLabel:String,val amounts:List<String>,val bonusChanges:List<String>)
data class LoyaltyHistoryPage(val items:List<LoyaltyOperation>,val hasMore:Boolean,internal val nextPage:Int?)
data class LoyaltyPurchase(val id: String, val timestampMillis: Long, val amountMinor: Long)
data class LoyaltyAccount(
    val provider: LoyaltyProvider,
    val state: LoyaltyConnection,
    val capabilities: Set<LoyaltyCapability> = emptySet(),
    val balanceLabel: String? = null,
    val categories: List<CashbackCategory> = emptyList(),
    val offers: List<LoyaltyOffer> = emptyList(),
    val history: List<LoyaltyPurchase> = emptyList(),
    val fetchedAtMillis: Long? = null,
    val coupons:List<LoyaltyCoupon> = emptyList(),
    val categoryLimit:Int? = null,
    val linkedCards:List<LoyaltyCardSummary> = emptyList(),
    val operations:List<LoyaltyOperation> = emptyList(),
    val historyHasMore:Boolean = false
) {
    override fun toString():String="LoyaltyAccount(provider=$provider,state=$state,capabilities=$capabilities)"
}

/**
 * Independent adapters implement only capabilities actually granted by their service.
 * A local manual card must never be treated as an authenticated loyalty account.
 */
interface LoyaltyAdapter {
    val provider: LoyaltyProvider
    suspend fun account(): LoyaltyAccount
    suspend fun checkoutCode(): CheckoutCode?
}

class UnconfiguredLoyaltyAdapter(override val provider: LoyaltyProvider) : LoyaltyAdapter {
    override suspend fun account() = LoyaltyAccount(provider, LoyaltyConnection.NOT_CONFIGURED)
    override suspend fun checkoutCode(): CheckoutCode? = null
}


enum class CategoryChange { SUCCESS, REFRESH, SIGNED_OUT, RATE_LIMITED, UNAVAILABLE }
/** Called exclusively after an explicit native confirmation for the selected IDs. */
interface LoyaltyCategoryActions {
    val supportsCategorySelection:Boolean
    suspend fun chooseConfirmedCategories(ids:List<String>):CategoryChange
}

interface LoyaltyHistoryActions { suspend fun loadNextHistoryPage():LoyaltyHistoryPage? }
