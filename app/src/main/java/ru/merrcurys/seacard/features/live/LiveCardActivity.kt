package ru.merrcurys.seacard.features.live

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import coil.compose.AsyncImage
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.prefs.SettingsKeys
import ru.merrcurys.seacard.core.design.wallet.*

internal fun LiveShop.openCard(context: Context) {
    context.startActivity(Intent(context, LiveCardActivity::class.java).putExtra("shop", name))
}

class LiveCardActivity : ComponentActivity() {
    private var current: LiveSession? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shop = LiveShop.entries.firstOrNull { it.name == intent.getStringExtra("shop") }
            ?: return finish()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val session = LiveSession(this, shop, lifecycleScope)
        current = session
        setContent {
            SeaCardTheme {
                val visible = session.stage == Stage.CODE && session.code != null
                DisposableEffect(visible) {
                    if (visible) {
                        val prefs=getSharedPreferences(SettingsKeys.PREFS_NAME,MODE_PRIVATE)
                        if(prefs.getBoolean(SettingsKeys.KEY_KEEP_SCREEN_ON,true))
                            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        if(prefs.getBoolean(SettingsKeys.KEY_MAX_BRIGHTNESS,true))
                            window.attributes = window.attributes.apply { screenBrightness = 1f }
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        window.attributes = window.attributes.apply { screenBrightness = -1f }
                    }
                }
                LiveCheckout(session) { forget -> session.close(forget) { finish() } }
            }
        }
    }

    override fun onResume() { super.onResume(); current?.resume() }
    override fun onPause() { current?.pause(); super.onPause() }
    override fun onDestroy() { current?.close(); current = null; super.onDestroy() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveCheckout(session: LiveSession, exit: (Boolean) -> Unit) {
    val shop = session.shop
    var menu by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    BackHandler { exit(false) }
    Scaffold(containerColor = Bg, contentWindowInsets = WindowInsets.safeDrawing, topBar = {
        TopAppBar(
            title = { Text(shop.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) },
            navigationIcon = { IconButton(onClick = { exit(false) }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Кошелёк")
            } },
            actions = {
                if (session.linked) IconButton(onClick = session::toggleFavorite) {
                    Icon(if (session.favorite) Icons.Default.Star else Icons.Default.StarBorder,
                        if (session.favorite) "Из избранного" else "В избранное", tint = Accent)
                }
                if (session.linked || session.web != null) Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Действия с картой") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Сайт магазина") },
                            onClick = { menu = false; session.showSite() })
                        DropdownMenuItem(text = { Text("Отключить карту") },
                            onClick = { menu = false; removing = true })
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg)
        )
    }) { insets ->
        val showSite = session.stage == Stage.SITE
        Column(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (showSite) {
                Row(Modifier.fillMaxWidth().padding(horizontal = WalletGrid.Edge),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, null, tint = Muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(WalletGrid.S))
                    Text(session.domain, Modifier.weight(1f), color = Muted,
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = session::refresh) { Text("Показать код") }
                }
                Text(session.message, Modifier.fillMaxWidth().padding(horizontal = WalletGrid.Edge)
                    .padding(bottom = WalletGrid.S), color = Muted, style = MaterialTheme.typography.bodyMedium)
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
                // Attach a page only for explicit interaction with the store.
                // The checkout has no web layer, even behind the ticket.
                if (showSite) {
                    session.web?.let { browser ->
                        key(browser) {
                            AndroidView(factory = { browser },
                                modifier = Modifier.fillMaxSize().testTag("store-login"),
                                onRelease = { (it.parent as? ViewGroup)?.removeView(it) })
                        }
                    }
                } else Column(Modifier.widthIn(max = 410.dp).fillMaxSize()
                    .background(Bg).verticalScroll(rememberScrollState()).padding(WalletGrid.Edge),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    when (session.stage) {
                        Stage.INTRO -> {
                            LiveHeader(shop, null)
                            Text(if(shop.pdf417)"Динамический штрихкод" else "Динамический QR", style = MaterialTheme.typography.headlineSmall, color = Ink)
                            Text("Войдите на сайте магазина. Карта появится в кошельке, когда магазин выдаст код.",
                                color = Muted, textAlign = TextAlign.Center)
                            Text("Для обновления кода и баланса нужен интернет. Вход сохранится на этом телефоне.",
                                color = Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                            WalletPrimaryButton(onClick = session::open, modifier = Modifier.fillMaxWidth()) {
                                Text("Войти в магазин")
                            }
                        }
                        Stage.CODE -> session.code?.let { code ->
                            LiveTicket(shop, code, session.canRefresh, session::refresh)
                        }
                        Stage.ERROR -> {
                            LiveHeader(shop, null)
                            Text(session.message, textAlign = TextAlign.Center, color = Ink)
                            WalletPrimaryButton(onClick = session::open, modifier = Modifier.fillMaxWidth()) {
                                Text("Повторить")
                            }
                            if (session.web != null) TextButton(onClick = session::showSite) { Text("Открыть сайт магазина") }
                        }
                        Stage.LOADING, Stage.REMOVING -> {
                            Spacer(Modifier.height(64.dp))
                            CircularProgressIndicator(Modifier.size(36.dp))
                            Text(if (session.stage == Stage.LOADING) "Загружаем карту…" else "Закрываем карту…", color = Muted)
                        }
                        Stage.SITE -> Unit
                    }
                }
            }
        }
    }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false }, title = { Text("Отключить карту?") },
        text = { Text("Вход в «" + shop.title + "» на этом телефоне будет удалён из «Кармана». Баллы и другие карты сохранятся.") },
        confirmButton = { TextButton(onClick = { removing = false; exit(true) }) { Text("Отключить") } },
        dismissButton = { TextButton(onClick = { removing = false }) { Text("Отмена") } }
    )
}

