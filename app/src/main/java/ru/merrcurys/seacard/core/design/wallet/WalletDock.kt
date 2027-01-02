package ru.merrcurys.seacard.core.design.wallet

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun WalletDock(purchases: Boolean, onCards: () -> Unit, onPurchases: () -> Unit, onAction: () -> Unit) {
    val font = LocalDensity.current.fontScale
    val interaction = remember { MutableInteractionSource() }
    Surface(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth(),
        shape = RoundedCornerShape(32.dp), color = Panel, shadowElevation = 3.dp) {
        BoxWithConstraints(Modifier.padding(6.dp)) {
            val small = maxWidth < 332.dp || font > 1.1f
            val vertical = maxWidth < 280.dp || font > 1.32f
            @Composable fun Action(modifier: Modifier) {
                Button(onAction, modifier.heightIn(min = 52.dp).walletPress(interaction),
                    interactionSource = interaction, shape = RoundedCornerShape(26.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)) {
                    if (!small || vertical) {
                        Icon(if (purchases) Icons.Default.QrCodeScanner else Icons.Default.Add, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(if (purchases) "Сканировать чек" else "Добавить карту",
                        fontSize = if (small) 13.sp else 14.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
                }
            }
            Column {
                if (vertical) Action(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                    Destination("Карты", Icons.Default.CreditCard, !purchases, onCards,
                        Modifier.weight(1f).testTag("tab-cards"))
                    if (!vertical) Action(Modifier.weight(2.16f))
                    Destination("Покупки", Icons.AutoMirrored.Filled.ReceiptLong, purchases, onPurchases,
                        Modifier.weight(1f).testTag("tab-purchases"))
                }
            }
        }
    }
}

@Composable
private fun Destination(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val tint by animateColorAsState(if (selected) Ink else Muted, tween(150), label = "destination")
    val indicator by animateColorAsState(if (selected) Selected else Color.Transparent, tween(160), label = "active")
    Column(modifier.clip(WalletShapes.large).selectable(selected, role = Role.Tab, onClick = onClick)
        .heightIn(min = 56.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(46.dp, 28.dp).background(indicator, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(21.dp), tint = if (selected) SelectedInk else tint)
        }
        Text(label, color = tint, style = MaterialTheme.typography.titleSmall, fontSize = 12.sp, lineHeight = 17.sp)
    }
}
