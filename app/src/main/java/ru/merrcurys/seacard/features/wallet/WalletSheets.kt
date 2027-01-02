package ru.merrcurys.seacard.features.wallet

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ru.merrcurys.seacard.core.design.wallet.*
import ru.merrcurys.seacard.features.live.LiveShop
import ru.merrcurys.seacard.features.live.openCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddCardSheet(
    live: Map<LiveShop, Boolean>, onDismiss: () -> Unit, onAdd: () -> Unit, onChooseCover: () -> Unit
) {
    val context = LocalContext.current
    var chooseLive by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        AnimatedContent(chooseLive, transitionSpec = {
            val direction = if (targetState) 1 else -1
            (fadeIn(tween(160)) + slideInHorizontally(tween(210)) { direction * it / 6 }) togetherWith
                (fadeOut(tween(100)) + slideOutHorizontally(tween(160)) { -direction * it / 7 })
        }, label = "card source") { shops ->
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = WalletGrid.Edge).padding(bottom = WalletGrid.L),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shops) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ chooseLive = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                        Text("Динамический код", style = MaterialTheme.typography.titleLarge)
                    }
                    LiveShop.entries.forEach { shop ->
                        SheetOption(shop.title, if (shop in live) "Открыть карту" else "Подключить карту",
                            lead = { WalletThumbnail(WalletFace(shop)) }) {
                            onDismiss()
                            shop.openCard(context)
                        }
                    }
                } else {
                    Text("Добавить карту", style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(bottom = 6.dp))
                    SheetOption("Сканировать карту", "Камера, фото или ручной ввод", Icons.Default.QrCodeScanner, primary = true) {
                        onDismiss()
                        onAdd()
                    }
                    SheetOption("Выбрать магазин", "Каталог обложек", Icons.Default.Style) {
                        onDismiss()
                        onChooseCover()
                    }
                    SheetOption("Динамический код", LiveShop.entries.joinToString { it.title }, Icons.Default.Sync) {
                        chooseLive = true
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardActionsSheet(
    face: WalletFace, star: Boolean, dismiss: () -> Unit, onOpen: () -> Unit, toggle: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Panel) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = WalletGrid.Edge).padding(bottom = WalletGrid.L),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WalletThumbnail(face)
                Column {
                    Text(face.name, style = MaterialTheme.typography.titleLarge)
                    Text(face.caption, style = MaterialTheme.typography.bodyMedium, color = Muted)
                }
            }
            SheetOption(if (face.type == "none") "Открыть карту" else "Показать код",
                icon = Icons.Default.CreditCard, onClick = onOpen)
            SheetOption(if (star) "Убрать из избранного" else "Добавить в избранное",
                icon = if (star) Icons.Default.Star else Icons.Default.StarBorder, onClick = toggle)
        }
    }
}

@Composable
private fun SheetOption(
    title: String, subtitle: String? = null, icon: ImageVector? = null, primary: Boolean = false,
    lead: (@Composable () -> Unit)? = null, onClick: () -> Unit
) {
    Surface(onClick = onClick, color = Bg, shape = WalletShapes.medium) {
        Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (lead != null) lead()
            else if (icon != null) Box(Modifier.size(44.dp)
                .background(if (primary) Selected else Panel, WalletShapes.medium), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = if (primary) SelectedInk else Ink)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Icon(Icons.Default.ChevronRight, null, tint = Muted)
        }
    }
}