@Composable
internal fun LiveTicket(shop: LiveShop, code: LiveReply.Code, canRefresh: Boolean, refresh: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = WalletShapes.large, color = Color.White, shadowElevation = 2.dp) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LiveHeader(shop, code.points)
            Image(bitmap = code.bitmap.asImageBitmap(), contentDescription = (if(shop.pdf417)"Динамический штрихкод " else "Динамический QR ") + shop.title,
                filterQuality = FilterQuality.None, modifier = Modifier.padding(14.dp).widthIn(max = if(shop.pdf417)350.dp else 302.dp)
                    .fillMaxWidth().aspectRatio(code.bitmap.width.toFloat()/code.bitmap.height).testTag("live-qr"))
        }
    }
    OutlinedButton(onClick = refresh, enabled = canRefresh, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
        Icon(Icons.Default.Refresh, null)
        Spacer(Modifier.width(8.dp))
        Text(if(shop.pdf417)"Обновить код" else "Обновить QR")
    }
    Text("Код обновляется автоматически", textAlign = TextAlign.Center,
        color = Muted, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun LiveHeader(shop: LiveShop, points: String?) {
    val colors = remember(shop) { MatteCardColors.of(shop.color) }
    val ink = Color(colors.foreground)
    Surface(Modifier.fillMaxWidth(), shape = WalletShapes.medium, color = Color(colors.background)) {
        Box(contentAlignment = Alignment.CenterStart) {
            MatteCardBackground(colors, Modifier.matchParentSize(), compact = true)
            Column(Modifier.fillMaxWidth(0.65f).padding(start = 20.dp, top = 23.dp, bottom = 18.dp)) {
                Text(shop.club, color = ink,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (points != null) {
                    Text(shop.pointsLabel, color = ink, style = MaterialTheme.typography.bodyMedium)
                    Text(points, color = ink, style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold, modifier = Modifier.testTag("live-balance"))
                }
            }
            AsyncImage(model = shop.illustration, contentDescription = null,
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxWidth(.35f).height(112.dp).padding(6.dp))
        }
    }
}
