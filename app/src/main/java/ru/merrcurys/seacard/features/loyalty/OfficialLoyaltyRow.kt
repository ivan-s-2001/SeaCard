package ru.merrcurys.seacard.features.loyalty

import android.widget.Toast
import android.content.Intent
import ru.merrcurys.seacard.features.watch.WatchSyncActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import ru.merrcurys.seacard.features.quick.QuickWidgetProvider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@Composable
fun OfficialLoyaltyRow() {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Онлайн-карты", modifier=Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            TextButton(onClick={ context.startActivity(Intent(context, WatchSyncActivity::class.java)) }) { Text("Часы") }
            TextButton(onClick={
                if(!QuickWidgetProvider.pin(context)) Toast.makeText(context,"Добавьте виджет «Быстрые карты» в меню рабочего стола",Toast.LENGTH_LONG).show()
            }) { Text("Виджет") }
        }
        OfficialLoyalty.entries.forEach { provider ->
            Card(onClick = { provider.open(context) }, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AsyncImage(
                        model = "file:///android_asset/cards/" +
                            if (provider == OfficialLoyalty.X5) "pyaterochka.webp" else "magnit.webp",
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp, 36.dp).clip(RoundedCornerShape(6.dp))
                    )
                    Column(Modifier.weight(1f)) {
                        Text(provider.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Официальный кабинет · онлайн", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = {
                        if (!provider.pin(context)) {
                            Toast.makeText(context, "Ярлыки не поддерживаются вашим рабочим столом", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "Добавить ярлык: ${provider.title}")
                    }
                }
            }
        }
    }
}
