package ru.merrcurys.seacard.features.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.merrcurys.seacard.BuildConfig
import ru.merrcurys.seacard.core.backup.BackupManager
import ru.merrcurys.seacard.core.db.CardEntity
import ru.merrcurys.seacard.core.db.DatabaseProvider
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.design.applySeaCardSystemBarColors
import ru.merrcurys.seacard.core.design.wallet.*
import ru.merrcurys.seacard.core.update.GithubUpdater
import ru.merrcurys.seacard.core.utils.CoverNames
import java.nio.charset.StandardCharsets

class SettingsActivity : ComponentActivity() {
    private val updater by lazy { GithubUpdater(this) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySeaCardSystemBarColors()
        val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri:Uri? ->
            if(uri!=null) lifecycleScope.launch {
                val result=runCatching { withContext(Dispatchers.IO) {
                    val db=DatabaseProvider.get(this@SettingsActivity)
                    val cards=db.cardDao().getAll()
                    val folders=db.cardFolderDao().getAll()
                    val refs=db.cardFolderRefDao().getAll()
                    (contentResolver.openOutputStream(uri)?:error("Не удалось открыть файл")).use{
                        BackupManager.exportToZip(this@SettingsActivity,cards,folders,refs,it)
                    }
                }}
                Toast.makeText(this@SettingsActivity,if(result.isSuccess)"Резервная копия сохранена" else "Не удалось сохранить копию",Toast.LENGTH_LONG).show()
            }
        }
        val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri:Uri? ->
            if(uri!=null) lifecycleScope.launch {
                val result=runCatching{withContext(Dispatchers.IO){
                    val bytes=(contentResolver.openInputStream(uri)?:error("Не удалось открыть файл")).use{it.readBytes()}
                    if(bytes.size>=4&&bytes[0]==0x50.toByte()&&bytes[1]==0x4B.toByte())
                        BackupManager.importFromZip(this@SettingsActivity,bytes.inputStream())
                    else importLegacyTxt(this@SettingsActivity,String(bytes,StandardCharsets.UTF_8))
                }}
                val message=result.fold(onSuccess={ (count,errors) ->
                    if(errors.isEmpty())"Восстановление завершено. Карт: $count"
                    else "Импортировано: $count. Ошибки: ${errors.take(3).joinToString()}"
                },onFailure={"Не удалось восстановить копию"})
                Toast.makeText(this@SettingsActivity,message,Toast.LENGTH_LONG).show()
            }
        }
        setContent{
            val vm:SettingsViewModel=viewModel()
            val awake by vm.keepScreenOn.collectAsState()
            val bright by vm.maxBrightness.collectAsState()
            SeaCardTheme {
                SettingsScreen(
                    keepScreenOn=awake,onKeepScreenOnChange=vm::setKeepScreenOn,
                    maxBrightness=bright,onMaxBrightnessChange=vm::setMaxBrightness,
                    onBack={finish()},onExport={exportLauncher.launch("karman_backup.zip")},
                    onImport={importLauncher.launch(arrayOf("application/zip","application/x-zip-compressed","text/plain"))},
                    onUpdates={updater.check(true)}
                )
            }
        }
    }
}

