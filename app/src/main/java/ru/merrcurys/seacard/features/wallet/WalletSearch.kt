package ru.merrcurys.seacard.features.wallet

import ru.merrcurys.seacard.core.utils.CoverNames
import ru.merrcurys.seacard.domain.entity.Card

/** Shared by the wallet and the cover picker. Only index identifiers users can see. */
internal fun searchKey(value: String): String = buildString {
    for (ch in value.lowercase()) {
        if (ch.isLetterOrDigit()) append(if (ch == 'ё') 'е' else ch)
    }
}

internal fun storeKeys(name: String, asset: String?): List<String> = buildList {
    add(name)
    if (asset != null) {
        CoverNames.coverNameMap[asset]?.let { add(it) }
        add(asset.substringBeforeLast('.'))
    }
    when (asset) {
        "pyaterochka.webp" -> addAll(listOf("пятерка", "5ка", "x5", "х5", "x5 клуб", "х5 клуб"))
        "perekrestok.webp", "x5.webp" -> addAll(listOf("x5", "х5"))
        "magnit.webp" -> add("магнит плюс")
        "diksi.webp" -> addAll(listOf("дикси", "dixy", "клуб друзей"))
        "lenta.webp" -> add("лента клуб")
        "zolotoeyabloco.webp" -> addAll(listOf("зя", "gold apple"))
    }
}.map(::searchKey).distinct()

/** Never expose the payload of a QR, a note, or the full number in a search result. */
internal fun Card.lastDigits(): String? {
    if (type == "none" || code.length !in 5..40) return null
    if (!code.all { it in '0'..'9' || it == ' ' || it == '-' }) return null
    val digits = code.filter(Char::isDigit)
    return digits.takeIf { it.length >= 5 }?.takeLast(4)
}

internal class WalletItem(val card: Card, val favorite: Boolean) {
    private val lastDigits = card.lastDigits()
    private val keys = storeKeys(card.name, card.frontCoverPath?.takeIf { it.startsWith("cards/") }?.removePrefix("cards/"))
    val caption = when {
        card.type == "none" -> "Без кода"
        lastDigits != null -> "•• $lastDigits"
        card.type == "qr" -> "QR-код"
        else -> "Штрихкод"
    }
    fun matches(key: String) = key.isEmpty() || keys.any { key in it } || key == lastDigits
}

/** Favorites follow widget order. All other cards keep the user's sorting. */
internal fun walletItems(cards: List<Card>, favorites: List<Long>): List<WalletItem> {
    val byId = cards.associateBy { it.id }
    return buildList {
        favorites.distinct().mapNotNull(byId::get).forEach { add(WalletItem(it, true)) }
        cards.filterNot { it.id in favorites }.forEach { add(WalletItem(it, false)) }
    }
}
