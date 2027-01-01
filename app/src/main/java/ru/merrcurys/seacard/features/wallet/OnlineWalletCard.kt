package ru.merrcurys.seacard.features.wallet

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