/** Импорт из старого формата TXT (построчно name|code|type|...). Без обложек. */
private suspend fun importLegacyTxt(context: Context, content: String): Pair<Int, List<String>> {
    val dao = DatabaseProvider.get(context).cardDao()
    val assetList = context.assets.list("cards")?.toSet() ?: emptySet()
    val errors = mutableListOf<String>()
    var imported = 0
    content.lines().forEach { line ->
        val parts = line.split("|")
        if (parts.size >= 2) {
            val name = parts[0]
            val code = parts[1]
            val type = parts.getOrNull(2) ?: "barcode"
            if (dao.getByNameCodeType(name, code, type) != null) return@forEach
            val coverAsset = if (parts.size >= 7) parts[6] else null
            val fixedCover = if (coverAsset != null && coverAsset.startsWith("cards/") && assetList.contains(coverAsset.removePrefix("cards/"))) {
                coverAsset
            } else {
                val found = CoverNames.coverNameMap.entries.find { it.value.equals(name, ignoreCase = true) }?.key
                if (found != null) "cards/$found" else null
            }
            val addTime = parts.getOrNull(3)?.toLongOrNull() ?: System.currentTimeMillis()
            val usageCount = parts.getOrNull(4)?.toIntOrNull() ?: 0
            val color = parts.getOrNull(5)?.toIntOrNull() ?: 0xFFFFFFFF.toInt()
            try {
                dao.insert(CardEntity(
                    name = name,
                    code = code,
                    type = type,
                    addTime = addTime,
                    usageCount = usageCount,
                    color = color,
                    frontCoverPath = fixedCover,
                    backCoverPath = null,
                    note = null
                ))
                imported++
            } catch (e: Exception) {
                errors.add(name)
            }
        } else if (line.isNotBlank()) {
            errors.add(line)
        }
    }
    return Pair(imported, errors)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(
    keepScreenOn:Boolean,onKeepScreenOnChange:(Boolean)->Unit,
    maxBrightness:Boolean,onMaxBrightnessChange:(Boolean)->Unit,
    onBack:()->Unit,onExport:()->Unit,onImport:()->Unit,onUpdates:()->Unit
){
    val context=LocalContext.current
    val appearance=WalletPalette.appearance
    var themePicker by remember{mutableStateOf(false)}
    var about by remember{mutableStateOf(false)}
    Scaffold(
        containerColor=Bg,contentWindowInsets=WindowInsets.safeDrawing,
        topBar={TopAppBar(title={WalletTitle("Настройки")},navigationIcon={
            IconButton(onClick=onBack){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад")}
        },colors=TopAppBarDefaults.topAppBarColors(containerColor=Bg))}
    ){insets->
        LazyColumn(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets),
            contentPadding=PaddingValues(horizontal=WalletGrid.Edge,vertical=WalletGrid.M),
            verticalArrangement=Arrangement.spacedBy(WalletGrid.S)){
            item{SettingsSection("Внешний вид")}
            item{
                SettingRow(Icons.Default.Palette,"Тема приложения",appearance.label,onClick={themePicker=true})
            }
            item{SettingsSection("На кассе")}
            item{
                SettingsSwitch(Icons.Default.BrightnessHigh,"Максимальная яркость","Только при открытом коде",maxBrightness,onMaxBrightnessChange)
                HorizontalDivider(color=Border)
                SettingsSwitch(Icons.Default.Lightbulb,"Не гасить экран","Пока открыта карта",keepScreenOn,onKeepScreenOnChange)
            }
            item{SettingsSection("Данные")}
            item{
                SettingRow(Icons.Default.CloudUpload,"Создать резервную копию","Карты и чеки в ZIP",onClick=onExport)
                HorizontalDivider(color=Border)
                SettingRow(Icons.Default.CloudDownload,"Восстановить из копии","ZIP или старый TXT",onClick=onImport)
            }
            item{SettingsSection("Приложение")}
            item{
                SettingRow(Icons.Default.Sync,"Обновления","Версия ${BuildConfig.VERSION_NAME}",onClick=onUpdates)
                HorizontalDivider(color=Border)
                SettingRow(Icons.Default.Info,"О приложении",null,onClick={about=true})
            }
        }
    }
    if(themePicker)AlertDialog(onDismissRequest={themePicker=false},title={Text("Тема приложения")},text={
        Column{WalletAppearance.entries.forEach{option->
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).selectable(selected=option==appearance,role=Role.RadioButton,onClick={
                WalletPalette.setAppearance(context,option);themePicker=false
            }),verticalAlignment=Alignment.CenterVertically){
                RadioButton(selected=option==appearance,onClick=null)
                Spacer(Modifier.width(WalletGrid.M));Text(option.label)
            }
        }}
    },confirmButton={TextButton(onClick={themePicker=false}){Text("Закрыть")}})
    if(about)AlertDialog(onDismissRequest={about=false},title={Text("Карман ${BuildConfig.VERSION_NAME}")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Локальный кошелёк на основе SeaCard. Исходный проект: Merrcurys (Александр Себежко). GNU GPL-3.0.")
            Text("Карты и чеки хранятся на устройстве. Проверка чеков в стороннем сервисе включается отдельно.")
            TextButton(onClick={runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/ivan-s-2001/SeaCard")))}}){Text("Исходный код и лицензия")}
            TextButton(onClick={runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/ivan-s-2001/SeaCard/blob/main/PRIVACY.md")))}}){Text("Конфиденциальность")}
        }},confirmButton={TextButton(onClick={about=false}){Text("Закрыть")}})
}
@Composable private fun SettingsSection(title:String){
    Text(title,color=Muted,fontSize=13.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(top=WalletGrid.S,start=WalletGrid.XS))
}
@Composable private fun SettingRow(icon:ImageVector,title:String,detail:String?,onClick:()->Unit){
    val supporting:(@Composable ()->Unit)?=if(detail==null)null else { { Text(detail,color=Muted) } }
    ListItem(headlineContent={Text(title,fontWeight=FontWeight.Medium)},
        supportingContent=supporting,
        leadingContent={Icon(icon,null,tint=Ink)},
        trailingContent={Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,null,tint=Muted)},
        colors=ListItemDefaults.colors(containerColor=Color.Transparent),
        modifier=Modifier.fillMaxWidth().heightIn(min=56.dp).clickable(onClick=onClick))
}
@Composable private fun SettingsSwitch(icon:ImageVector,title:String,detail:String,value:Boolean,change:(Boolean)->Unit){
    ListItem(headlineContent={Text(title,fontWeight=FontWeight.Medium)},supportingContent={Text(detail,color=Muted)},
        leadingContent={Icon(icon,null,tint=Ink)},trailingContent={Switch(checked=value,onCheckedChange=null)},
        colors=ListItemDefaults.colors(containerColor=Color.Transparent),
        modifier=Modifier.fillMaxWidth().heightIn(min=56.dp).toggleable(value=value,role=Role.Switch,onValueChange=change))
}
