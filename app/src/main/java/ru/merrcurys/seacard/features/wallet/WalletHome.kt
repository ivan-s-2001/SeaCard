package ru.merrcurys.seacard.features.wallet

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.merrcurys.seacard.core.design.wallet.*
import ru.merrcurys.seacard.domain.entity.Card
import ru.merrcurys.seacard.features.loyalty.OfficialLoyalty
import ru.merrcurys.seacard.features.quick.CardMotionOrigin
import ru.merrcurys.seacard.features.quick.QuickFavorites
import ru.merrcurys.seacard.features.quick.QuickWidgetProvider
import ru.merrcurys.seacard.features.scan.CardEntry
import ru.merrcurys.seacard.features.watch.WatchSyncActivity

private enum class AddPage { METHODS, ACCOUNTS }

@Composable
fun WalletHome(
    cards: List<Card>, ready: Boolean, favorites: List<Long>,
    onCard: (Card, CardMotionOrigin?) -> Unit, revision: Int,
    onAdd: (CardEntry) -> Unit, onDetails: (Card) -> Unit,
    onChooseCover: () -> Unit, onManage: () -> Unit, onSettings: () -> Unit, onPurchases: () -> Unit
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val prefs = remember(context) { context.getSharedPreferences("online-wallet-shortcuts", Context.MODE_PRIVATE) }
    var online by remember {
        mutableStateOf(OnlineWalletSelection.normalize(prefs.getStringSet("providers", emptySet()).orEmpty()))
    }
    var onlineFavorites by remember {
        mutableStateOf(prefs.getStringSet("linked-favorites", emptySet()).orEmpty().intersect(online))
    }
    fun saveLinked(stores: Set<String>, stars: Set<String>) {
        online = stores
        onlineFavorites = stars.intersect(stores)
        prefs.edit().putStringSet("providers", online).putStringSet("linked-favorites", onlineFavorites).apply()
    }
    var listMode by remember { mutableStateOf(prefs.getBoolean("list-mode", false)) }
    val largeText = LocalDensity.current.fontScale > 1.15f
    val compactRows = listMode || largeText
    val illustrated = rememberMascotStyle()
    var menu by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf<AddPage?>(null) }
    var managingKey by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf<OnlineWalletCard?>(null) }
    var replacing by rememberSaveable { mutableStateOf<Long?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var seenRevision by rememberSaveable { mutableIntStateOf(revision) }
    val list = rememberLazyListState()
    fun resetFilter() {
        focus.clearFocus()
        favoritesOnly = false
        query = ""
        list.requestScrollToItem(0)
    }
    LaunchedEffect(revision) {
        if (seenRevision != revision) {
            seenRevision = revision
            resetFilter()
        }
    }
    val collection = remember(cards, favorites, online, onlineFavorites) {
        walletItems(cards, favorites, online, onlineFavorites)
    }
    val found = remember(collection, query) {
        val key = searchKey(query)
        if (key.isEmpty()) collection else collection.filter { it.matches(key) }
    }
    val starred = remember(found) { found.filter { it.favorite } }
    val visible = if (favoritesOnly) starred else found
    val manage = collection.firstOrNull { it.face.key == managingKey }

    fun open(face: WalletFace, origin: CardMotionOrigin?) {
        focus.clearFocus()
        when (face) {
            is WalletFace.Local -> onCard(face.card, origin)
            is WalletFace.Linked -> face.card.provider.open(context, face.card.storefront)
        }
    }
    fun manageCard(face: WalletFace) {
        focus.clearFocus()
        managingKey = face.key
    }
    BackHandler(enabled = query.isNotEmpty() || favoritesOnly) {
        if (query.isNotEmpty()) {
            query = ""
            focus.clearFocus()
            list.requestScrollToItem(0)
        } else resetFilter()
    }

    WalletScaffold(
        title = "Мои карты",
        actions = {
            if (!largeText && collection.isNotEmpty()) {
                IconButton(onClick = {
                    listMode = !listMode
                    prefs.edit().putBoolean("list-mode", listMode).apply()
                    list.requestScrollToItem(0)
                }) {
                    if (listMode) Icon(Icons.Default.ViewAgenda, "Показать стопку")
                    else Icon(Icons.AutoMirrored.Filled.ViewList, "Показать список")
                }
            }
            Box {
                IconButton(onClick = { focus.clearFocus(); menu = true }) { Icon(Icons.Default.MoreVert, "Инструменты") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Управление картами") }, leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = { menu = false; onManage() })
                    DropdownMenuItem(text = { Text("Виджет на экран") }, leadingIcon = { Icon(Icons.Default.Widgets, null) },
                        onClick = {
                            menu = false
                            if (!QuickWidgetProvider.pin(context)) Toast.makeText(context,
                                "Добавьте виджет «Быстрые карты» в меню рабочего стола", Toast.LENGTH_LONG).show()
                        })
                    DropdownMenuItem(text = { Text("Часы") }, leadingIcon = { Icon(Icons.Default.Watch, null) },
                        onClick = { menu = false; context.startActivity(Intent(context, WatchSyncActivity::class.java)) })
                    DropdownMenuItem(text = { Text("Настройки") }, leadingIcon = { Icon(Icons.Default.Settings, null) },
                        onClick = { menu = false; onSettings() })
                }
            }
        },
        bottomBar = {
            WalletDock(purchases = false, onSwitch = onPurchases, onAction = {
                focus.clearFocus()
                page = AddPage.METHODS
            })
        }
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
            if (collection.isNotEmpty() || query.isNotEmpty()) {
                WalletSearchField(query, {
                    query = it.take(100)
                    list.requestScrollToItem(0)
                }, "Найти карту", Modifier.padding(horizontal = WalletGrid.Edge, vertical = WalletGrid.S))
            }
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().testTag("wallet-list"),
                contentPadding = PaddingValues(start = WalletGrid.Edge, end = WalletGrid.Edge, bottom = WalletGrid.L),
                verticalArrangement = Arrangement.spacedBy(WalletGrid.S)
            ) {
                if (collection.isNotEmpty()) item(key = "filters") {
                    WalletFilters(found.size, starred.size, favoritesOnly) {
                        favoritesOnly = it
                        focus.clearFocus()
                        list.requestScrollToItem(0)
                    }
                }
                when {
                    !ready && collection.isEmpty() -> item {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = WalletGrid.L))
                    }
                    collection.isEmpty() -> item {
                        WalletEmpty("Пока нет карт", "Отсканируйте код с пластиковой карты или выберите снимок из галереи.",
                            Icons.Default.Wallet, "Открыть каталог", onChooseCover)
                    }
                    found.isEmpty() -> item {
                        WalletEmpty("По запросу ничего не найдено", "Попробуйте название магазина или последние четыре цифры номера.",
                            Icons.Default.SearchOff, "Сбросить поиск", { query = ""; focus.clearFocus() })
                    }
                    visible.isEmpty() -> item {
                        WalletEmpty(if (query.isBlank()) "Пока нет избранных карт" else "В избранном совпадений нет",
                            if (query.isBlank()) "Удерживайте карту и выберите «В избранное»." else "Есть совпадения среди остальных карт.",
                            Icons.Default.StarBorder, if (query.isBlank()) "Посмотреть все карты" else "Показать найденные",
                            { favoritesOnly = false; focus.clearFocus() })
                    }
                    compactRows -> items(visible, key = { it.face.key }) { item ->
                        WalletCardRow(item, illustrated, Modifier.animateItem(fadeInSpec = tween(120), fadeOutSpec = null),
                            onManage = { manageCard(item.face) }, onClick = { open(item.face, null) })
                    }
                    else -> items(visible.chunked(8), key = { "deck-" + it.first().face.key }) { deck ->
                        WalletDeck(deck, illustrated, onManage = ::manageCard, onCard = ::open)
                    }
                }
            }
        }
    }

    if (manage != null) {
        val face = manage.face
        WalletSheet(face.name, onDismiss = { managingKey = null }) {
            WalletOption(if (manage.favorite) "Убрать из избранного" else "В избранное",
                if (manage.favorite) Icons.Default.StarBorder else Icons.Default.Star) {
                managingKey = null
                when (face) {
                    is WalletFace.Linked -> {
                        val key = face.card.name
                        saveLinked(online, if (manage.favorite) onlineFavorites - key else onlineFavorites + key)
                    }
                    is WalletFace.Local -> {
                        if (!manage.favorite && favorites.size == QuickFavorites.MAX_SLOTS) replacing = face.card.id
                        else QuickFavorites.toggle(context, face.card.id)
                    }
                }
            }
            when (face) {
                is WalletFace.Local -> WalletOption("О карте", Icons.Default.CreditCard, "Обложка, заметка и редактирование") {
                    managingKey = null
                    onDetails(face.card)
                }
                is WalletFace.Linked -> WalletOption("Убрать карту", Icons.Default.RemoveCircleOutline, destructive = true) {
                    managingKey = null
                    removing = face.card
                }
            }
        }
    }
    replacing?.let { id ->
        val last = cards.firstOrNull { it.id == favorites.lastOrNull() }
        AlertDialog(onDismissRequest = { replacing = null }, title = { Text("Заменить избранную карту?") },
            text = { Text("В виджете четыре места. Карта «${last?.name.orEmpty()}» останется в кошельке.") },
            dismissButton = { TextButton(onClick = { replacing = null }) { Text("Отмена") } },
            confirmButton = { TextButton(onClick = {
                if (id !in favorites && cards.any { it.id == id }) QuickFavorites.toggle(context, id)
                replacing = null
            }) { Text("Заменить") } })
    }
    removing?.let { card ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("Убрать карту из кошелька?") },
            text = { Text("Карта «${card.title}» исчезнет из кошелька. Аккаунт магазина сохранится.") },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Отмена") } },
            confirmButton = { TextButton(onClick = {
                saveLinked(online - card.name, onlineFavorites - card.name)
                removing = null
            }) { Text("Убрать", color = MaterialTheme.colorScheme.error) } })
    }
    val accounts = page == AddPage.ACCOUNTS
    if (page != null) WalletSheet(
        if (accounts) "Аккаунт магазина" else "Добавить карту",
        onDismiss = { page = null },
        onBack = if (accounts) ({ page = AddPage.METHODS }) else null,
        backLabel = "Назад к добавлению"
    ) {
        if (!accounts) {
            fun launch(entry: CardEntry) { page = null; onAdd(entry) }
            WalletOption("Сканировать карту", Icons.Default.QrCodeScanner, "Камерой телефона") { launch(CardEntry.CAMERA) }
            WalletOption("Из галереи", Icons.Default.Photo, "Фото или снимок экрана") { launch(CardEntry.GALLERY) }
            WalletOption("Ввести номер", Icons.Default.Edit) { launch(CardEntry.MANUAL) }
            WalletOption("Выбрать магазин", Icons.Default.Storefront, "Каталог обложек") {
                page = null
                onChooseCover()
            }
            WalletOption("Без штрихкода", Icons.Default.CreditCardOff) { launch(CardEntry.NO_CODE) }
            HorizontalDivider(color = Border)
            WalletOption("Аккаунт магазина", Icons.Default.Language, "Пятёрочка, Перекрёсток и Магнит") {
                page = AddPage.ACCOUNTS
            }
        } else {
            Text("Для входа и обновления QR нужен интернет.", style = MaterialTheme.typography.bodyMedium, color = Muted)
            PartnerProviders.entries.forEach { partner ->
                val provider = OfficialLoyalty.valueOf(partner.name)
                val exists = online.containsAll(OnlineWalletSelection.group(provider))
                Surface(onClick = {
                    page = null
                    saveLinked(OnlineWalletSelection.add(online, provider), onlineFavorites)
                    resetFilter()
                    provider.open(context)
                }, shape = WalletShapes.medium, color = Panel) {
                    Row(Modifier.fillMaxWidth().heightIn(min = WalletGrid.Row).padding(vertical = WalletGrid.S),
                        horizontalArrangement = Arrangement.spacedBy(WalletGrid.M), verticalAlignment = Alignment.CenterVertically) {
                        StoreLogo("file:///android_asset/cards/" + partner.logo, partner.title)
                        Column(Modifier.weight(1f)) {
                            Text(partner.signInLabel, style = MaterialTheme.typography.titleMedium)
                            Text(when {
                                exists -> "Уже в кошельке"
                                partner == PartnerProviders.X5 -> "Пятёрочка и Перекрёсток"
                                else -> "Магнит"
                            }, style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun WalletFilters(all: Int, starred: Int, onlyStarred: Boolean, onSelect: (Boolean) -> Unit) {
    val large = LocalDensity.current.fontScale > 1.3f
    Row(Modifier.fillMaxWidth().padding(bottom = WalletGrid.S)
        .background(MaterialTheme.colorScheme.secondaryContainer, WalletShapes.medium)
        .padding(WalletGrid.XS).selectableGroup()) {
        listOf(false, true).forEach { favorite ->
            val selected = onlyStarred == favorite
            val surface by animateColorAsState(if (selected) Panel else Color.Transparent, tween(150), label = "filter")
            val ink = if (selected) Ink else Muted
            Row(
                Modifier.weight(1f).clip(WalletShapes.medium).background(surface)
                    .selectable(selected, role = Role.Tab) { onSelect(favorite) }
                    .heightIn(min = WalletGrid.Touch).padding(horizontal = WalletGrid.XS),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (favorite) "Избранное" else "Все карты", color = ink, style = MaterialTheme.typography.labelLarge)
                if (!large) Text((if (favorite) starred else all).toString(), color = if (selected) Accent else Muted,
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}
