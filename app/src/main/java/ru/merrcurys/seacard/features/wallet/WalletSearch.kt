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
        "pyaterochka.webp" -> addAll(listOf("пятерка", "5ка", "x5 id", "х5"))
        "perekrestok.webp", "x5.webp" -> addAll(listOf("x5 id", "х5"))
        "magnit.webp" -> add("Магнит ID")
        "zolotoeyabloco.webp" -> addAll(listOf("зя", "gold apple"))
    }
}.map(::searchKey).distinct()

/** Never expose the payload of a QR, a note, or the full number in a search result. */
private fun Card.lastDigits(): String? {
    if (type == "none" || code.length !in 5..40) return null
    if (!code.all { it in '0'..'9' || it == ' ' || it == '-' }) return null
    val digits = code.filter(Char::isDigit)
    return digits.takeIf { it.length >= 5 }?.takeLast(4)
}

internal class WalletItem(val face: WalletFace, val favorite: Boolean) {
    private val lastDigits = (face as? WalletFace.Local)?.card?.lastDigits()
    private val keys = storeKeys(face.name, face.frontCoverPath?.takeIf { it.startsWith("cards/") }?.removePrefix("cards/"))
    val caption = when {
        face is WalletFace.Linked -> "Онлайн"
        face.type == "none" -> "Без кода"
        lastDigits != null -> "•• $lastDigits"
        face.type == "qr" -> "QR-код"
        else -> "Штрихкод"
    }
    fun matches(key: String) = key.isEmpty() || keys.any { key in it } || key == lastDigits
}

/** Preserve custom order within the two groups. An online and a saved card can share a name. */
internal fun walletItems(
    cards: List<Card>, favorites: List<Long>, online: Set<String>, onlineFavorites: Set<String>
): List<WalletItem> {
    val byId = cards.associateBy { it.id }
    val linked = OnlineWalletCard.entries.filter { it.name in online }
    return buildList {
        favorites.distinct().mapNotNull(byId::get).forEach { add(WalletItem(WalletFace.Local(it), true)) }
        linked.filter { it.name in onlineFavorites }.forEach { add(WalletItem(WalletFace.Linked(it), true)) }
        cards.filterNot { it.id in favorites }.forEach { add(WalletItem(WalletFace.Local(it), false)) }
        linked.filterNot { it.name in onlineFavorites }.forEach { add(WalletItem(WalletFace.Linked(it), false)) }
    }
}
