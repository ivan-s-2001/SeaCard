package ru.merrcurys.seacard.features.watch

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import ru.merrcurys.seacard.core.design.wallet.WalletPalette
import ru.merrcurys.seacard.core.design.applySeaCardSystemBarColors
import androidx.core.content.res.ResourcesCompat
import ru.merrcurys.seacard.R
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.core.content.edit
import com.google.android.gms.wearable.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.merrcurys.seacard.core.db.DatabaseProvider
import ru.merrcurys.seacard.watchcommon.*

/**
 * User chooses only static cards. No automatic transfer of the entire wallet,
 * no copying official sessions, short-lived loyalty/payment QR, or notes.
 */
class WatchSyncActivity : ComponentActivity(), DataClient.OnDataChangedListener {
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private lateinit var confirm: CheckBox
    private lateinit var sync: Button
    private lateinit var export: Button
    private lateinit var clear: Button
    private lateinit var body: LinearLayout
    private val choices=mutableListOf<Pair<WatchCard,CheckBox>>()
    private var pendingExport: List<WatchCard> = emptyList()
    private var sentRevision=0L
    private var pendingSend=false
    private val prefs by lazy { getSharedPreferences("watch_sync", Context.MODE_PRIVATE) }

    private val createDocument=registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri->
        if(uri==null) { pendingExport=emptyList(); return@registerForActivityResult }
        val selection=pendingExport.toList(); pendingExport=emptyList()
        lifecycleScope.launch {
            val result=runCatching { withContext(Dispatchers.IO) {
                val stream=contentResolver.openOutputStream(uri) ?: error("No stream")
                CatimaExport.writeZip(stream,selection)
            }}
            status.text=if(result.isSuccess) "Файл Catima сохранён. Импортируйте его локально." else "Не удалось сохранить файл."
        }
    }

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        applySeaCardSystemBarColors()
        sentRevision=prefs.getLong("revision",0L)
        val root=ScrollView(this).apply { isFillViewport=true;setBackgroundColor(WalletPalette.BG) }
        body=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; setPadding(dp(18),dp(12),dp(18),dp(24))
            setBackgroundColor(WalletPalette.BG)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, wi->
            val i=wi.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(i.left,i.top,i.right,i.bottom); wi
        }
        val header=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        header.addView(walletButton("‹").apply{contentDescription="Кошелёк";setOnClickListener{finish()}},LinearLayout.LayoutParams(dp(48),dp(48)))
        header.addView(label("Карты на часах",24f).apply{typeface=ResourcesCompat.getFont(this@WatchSyncActivity,R.font.manrope_700)?:Typeface.DEFAULT_BOLD;setTextColor(WalletPalette.INK)},
            LinearLayout.LayoutParams(0,-2,1f).apply{leftMargin=dp(12)})
        body.addView(header)
        body.addView(label("Выберите только постоянные коды. Одноразовые QR, платёжные данные и официальные онлайн-карты не переносите.",15f))
        list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        body.addView(list)
        confirm=CheckBox(this).apply {
            text="Выбранные коды постоянные";setTextColor(WalletPalette.INK);minHeight=dp(48);buttonTintList=ColorStateList.valueOf(WalletPalette.ACCENT)
            setOnCheckedChangeListener{_,_->updateButtons()}
        }
        body.addView(confirm)
        sync=walletButton("Передать на Wear OS",true).apply {isEnabled=false;setOnClickListener { push(false) } }
        export=walletButton("Экспорт в Catima").apply {isEnabled=false;setOnClickListener {
            if(confirm.isChecked){pendingExport=selected();if(pendingExport.isNotEmpty()) createDocument.launch("SeaCard-static-cards.zip")}
        }}
        clear=walletButton("Очистить карты Wear OS").apply {setOnClickListener {
            android.app.AlertDialog.Builder(this@WatchSyncActivity).setTitle("Удалить копии с часов?")
                .setMessage("Карты на телефоне останутся. При подключении часы получат пустой список.")
                .setNegativeButton("Отмена",null).setPositiveButton("Очистить"){_,_->push(true)}.show()
        }}
        listOf(sync,export,clear).forEach{btn->body.addView(btn,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8)})}
        status=label("Карты сохраняются на часах для использования без телефона. Передача Wear OS использует Google Play Services.",15f)
        body.addView(status)
        root.addView(body);setContentView(root)
        lifecycleScope.launch {
            val cards=withContext(Dispatchers.IO){DatabaseProvider.get(this@WatchSyncActivity).cardDao().getAll().map{it.toCard()}}
            val saved=prefs.getStringSet("selected",emptySet()).orEmpty()
            cards.sortedWith(compareByDescending<ru.merrcurys.seacard.domain.entity.Card>{it.usageCount}.thenBy{it.name})
                .forEach { card ->
                    val mapped=runCatching { WatchCard(card.id,card.name.take(100),card.code,card.type) }.getOrNull()
                    if(mapped!=null) {
                        val check=CheckBox(this@WatchSyncActivity).apply {
                            text=card.name;setTextColor(WalletPalette.INK);minHeight=dp(48);buttonTintList=ColorStateList.valueOf(WalletPalette.ACCENT);isChecked=card.id.toString() in saved
                            setOnCheckedChangeListener{_,_->updateButtons()}
                        }
                        choices+=mapped to check;list.addView(check)
                    }
                }
            if(choices.isEmpty()) list.addView(label("Подходящих постоянных карт пока нет",16f))
            updateButtons()
        }
    }
    private fun updateButtons() {
        if(!::sync.isInitialized||!::export.isInitialized)return
        val count=choices.count{it.second.isChecked}
        val can=confirm.isChecked && count in 1..WatchPayload.MAX_CARDS
        sync.isEnabled=can&&!pendingSend && packageName=="ru.merrcurys.seacard.quick"
        export.isEnabled=can&&!pendingSend
        if(count>WatchPayload.MAX_CARDS) status.text="Можно передать до 100 карт за один раз."
    }
    private fun selected():List<WatchCard> =
        choices.filter{it.second.isChecked}.map{it.first}
    private fun push(remove:Boolean) {
        if(pendingSend)return
        if(packageName!="ru.merrcurys.seacard.quick") {
            status.text="Wear OS требует основную сборку SeaCard Quick.";return
        }
        val selection=if(remove)emptyList() else selected()
        if(!remove&&(!confirm.isChecked||selection.isEmpty()||selection.size>WatchPayload.MAX_CARDS))return
        pendingSend=true;updateButtons();clear.isEnabled=false
        val revision=maxOf(System.currentTimeMillis(),prefs.getLong("revision",0L)+1)
        val bytes=runCatching{WatchPayload(revision,selection).encode()}.getOrElse{
            pendingSend=false;status.text="Слишком большой или недопустимый набор карт.";updateButtons();clear.isEnabled=true;return
        }
        val req=PutDataMapRequest.create(WatchPayload.PATH)
        req.dataMap.putByteArray(WatchPayload.KEY,bytes)
        // Persist the revision before dispatch: an acknowledgement may arrive before the success callback.
        sentRevision=revision
        prefs.edit{putLong("revision",revision)}
        status.text="Передаём выбранные карты…"
        Wearable.getDataClient(this).putDataItem(req.asPutDataRequest().setUrgent())
            .addOnSuccessListener(this){
                prefs.edit{putStringSet("selected",selection.map{it.id.toString()}.toSet())}
                pendingSend=false;updateButtons();clear.isEnabled=true
                if(remove) choices.forEach{it.second.isChecked=false}
                if(prefs.getLong("ack",0)!=revision) status.text="Отправлено в очередь. Откройте «Море карт» на подключённых часах."
                readAcks()
            }.addOnFailureListener(this){
                pendingSend=false;updateButtons();clear.isEnabled=true
                status.text="Передача не удалась. Проверьте подключение Wear OS и Google Play Services."
            }
    }
    override fun onStart() {
        super.onStart()
        Wearable.getDataClient(this).addListener(this)
        readAcks()
    }
    override fun onStop() {
        Wearable.getDataClient(this).removeListener(this);super.onStop()
    }
    override fun onDataChanged(events:DataEventBuffer) {
        events.filter{it.type==DataEvent.TYPE_CHANGED}.forEach { readAck(it.dataItem) }
    }
    private fun readAcks() {
        Wearable.getDataClient(this).dataItems.addOnSuccessListener(this){items->
            try{items.forEach(::readAck)}finally{items.release()}
        }
    }
    private fun readAck(item:DataItem) {
        if(item.uri.path!=WatchPayload.ACK_PATH)return
        runCatching {
            val data=DataMapItem.fromDataItem(item).dataMap
            val rev=data.getLong("revision")
            if(rev==sentRevision&&rev>0) {
                prefs.edit{putLong("ack",rev)}
                status.text="Часы подтвердили сохранение: "+data.getInt("count")+" карт."
            }
        }
    }
    private fun label(text:String,sp:Float)=TextView(this).apply {
        this.text=text; textSize=sp;setTextColor(WalletPalette.MUTED);gravity=Gravity.START;typeface=ResourcesCompat.getFont(this@WatchSyncActivity,R.font.inter_400)?:Typeface.DEFAULT
        setPadding(0,dp(8),0,dp(8))
    }
    private fun walletButton(caption:String,primary:Boolean=false)=Button(this).apply{
        text=caption;isAllCaps=false;textSize=14f;minHeight=dp(if(primary)56 else 48);typeface=ResourcesCompat.getFont(this@WatchSyncActivity,R.font.inter_700)?:Typeface.DEFAULT_BOLD
        setPadding(dp(12),dp(10),dp(12),dp(10))
        setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),intArrayOf(WalletPalette.MUTED,if(primary)WalletPalette.BG else WalletPalette.INK)))
        val normal=GradientDrawable().apply{setColor(if(primary)WalletPalette.INK else WalletPalette.PANEL);cornerRadius=dp(22).toFloat()}
        val disabled=GradientDrawable().apply{setColor(WalletPalette.BORDER);cornerRadius=dp(22).toFloat()}
        val states=android.graphics.drawable.StateListDrawable().apply{addState(intArrayOf(-android.R.attr.state_enabled),disabled);addState(intArrayOf(),normal)}
        background=RippleDrawable(ColorStateList.valueOf(0x2291E0C8),states,null)
    }
    private fun dp(value:Int)=(value*resources.displayMetrics.density+0.5f).toInt()
}
