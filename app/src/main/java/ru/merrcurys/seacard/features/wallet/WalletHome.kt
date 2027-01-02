package ru.merrcurys.seacard.features.wallet

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import ru.merrcurys.seacard.core.design.wallet.*
import ru.merrcurys.seacard.domain.entity.Card
import ru.merrcurys.seacard.features.live.LiveCards
import ru.merrcurys.seacard.features.live.openCard
import ru.merrcurys.seacard.features.live.rememberLiveCards
import ru.merrcurys.seacard.features.quick.CardMotionOrigin
import ru.merrcurys.seacard.features.quick.QuickFavorites
import ru.merrcurys.seacard.features.quick.QuickWidgetProvider
import ru.merrcurys.seacard.features.watch.WatchSyncActivity

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WalletHome(
    cards: List<Card>, ready: Boolean, favorites: List<Long>,
    onCard: (Card, CardMotionOrigin?) -> Unit, onAdd: () -> Unit, onChooseCover: () -> Unit,
    onManage: () -> Unit, onSettings: () -> Unit, onFavoritesChanged: () -> Unit,
    onPurchases: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("online-wallet-shortcuts", Context.MODE_PRIVATE) }
    val focus = LocalFocusManager.current
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var listMode by remember { mutableStateOf(prefs.getBoolean("list-mode", false)) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var selectedKey by remember { mutableStateOf<String?>(null) }
    var replace by remember { mutableStateOf(false) }
    var launching by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        launching = false
        onPauseOrDispose { }
    }
    val largeText = LocalDensity.current.fontScale > 1.15f
    val rows = listMode || largeText || query.isNotBlank()
    val entries = remember(cards, favorites) { walletItems(cards, favorites) }
    val searched = remember(entries, query) {
        val q = searchKey(query)
        entries.filter { it.matches(q) }
    }
    val live = rememberLiveCards(context)
    val quick = remember(searched, live, query) {
        liveFaces(live, query, true) + searched.filter { it.favorite }.map { WalletFace(it.card) }
    }
    val others = remember(searched, live, query) {
        liveFaces(live, query, false) + searched.filterNot { it.favorite }.map { WalletFace(it.card) }
    }
    fun open(face: WalletFace, origin: CardMotionOrigin?) {
        if (launching) return
        launching = true
        focus.clearFocus()
        face.live?.openCard(context, origin) ?: onCard(requireNotNull(face.card), origin)
    }
    fun actions(face: WalletFace) {
        focus.clearFocus()
        selectedKey = face.key
    }
    fun search(text: String) {
        query = text
        scroll.requestScrollToItem(0)
    }
    fun filter(stars: Boolean) {
        favoritesOnly = stars
        scroll.requestScrollToItem(0)
    }

    BackHandler(enabled = query.isNotEmpty() || favoritesOnly) {
        if (query.isNotEmpty()) { focus.clearFocus(); search("") } else filter(false)
    }
    Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            modifier = Modifier.widthIn(max = WalletGrid.MaxContent).fillMaxSize(),
            containerColor = Bg, contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = { WalletTitle("Мои карты", large = true) },
                    actions = {
                        if (!largeText && query.isBlank()) FilledTonalIconButton(
                            onClick = {
                                listMode = !listMode
                                prefs.edit().putBoolean("list-mode", listMode).apply()
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Panel, contentColor = Ink)
                        ) {
                            Crossfade(rows, animationSpec = tween(150), label = "layout") {
                                Icon(if (it) Icons.Default.ViewAgenda else Icons.AutoMirrored.Filled.ViewList,
                                    if (it) "Показать стопку" else "Показать список")
                            }
                        }
                        Box {
                            FilledTonalIconButton(onClick={menu=true},colors=IconButtonDefaults.filledTonalIconButtonColors(containerColor=Panel,contentColor=Ink)){Icon(Icons.Default.MoreVert,"Инструменты")}
                            DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
                                DropdownMenuItem(text={Text("Виджет на экран")},leadingIcon={Icon(Icons.Default.Widgets,null)},onClick={
                                    menu=false
                                    if(!QuickWidgetProvider.pin(context))Toast.makeText(context,"Добавьте виджет «Быстрые карты» в меню рабочего стола",Toast.LENGTH_LONG).show()
                                })
                                DropdownMenuItem(text={Text("Управление картами")},leadingIcon={Icon(Icons.Default.Edit,null)},onClick={menu=false;onManage()})
                                DropdownMenuItem(text={Text("Часы")},leadingIcon={Icon(Icons.Default.Watch,null)},onClick={
                                    menu=false;context.startActivity(Intent(context,WatchSyncActivity::class.java))
                                })
                                DropdownMenuItem(text={Text("Настройки")},leadingIcon={Icon(Icons.Default.Settings,null)},onClick={menu=false;onSettings()})
                            }
                        }
                        Spacer(Modifier.width(WalletGrid.S))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg, titleContentColor = Ink)
                )
            },
            bottomBar = {
                if (!WindowInsets.isImeVisible) WalletDock(false,
                    onCards = { scope.launch { scroll.animateScrollToItem(0) } },
                    onPurchases = onPurchases, onAction = { focus.clearFocus(); adding = true })
            }
        ) { insets ->
            LazyColumn(
                state = scroll,
                modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)
                    .imePadding().testTag("wallet-list"),
                contentPadding = PaddingValues(start = WalletGrid.Edge, end = WalletGrid.Edge,
                    top = WalletGrid.S, bottom = WalletGrid.L)
            ) {
                item(key = "search") {
                    WalletSearchField(query, ::search, "Найти карту")
                    WalletSegments("Все", "Избранные", favoritesOnly, ::filter,
                        Modifier.padding(top = 10.dp, bottom = 16.dp), quick.size + others.size, quick.size)
                }
                if (quick.isNotEmpty()) {
                    if (!favoritesOnly) item("favorites-label") { Section("Избранное", quick.size) }
                    walletCards(quick, true, rows, ::open, ::actions)
                }
                if (!favoritesOnly && others.isNotEmpty()) {
                    if (quick.isNotEmpty()) item("other-label") {
                        Spacer(Modifier.height(WalletGrid.L))
                        Section("Остальные карты", others.size)
                    }
                    walletCards(others, false, rows, ::open, ::actions)
                }
                if (quick.isEmpty() && (favoritesOnly || others.isEmpty())) item("empty") {
                    Column(Modifier.fillMaxWidth().padding(vertical = WalletGrid.L),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        when {
                            !ready -> LinearProgressIndicator(Modifier.fillMaxWidth(.56f))
                            query.isNotBlank() -> {
                                Icon(Icons.Default.SearchOff, null, Modifier.size(36.dp), tint = Muted)
                                Text("По запросу ничего не найдено", textAlign = TextAlign.Center)
                                TextButton(onClick = { search("") }) { Text("Сбросить поиск") }
                            }
                            favoritesOnly -> {
                                Icon(Icons.Default.StarBorder, null, Modifier.size(42.dp), tint = Muted)
                                Text("Пока нет избранных карт", style = MaterialTheme.typography.titleLarge)
                                Text("Удерживайте карту, чтобы добавить её в избранное.",
                                    color = Muted, textAlign = TextAlign.Center)
                                TextButton(onClick = { filter(false) }) { Text("Посмотреть все карты") }
                            }
                            else -> {
                                Icon(Icons.Default.Wallet, null, Modifier.size(48.dp), tint = Muted)
                                Text("Пока нет карт", style = MaterialTheme.typography.headlineSmall)
                                Text("Отсканируйте код с карты или выберите магазин.",
                                    color = Muted, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
    }

    if (adding) AddCardSheet(live, onDismiss = { adding = false }, onAdd, onChooseCover)
    val selected = selectedKey?.let { k -> quick.find { it.key == k } ?: others.find { it.key == k } }
    if (selected != null) {
        val star = selected in quick
        fun clear() { selectedKey = null; replace = false }
        fun toggle() {
            selected.card?.let {
                QuickFavorites.toggle(context, it.id)
                onFavoritesChanged()
            }
            selected.live?.let { LiveCards(context).setFavorite(it, !star) }
            clear()
        }
        if (replace) AlertDialog(
            onDismissRequest = ::clear, title = { Text("Заменить последнюю карту?") },
            text = { Text("В виджете уже четыре карты. Последняя останется в кошельке.") },
            confirmButton = { TextButton(onClick = ::toggle) { Text("Заменить") } },
            dismissButton = { TextButton(onClick = ::clear) { Text("Отмена") } }
        ) else CardActionsSheet(selected, star, ::clear, onOpen = { clear(); open(selected, null) }) {
            if (selected.card != null && !star && QuickFavorites.ids(context).size >= QuickFavorites.MAX_SLOTS)
                replace = true
            else toggle()
        }
    }
}

@Composable
private fun Section(label: String, count: Int) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = Ink)
        Spacer(Modifier.width(8.dp))
        Text(count.toString(), style = MaterialTheme.typography.bodyMedium, color = Muted)
    }
}

private fun LazyListScope.walletCards(
    cards: List<WalletFace>, star: Boolean, rows: Boolean,
    open: (WalletFace, CardMotionOrigin?) -> Unit, actions: (WalletFace) -> Unit
) {
    itemsIndexed(cards, key = { _, card -> card.key }) { index, card ->
        AnimatedContent(
            targetState = rows,
            modifier = Modifier.animateItem(fadeInSpec = tween(150), placementSpec = tween(230), fadeOutSpec = null),
            transitionSpec = {
                (fadeIn(tween(145, delayMillis = 35)) togetherWith fadeOut(tween(95)))
                    .using(SizeTransform(clip = false) { _, _ -> tween(190) })
            }, label = "card layout"
        ) { asRow ->
            WalletCardItem(card, star, asRow, index == 0, index == cards.lastIndex,
                modifier = Modifier, open = open, actions = actions)
        }
    }
}
