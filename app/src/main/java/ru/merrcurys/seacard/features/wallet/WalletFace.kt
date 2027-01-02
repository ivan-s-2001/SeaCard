package ru.merrcurys.seacard.features.wallet

import ru.merrcurys.seacard.domain.entity.Card
import ru.merrcurys.seacard.features.live.LiveShop

/** A connected card is presentation only. It has no Room row, number, widget or watch payload. */
internal class WalletFace private constructor(
    val card: Card?, val live: LiveShop?, val key: String, val name: String,
    val type: String, val color: Int, val frontCoverPath: String?
) {
    val square = type in setOf("qr", "aztec", "datamatrix") || (live != null && !live.pdf417)
    val caption = when {
        live != null -> if (live.pdf417) "Динамический код" else "Динамический QR"
        type == "none" -> "Без кода"
        else -> card?.lastDigits()?.let { "•• $it" } ?: when (type) {
            "qr" -> "QR-код"
            "aztec" -> "Aztec"
            "datamatrix" -> "Data Matrix"
            else -> "Штрихкод"
        }
    }

    constructor(card: Card) : this(card, null, "local:" + card.id, card.name,
        card.type, card.color, card.frontCoverPath)
    constructor(shop: LiveShop) : this(null, shop, "live:" + shop.name, shop.title,
        "live", shop.color, shop.cover)
}

internal fun liveFaces(shops: Map<LiveShop, Boolean>, query: String, favorite: Boolean): List<WalletFace> {
    val key = searchKey(query)
    return shops.filter { (shop, star) ->
        star == favorite && storeKeys(shop.title, shop.file).any { key in it }
    }.keys.map(::WalletFace)
}
