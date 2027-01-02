package ru.merrcurys.seacard.features.wallet

import ru.merrcurys.seacard.domain.entity.Card

/** Presentation for a saved, local card only. */
internal data class WalletFace(val card:Card) {
    val key="local:"+card.id
    val name=card.name
    val type=card.type
    val color=card.color
    val frontCoverPath=card.frontCoverPath
}
