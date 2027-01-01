package ru.merrcurys.seacard.features.wallet

import ru.merrcurys.seacard.domain.entity.Card
import ru.merrcurys.seacard.features.loyalty.OfficialLoyalty
import ru.merrcurys.seacard.features.loyalty.X5Storefront

/** One provider session can serve multiple storefront shortcuts.
 * These are not separate accounts, balance records or generated QR codes. */
internal enum class OnlineWalletCard(val provider:OfficialLoyalty,val title:String,val logo:String,val storefront:X5Storefront){
    X5_PYATEROCHKA(OfficialLoyalty.X5,"Пятёрочка","pyaterochka.webp",X5Storefront.PYATEROCHKA),
    X5_PEREKRESTOK(OfficialLoyalty.X5,"Перекрёсток","perekrestok.webp",X5Storefront.PEREKRESTOK),
    MAGNIT(OfficialLoyalty.MAGNIT,"Магнит","magnit.webp",X5Storefront.PYATEROCHKA)
}
internal object OnlineWalletSelection {
    fun group(provider:OfficialLoyalty):Set<String> =
        OnlineWalletCard.entries.filter{it.provider==provider}.map{it.name}.toSet()
    /** Migrate the original single X5 shortcut once, not a second account. */
    fun normalize(saved:Set<String>):Set<String>{
        val allowed=OnlineWalletCard.entries.map{it.name}.toSet()
        return (saved.intersect(allowed)+if("X5" in saved)group(OfficialLoyalty.X5) else emptySet()).toSet()
    }
    fun add(saved:Set<String>,provider:OfficialLoyalty)=normalize(saved)+group(provider)
}

/** Presentation data only. Linked cards never become fake local barcode records. */
internal sealed class WalletFace {
    abstract val key:String
    abstract val name:String
    abstract val type:String
    abstract val color:Int
    abstract val frontCoverPath:String?
    data class Local(val card:Card):WalletFace(){
        override val key="local:"+card.id
        override val name=card.name
        override val type=card.type
        override val color=card.color
        override val frontCoverPath=card.frontCoverPath
    }
    data class Linked(val card:OnlineWalletCard):WalletFace(){
        override val key="linked:"+card.name
        override val name=card.title
        override val type="qr"
        override val color=when(card){
            OnlineWalletCard.X5_PYATEROCHKA->0xFFE52322.toInt()
            OnlineWalletCard.X5_PEREKRESTOK->0xFF005A28.toInt()
            OnlineWalletCard.MAGNIT->0xFFE6000E.toInt()
        }
        override val frontCoverPath="cards/"+card.logo
    }
}
