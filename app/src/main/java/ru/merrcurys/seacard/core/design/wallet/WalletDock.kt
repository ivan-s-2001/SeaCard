package ru.merrcurys.seacard.core.design.wallet

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun WalletDock(purchases: Boolean, onSwitch: () -> Unit, onAction: () -> Unit, enabled: Boolean = true) {
    Column(Modifier.fillMaxWidth()) {
        WalletPrimaryButton(onClick = onAction, enabled = enabled,
            modifier = Modifier.fillMaxWidth().padding(horizontal = WalletGrid.Edge, vertical = WalletGrid.S)) {
            Icon(if (purchases) Icons.Default.QrCodeScanner else Icons.Default.Add, null)
            Spacer(Modifier.width(WalletGrid.S))
            Text(if (purchases) "Сканировать чек" else "Добавить карту", style = MaterialTheme.typography.titleMedium)
        }
        HorizontalDivider(color = Border)
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            MainTab("Карты", Icons.Default.CreditCard, !purchases, onSwitch, Modifier.weight(1f).testTag("tab-cards"))
            MainTab("Покупки", Icons.AutoMirrored.Filled.ReceiptLong, purchases, onSwitch, Modifier.weight(1f).testTag("tab-purchases"))
        }
    }
}

@Composable
private fun MainTab(label: String, icon: ImageVector, selected: Boolean, onSwitch: () -> Unit, modifier: Modifier) {
    val tint = if (selected) Accent else Muted
    Row(modifier.heightIn(min = 56.dp).selectable(selected = selected, role = Role.Tab) {
        if (!selected) onSwitch()
    }.padding(horizontal = WalletGrid.S), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (LocalDensity.current.fontScale <= 1.4f) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = tint, style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}
