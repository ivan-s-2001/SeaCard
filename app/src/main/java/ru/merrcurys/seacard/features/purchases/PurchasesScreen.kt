package ru.merrcurys.seacard.features.purchases

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.merrcurys.seacard.core.design.wallet.*
import ru.merrcurys.seacard.features.scan.ScanCardActivity
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ru = Locale.forLanguageTag("ru-RU")
private fun money(kopecks: Long) = NumberFormat.getCurrencyInstance(ru).format(BigDecimal.valueOf(kopecks, 2))
private val dateFormat = DateTimeFormatter.ofPattern("d MMMM uuuu, HH:mm", ru)
private val monthFormat = DateTimeFormatter.ofPattern("LLLL uuuu", ru)
private fun YearMonth.label() = format(monthFormat).replaceFirstChar { it.titlecase(ru) }

@Composable
fun PurchasesScreen(onCards: () -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var receipts by remember { mutableStateOf<List<SavedReceipt>>(emptyList()) }
    var ready by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var inputError by rememberSaveable { mutableStateOf<String?>(null) }
    var input by rememberSaveable { mutableStateOf("") }
    var manual by rememberSaveable { mutableStateOf(false) }
    var pendingRaw by rememberSaveable { mutableStateOf<String?>(null) }
    var shop by rememberSaveable { mutableStateOf("") }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var period by rememberSaveable { mutableStateOf<String?>(null) }
    val months = remember(receipts) { receiptMonths(receipts) }
    val month = months.firstOrNull { it.toString() == period }
    val history = remember(receipts, month, query) { ReceiptHistory(receipts, month, query) }
    val pending = remember(pendingRaw) { pendingRaw?.let(FiscalReceipt::parse) }
    val selected = receipts.firstOrNull { it.fiscal.key == selectedKey }

    fun clearFilters() {
        focus.clearFocus()
        query = ""
        period = null
        list.requestScrollToItem(0)
    }
    BackHandler(enabled = (query.isNotEmpty() || period != null) && !manual && selected == null && pending == null) {
        if (query.isNotEmpty()) { query = ""; focus.clearFocus() } else clearFilters()
    }
    suspend fun reload() {
        loadFailed = false
        try {
            receipts = withContext(Dispatchers.IO) { ReceiptStore(context).use { it.all() } }
            if (period != null && receiptMonths(receipts).none { it.toString() == period }) period = null
            ready = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadFailed = true
            ready = false
        }
    }
    LaunchedEffect(Unit) { reload() }

    // One writer, with a handle scoped to the IO task so leaving a tab cannot close a running transaction.
    fun write(failure: String, action: (ReceiptStore) -> Unit, success: () -> Unit) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { ReceiptStore(context).use(action) }
                success()
                reload()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = failure
            } finally { saving = false }
        }
    }

    fun receive(raw: String) {
        val parsed = FiscalReceipt.parse(raw)
        val problem = when {
            parsed == null -> "Это не QR кассового чека. Проверьте строку целиком."
            receipts.any { it.fiscal.key == parsed.key } -> "Этот чек уже добавлен"
            else -> null
        }
        if (problem != null) {
            if (manual) inputError = problem else error = problem
            return
        }
        shop = ""
        pendingRaw = raw
        manual = false
        input = ""
        inputError = null
    }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) receive(result.data?.getStringExtra(ScanCardActivity.RESULT_BARCODE_CODE).orEmpty())
    }
    fun importFile(uri: Uri) {
        var count = 0
        write("Не удалось импортировать чеки. Выберите JSON электронного чека до 2 МБ.", { db ->
            val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= 2_000_000)
                    out.write(buffer, 0, n)
                }
                out.toString("UTF-8")
            } ?: error("file")
            val details = ReceiptImport.read(text)
            require(details.isNotEmpty())
            count = db.importDetailed(details)
        }) {
            if (count > 0) clearFilters()
            android.widget.Toast.makeText(context, "Обработано чеков с товарами: " + count, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::importFile) }
    fun startManual() { focus.clearFocus(); inputError = null; manual = true }
    WalletScaffold(
        title = "Мои покупки",
        actions = {
            IconButton(enabled = !saving, onClick = {
                focus.clearFocus()
                importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }) { Icon(Icons.Default.FileOpen, "Импортировать чеки JSON") }
            IconButton(enabled = !saving, onClick = ::startManual) { Icon(Icons.Default.Edit, "Ввести QR вручную") }
        },
        bottomBar = {
            WalletDock(purchases = true, onSwitch = onCards, onAction = {
                scanner.launch(Intent(context, ScanCardActivity::class.java)
                    .putExtra(ScanCardActivity.EXTRA_BARCODE_PICK_ONLY, true).putExtra("receipt_scan", true))
            }, enabled = !saving)
        }
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
            if (receipts.isNotEmpty() && ready) {
                WalletSearchField(query, { query = it.take(100); list.requestScrollToItem(0) },
                    "Магазин или товар", Modifier.padding(horizontal = WalletGrid.Edge, vertical = WalletGrid.S))
            }
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(
                state = list, modifier = Modifier.fillMaxSize().testTag("purchases-list"),
                contentPadding = PaddingValues(horizontal = WalletGrid.Edge, vertical = WalletGrid.S),
                verticalArrangement = Arrangement.spacedBy(WalletGrid.S)
            ) {
                when {
                    loadFailed -> item {
                        WalletEmpty("Не удалось открыть покупки", "Попробуйте загрузить чеки ещё раз.", Icons.AutoMirrored.Filled.ReceiptLong,
                            "Повторить", { scope.launch { reload() } })
                    }
                    !ready -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    receipts.isEmpty() -> item {
                        WalletEmpty("Пока нет чеков", "Отсканируйте QR с чека. Сумма и дата сохранятся на телефоне.",
                            Icons.AutoMirrored.Filled.ReceiptLong, "Ввести QR вручную", ::startManual)
                    }
                    else -> {
                        item(key = "summary") {
                            ReceiptSummary(history, month, months, query.isNotBlank()) {
                                focus.clearFocus()
                                period = it?.toString()
                                list.requestScrollToItem(0)
                            }
                        }
                        if (history.rows.isEmpty()) item {
                            WalletEmpty("Чеки не найдены", "Проверьте название или выберите другой период.",
                                Icons.Default.SearchOff, "Сбросить фильтры", ::clearFilters)
                        } else {
                            item { Text("История", style = MaterialTheme.typography.titleLarge,
                                color = Ink, modifier = Modifier.padding(top = WalletGrid.S)) }
                            items(history.rows, key = { it.fiscal.key }) { receipt ->
                                ReceiptRow(receipt) {
                                    focus.clearFocus()
                                    selectedKey = receipt.fiscal.key
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (manual) {
        fun cancel() { manual = false; input = ""; inputError = null }
        AlertDialog(onDismissRequest = ::cancel, title = { Text("QR чека") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Вставьте строку из QR-кода кассового чека.", color = Muted)
                    Spacer(Modifier.height(WalletGrid.S))
                    WalletFormField(input, { input = it; inputError = null }, "Данные чека", singleLine = false, isError = inputError != null)
                    inputError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton(enabled = input.isNotBlank(), onClick = { receive(input) }) { Text("Продолжить") } },
            dismissButton = { TextButton(onClick = ::cancel) { Text("Отмена") } })
    }
    if (pending != null) {
        AlertDialog(onDismissRequest = { if (!saving) pendingRaw = null }, title = { Text("Добавить чек") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(WalletGrid.M)) {
                    Text(money(pending.kopecks), style = MaterialTheme.typography.headlineSmall, color = Ink)
                    Text(pending.time.format(dateFormat) + " · " + pending.operationLabel, color = Muted)
                    WalletFormField(shop, { shop = it.take(100) }, "Магазин (необязательно)", readOnly = saving)
                    Text("Из QR сохранятся сумма и реквизиты. Список товаров можно добавить из файла JSON. Чек не проверяется в ФНС.",
                        color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(enabled = !saving, onClick = {
                    var inserted = false
                    val name = shop
                    write("Не удалось сохранить чек", { inserted = it.insert(pending, name) }) {
                        pendingRaw = null
                        if (inserted) clearFilters() else error = "Этот чек уже добавлен"
                    }
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(enabled = !saving, onClick = { pendingRaw = null }) { Text("Отмена") } })
    }
    if (selected != null) ReceiptDetails(selected, saving, onDismiss = { if (!saving) selectedKey = null }) {
        write("Не удалось удалить чек", { it.delete(selected.fiscal.key) }) { selectedKey = null }
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("Чек") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("Понятно") } })
    }
}

@Composable
private fun ReceiptSummary(
    history: ReceiptHistory, current: YearMonth?, months: List<YearMonth>, filtered: Boolean,
    onSelect: (YearMonth?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val searching = walletKeyboardOpen()
    Surface(color = if (searching) Color.Transparent else Panel, shape = WalletShapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(if (searching) 0.dp else WalletGrid.Edge), verticalArrangement = Arrangement.spacedBy(WalletGrid.XS)) {
            Box {
                Surface(onClick = { expanded = true }, shape = WalletShapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
                    Row(Modifier.heightIn(min = WalletGrid.Touch).padding(horizontal = WalletGrid.M),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WalletGrid.S)) {
                        Icon(Icons.Default.DateRange, null, Modifier.size(20.dp))
                        Text(current?.label() ?: "За всё время", style = MaterialTheme.typography.labelLarge)
                        Icon(Icons.Default.ExpandMore, "Выбрать период", Modifier.size(20.dp))
                    }
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("За всё время") }, onClick = { expanded = false; onSelect(null) })
                    months.forEach { month ->
                        DropdownMenuItem(text = { Text(month.label()) }, onClick = { expanded = false; onSelect(month) })
                    }
                }
            }
            if (!searching) {
                Spacer(Modifier.height(WalletGrid.XS))
                Text(if (filtered) "По найденным чекам" else "Расходы", color = Muted, style = MaterialTheme.typography.bodyMedium)
                Text(money(history.total), color = Ink, style = MaterialTheme.typography.headlineMedium)
                Text("Чеков: ${history.rows.size}  ·  Возвраты: ${money(history.returned)}", color = Muted, style = MaterialTheme.typography.bodySmall)
                if (history.hasOtherOperations) Text("В сумму входят только покупки и их возвраты.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ReceiptRow(receipt: SavedReceipt, onClick: () -> Unit) {
    val fiscal = receipt.fiscal
    val refund = fiscal.operation == 2
    val amount = (if (refund) "−" else "") + money(fiscal.kopecks)
    val stacked = LocalDensity.current.fontScale > 1.15f || amount.length > 11
    Surface(onClick = onClick, color = Panel, shape = WalletShapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(WalletGrid.M), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(WalletGrid.M)) {
            Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.primaryContainer, WalletShapes.small),
                contentAlignment = Alignment.Center) {
                Icon(if (refund) Icons.AutoMirrored.Filled.Undo else Icons.AutoMirrored.Filled.ReceiptLong, null, Modifier.size(21.dp), tint = Accent)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(WalletGrid.XS)) {
                Text(receipt.shop.ifBlank { fiscal.operationLabel }, style = MaterialTheme.typography.titleMedium, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Text(fiscal.time.format(dateFormat), style = MaterialTheme.typography.bodySmall, color = Muted)
                if (fiscal.operation != 1 && receipt.shop.isNotBlank()) Text(fiscal.operationLabel,
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                if (stacked) Text(amount, style = MaterialTheme.typography.titleMedium, color = if (refund) Accent else Ink)
            }
            if (!stacked) Text(amount, style = MaterialTheme.typography.titleMedium, color = if (refund) Accent else Ink)
        }
    }
}

@Composable
private fun ReceiptDetails(receipt: SavedReceipt, saving: Boolean, onDismiss: () -> Unit, onDelete: () -> Unit) {
    var confirm by rememberSaveable(receipt.fiscal.key) { mutableStateOf(false) }
    val fiscal = receipt.fiscal
    WalletSheet(receipt.shop.ifBlank { fiscal.operationLabel }, onDismiss) {
        Text(money(fiscal.kopecks), style = MaterialTheme.typography.headlineMedium)
        Text(fiscal.time.format(dateFormat) + " · " + fiscal.operationLabel, color = Muted)
        HorizontalDivider(Modifier.padding(vertical = WalletGrid.M), color = Border)
        if (receipt.lines.isEmpty()) Text("Список товаров не получен. Чек не проверен ФНС.", color = Muted)
        else {
            Text("Товары", style = MaterialTheme.typography.titleLarge)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(WalletGrid.M)) {
                items(receipt.lines) { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(WalletGrid.S)) {
                        Column(Modifier.weight(1f)) {
                            Text(line.name)
                            Text("× " + line.quantity, color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(money(line.kopecks), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Text("Из файла. Подлинность не проверялась.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Text("ФН: ${fiscal.fn}\nФД: ${fiscal.fd}\nФП: ${fiscal.fp}", color = Muted,
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = WalletGrid.M))
        TextButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Удалить", color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { if (!saving) confirm = false }, title = { Text("Удалить чек из истории?") },
        text = { Text("Сумма за выбранный период будет пересчитана.") },
        confirmButton = { TextButton(enabled = !saving, onClick = onDelete) { Text("Удалить чек", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(enabled = !saving, onClick = { confirm = false }) { Text("Отмена") } })
}
