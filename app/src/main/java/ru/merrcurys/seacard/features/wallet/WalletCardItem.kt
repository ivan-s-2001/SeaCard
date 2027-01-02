package ru.merrcurys.seacard.features.wallet

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import ru.merrcurys.seacard.core.design.wallet.*
import ru.merrcurys.seacard.features.quick.CardMotionOrigin
import java.io.File
import kotlin.math.abs

@Composable
internal fun WalletCardItem(
    card: WalletFace, star: Boolean, rows: Boolean, first: Boolean, last: Boolean,
    modifier: Modifier, open: (WalletFace, CardMotionOrigin?) -> Unit, actions: (WalletFace) -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val density = LocalDensity.current
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun origin(): CardMotionOrigin? {
        val coords = coordinates[0]?.takeIf { it.isAttached } ?: return null
        val point = coords.positionInWindow()
        val visible = coords.boundsInWindow()
        if (abs(visible.top - point.y) >= 2f || visible.height < coords.size.height - 2f) return null
        val height = with(density) { CheckoutDesign.faceHeight(coords.size.width.toDp().value).dp.roundToPx() }
        return CardMotionOrigin.of(point.x, point.y, coords.size.width, height, coords.size.height.toFloat())
    }
    val touch = modifier.fillMaxWidth().onGloballyPositioned { coordinates[0] = it }
        .walletPress(interaction, if (rows) .98f else .99f)
        .combinedClickable(interactionSource = interaction, indication = null,
            role = Role.Button, onClickLabel = if (card.type == "none") "Открыть карту" else "Открыть код",
            onLongClickLabel = "Действия с картой", onLongClick = { actions(card) },
            onClick = { open(card, if (rows) null else origin()) })
    if (!rows) {
        SharedCardFace(card, star, touch, folded = !last, inDeck = true)
        return
    }
    val top = if (first) WalletGrid.CardRadius else 0.dp
    val bottom = if (last) WalletGrid.CardRadius else 0.dp
    Column(touch.background(Panel, RoundedCornerShape(top, top, bottom, bottom))) {
        Row(Modifier.fillMaxWidth().heightIn(min = 78.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WalletThumbnail(card)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(card.name, style = MaterialTheme.typography.titleMedium, color = Ink, maxLines = if (density.fontScale > 1.15f) 3 else 2,
                    overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    FormatMark(card, Muted, Modifier.size(16.dp))
                    Text(card.caption, color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (star) Icon(Icons.Default.Star, "Избранная карта", tint = SelectedInk, modifier = Modifier.size(18.dp))
            if (!star || density.fontScale <= 1.15f) Icon(Icons.Default.ChevronRight, null, tint = Muted, modifier = Modifier.size(20.dp))
        }
        if (!last) HorizontalDivider(Modifier.padding(start = 90.dp, end = 16.dp), color = Border, thickness = .5.dp)
    }
}

/** Show the sculpture itself. A shrunk bitmap of an entire card repeats the name in tiny type. */
@Composable
internal fun WalletThumbnail(card: WalletFace) {
    val context = LocalContext.current
    val art = remember(card.frontCoverPath) { MascotCatalog.art(context, card.frontCoverPath) }
    val colors = remember(art, card.color) { art?.material ?: MatteCardColors.of(card.color) }
    val model = remember(card.frontCoverPath) {
        art?.let { "file:///android_asset/" + it.mascotPath } ?: card.frontCoverPath?.let {
            if (it.startsWith("cards/")) "file:///android_asset/$it" else File(it)
        }
    }
    var loaded by remember(model) { mutableStateOf(false) }
    Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Color(colors.background)),
        contentAlignment = Alignment.Center) {
        if (!loaded) Text(card.name.firstOrNull()?.uppercase() ?: "К", color = Color(colors.foreground),
            style = MaterialTheme.typography.titleLarge)
        if (model != null) AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().then(if (loaded) Modifier.testTag("cover-ready-" + card.name) else Modifier),
            onSuccess = { loaded = true }, onError = { loaded = false })
    }
}
