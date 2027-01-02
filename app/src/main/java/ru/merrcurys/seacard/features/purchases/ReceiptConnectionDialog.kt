package ru.merrcurys.seacard.features.purchases

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import ru.merrcurys.seacard.core.design.wallet.Muted

/** The API token lives in this dialog only until the user connects or cancels. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReceiptConnectionDialog(
    connected: Boolean,
    connecting: Boolean,
    openAccount: () -> Unit,
    save: (String) -> Unit,
    disconnect: () -> Unit,
    dismiss: () -> Unit
) {
    val secret = remember { TextFieldState() }
    val token = secret.text.toString().trim()
    val valid = token.isNotEmpty() && token.length <= 512 && token.none { it.isWhitespace() || it.isISOControl() }
    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { if (!connecting) dismiss() },
        title = { Text("Товары из чеков") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (connected) {
                    Text("Ключ сохранён на этом телефоне", style = MaterialTheme.typography.titleSmall)
                }
                Text("После подключения «Карман» будет отправлять реквизиты сканируемых чеков в proverkacheka.com. Карты магазинов остаются на телефоне.",
                    style = MaterialTheme.typography.bodyMedium, color = Muted)
                Text("В личном кабинете откройте «Справка», создайте ключ API и вставьте его сюда. Лимиты устанавливает сервис.",
                    style = MaterialTheme.typography.bodyMedium, color = Muted)
                OutlinedButton(onClick = openAccount, enabled = !connecting, modifier = Modifier.fillMaxWidth()) { Text("Личный кабинет") }
                OutlinedSecureTextField(
                    state = secret,
                    label = { Text(if (connected) "Новый ключ API" else "Ключ API") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    isError = secret.text.isNotEmpty() && !valid,
                    enabled = !connecting, modifier = Modifier.fillMaxWidth()
                )
                if (connected) TextButton(onClick = disconnect, enabled = !connecting) {
                    Text("Отключить и удалить ключ", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !connecting, onClick = { save(token) }) {
                Text(if (connecting) "Сохранение…" else if (connected) "Заменить" else "Подключить")
            }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !connecting) { Text("Закрыть") } }
    )
}
