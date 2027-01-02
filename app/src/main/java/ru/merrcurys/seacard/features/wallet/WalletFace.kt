package ru.merrcurys.seacard.features.wallet

import ru.merrcurys.seacard.domain.entity.Card
import ru.merrcurys.seacard.features.live.LiveShop

internal fun localCaption(type: String, suffix: String?) = when {
    type == "none" -> "Без кода"
    suffix != null -> "•• $suffix"
    type == "qr" -> "QR-код"
    type == "aztec" -> "Aztec"
    type == "datamatrix" -> "Data Matrix"
    else -> "Штрихкод"
}

/** A connected card is presentation only. It has no Room row, number, widget or watch payload. */
internal class WalletFace private constructor(
    val card: Card?, val live: LiveShop?, val key: String, val name: String,
    val type: String, val color: Int, val frontCoverPath: String?, val caption: String
) {
    val square = type in setOf("qr", "aztec", "datamatrix") || (live != null && !live.pdf417)
    constructor(card: Card) : this(card, null, "local:" + card.id, card.name,
        card.type, card.color, card.frontCoverPath, localCaption(card.type, lastDigits(card.type, card.code)))
    constructor(shop: LiveShop) : this(null, shop, "live:" + shop.name, shop.title,
        "live", shop.color, shop.cover, if (shop.pdf417) "Динамический код" else "Динамический QR")

    companion object {
        fun draft(name: String, type: String, code: String, color: Int, asset: String?) =
            WalletFace(null, null, "draft", name.ifBlank { "Название карты" }, type, color,
                asset, localCaption(type, lastDigits(type, code)))
    }
}

internal fun liveFaces(shops: Map<LiveShop, Boolean>, query: String, favorite: Boolean): List<WalletFace> {
    val key = searchKey(query)
    return shops.filter { (shop, star) ->
        star == favorite && storeKeys(shop.title, shop.file).any { key in it }
    }.keys.map(::WalletFace)
}
