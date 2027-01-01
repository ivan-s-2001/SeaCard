package ru.merrcurys.seacard.features.quick

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Color
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.view.View
import java.io.File
import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import ru.merrcurys.seacard.core.design.wallet.WalletPalette
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.merrcurys.seacard.R
import ru.merrcurys.seacard.core.db.DatabaseProvider
import ru.merrcurys.seacard.core.prefs.SettingsKeys
import ru.merrcurys.seacard.domain.entity.Card
import ru.merrcurys.seacard.features.detail.CardDetailActivity
import ru.merrcurys.seacard.features.main.MainActivity

/** Minimal native checkout screen; editing and scanning remain separate. */
class QuickCardActivity : ComponentActivity() {
    private lateinit var root: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var brandHeader: LinearLayout
    private lateinit var brandLogo: ImageView
    private lateinit var codeBox: FrameLayout
    private lateinit var valueView: TextView
    private lateinit var favorite: Button
    private lateinit var shortcut: Button
    private lateinit var edit: Button
    private var card: Card? = null
    private var job: Job? = null
    private var generation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(SettingsKeys.PREFS_NAME, MODE_PRIVATE)
        if (prefs.getBoolean(SettingsKeys.KEY_KEEP_SCREEN_ON,true)) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (prefs.getBoolean(SettingsKeys.KEY_MAX_BRIGHTNESS,true)) window.attributes = window.attributes.apply { screenBrightness = 1f }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(WalletPalette.BG)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, wi ->
            val i = wi.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(i.left+dp(16),i.top+dp(8),i.right+dp(16),i.bottom+dp(10)); wi
        }
        val close = action("←  Кошелёк").apply { gravity=Gravity.CENTER_VERTICAL or Gravity.START; setOnClickListener {
            if (isTaskRoot) startActivity(Intent(this@QuickCardActivity,MainActivity::class.java))
            finish()
        }}
        root.addView(close, LinearLayout.LayoutParams(-2,-2).apply {gravity=Gravity.START})
        titleView = label("Открываем карту",24f,true).apply { maxLines=3; gravity=Gravity.START; setTextColor(WalletPalette.INK) }
        brandLogo=ImageView(this).apply {scaleType=ImageView.ScaleType.FIT_CENTER;visibility=View.GONE}
        brandHeader=LinearLayout(this).apply {
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(76)
            setPadding(dp(14),dp(12),dp(14),dp(12));background=rounded(WalletPalette.PANEL,16)
            addView(brandLogo,LinearLayout.LayoutParams(dp(64),dp(44)).apply{rightMargin=dp(12)})
            addView(titleView,LinearLayout.LayoutParams(0,-2,1f))
        }
        root.addView(brandHeader,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8); bottomMargin=dp(8) })
        codeBox = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(8),dp(8),dp(8),dp(8))
        }
        root.addView(codeBox,LinearLayout.LayoutParams(-1,0,1f))
        valueView = label("",16f,false).apply {setTextColor(WalletPalette.MUTED);maxLines=2}
        // Number and scan glyph share one centered group; actions remain at the bottom.
        val quickTools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        favorite = action("В избранное").apply { setOnClickListener { card?.let {
            val selected=QuickFavorites.ids(this@QuickCardActivity)
            if(it.id !in selected && selected.size==QuickFavorites.MAX_SLOTS) {
                android.app.AlertDialog.Builder(this@QuickCardActivity).setTitle("Быстрые карты")
                    .setMessage("В виджете уже четыре карты. Заменить последнюю?")
                    .setNegativeButton("Отмена",null).setPositiveButton("Заменить"){_,_->toggleFavorite(it.id)}.show()
            } else toggleFavorite(it.id)
        }}}
        shortcut = action("Ярлык").apply { setOnClickListener { card?.let { pin(it) } } }
        quickTools.addView(favorite,LinearLayout.LayoutParams(0,-2,1f).apply{rightMargin=dp(4)})
        quickTools.addView(shortcut,LinearLayout.LayoutParams(0,-2,1f).apply{leftMargin=dp(4)})
        root.addView(quickTools,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })
        edit = action("Редактировать").apply { setOnClickListener { card?.let {
            startActivity(Intent(this@QuickCardActivity, CardDetailActivity::class.java).putExtra("card_id",it.id))
        }}}
        root.addView(edit,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8)})
        setContentView(root)
        load(intent.getLongExtra("card_id",-1))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent); load(intent.getLongExtra("card_id",-1))
    }
    override fun onRestart() { super.onRestart(); load(intent.getLongExtra("card_id",-1),false) }

    private fun load(id: Long, countUsage: Boolean = true) {
        job?.cancel(); card=null
        val token=++generation
        titleView.text="Открываем карту"; valueView.text=""
        brandHeader.background=rounded(WalletPalette.PANEL,16);titleView.setTextColor(WalletPalette.INK)
        brandLogo.setImageDrawable(null);brandLogo.visibility=View.GONE
        favorite.isEnabled=false; shortcut.isEnabled=false; edit.isEnabled=false
        codeBox.removeAllViews()
        codeBox.addView(ProgressBar(this),FrameLayout.LayoutParams(dp(42),dp(42),Gravity.CENTER))
        job=lifecycleScope.launch {
            val result=runCatching { withContext(Dispatchers.IO) {
                val dao=DatabaseProvider.get(this@QuickCardActivity).cardDao()
                val found=dao.getById(id)?.toCard()
                if(found!=null && countUsage) dao.incrementUsage(id)
                found
            }}.getOrNull()
            if(generation!=token) return@launch
            if(result==null) {
                titleView.text="Карта не найдена"; showMessage("Откройте кошелёк и выберите другую карту"); return@launch
            }
            card=result; titleView.text=result.name
            val tone=WalletPalette.cardTone(result.color)
            brandHeader.background=rounded(tone,16)
            titleView.setTextColor(WalletPalette.cardForeground(tone))
            // Reserve cover space before measuring the code, so late artwork cannot reflow it.
            brandLogo.visibility=if(result.frontCoverPath.isNullOrBlank()) View.GONE else View.INVISIBLE
            brandHeader.alpha=0.82f;brandHeader.animate().alpha(1f).setDuration(140).start()
            // Artwork loads independently; the scannable code is never gated by it.
            lifecycleScope.launch {
                val cover=withContext(Dispatchers.IO){loadCover(result.frontCoverPath)}
                if(generation!=token){cover?.recycle();return@launch}
                if(cover!=null){brandLogo.setImageBitmap(cover);brandLogo.visibility=View.VISIBLE}
            }
            valueView.text=if(result.code.length <= 45) result.code else ""
            favorite.isEnabled=true; shortcut.isEnabled=true; edit.isEnabled=true
            favorite.text=if(result.id in QuickFavorites.ids(this@QuickCardActivity)) "★ Избранное" else "☆ В избранное"
            codeBox.post {
                if(generation!=token) return@post
                val numberReserve=if(valueView.text.isNotBlank())dp(56) else 0
                val side=minOf(codeBox.width-codeBox.paddingLeft-codeBox.paddingRight,codeBox.height-codeBox.paddingTop-codeBox.paddingBottom-numberReserve)
                lifecycleScope.launch {
                    val bitmap=withContext(Dispatchers.Default) { QuickBarcode.bitmap(result.code,result.type,side) }
                    if(generation!=token) { bitmap?.recycle(); return@launch }
                    if(bitmap==null) showMessage(if(result.type=="none") "У карты нет кода" else "Не удалось показать код. Откройте редактирование.")
                    else {
                        codeBox.removeAllViews()
                        val image=ImageView(this@QuickCardActivity).apply {
                            contentDescription="Код карты "+result.name; scaleType=ImageView.ScaleType.CENTER
                            bitmap.density=resources.displayMetrics.densityDpi
                            setImageDrawable(BitmapDrawable(resources,bitmap).apply { isFilterBitmap=false })
                            setBackgroundColor(Color.WHITE)
                        }
                        val scanGroup=LinearLayout(this@QuickCardActivity).apply {
                            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER
                            addView(image,LinearLayout.LayoutParams(bitmap.width,bitmap.height))
                            if(valueView.text.isNotBlank()){
                                (valueView.parent as? android.view.ViewGroup)?.removeView(valueView)
                                addView(valueView,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
                            }
                        }
                        codeBox.addView(scanGroup,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
                    }
                }
            }
        }
    }
    private fun loadCover(path:String?):Bitmap? {
        if(path.isNullOrBlank())return null
        return runCatching {
            fun stream()=if(path.startsWith("cards/"))assets.open(ru.merrcurys.seacard.core.design.wallet.MascotCatalog.cover(this@QuickCardActivity,path)) else File(path).inputStream()
            val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            stream().use{BitmapFactory.decodeStream(it,null,opts)}
            if(opts.outWidth<=0||opts.outHeight<=0)return null
            var sample=1
            while(maxOf(opts.outWidth,opts.outHeight)/sample>384)sample*=2
            opts.inJustDecodeBounds=false;opts.inSampleSize=sample
            stream().use{BitmapFactory.decodeStream(it,null,opts)}
        }.getOrNull()
    }
    private fun toggleFavorite(id: Long) {
        val enabled=QuickFavorites.toggle(this,id)
        favorite.text=if(enabled) "★ Избранное" else "☆ В избранное"
    }
    private fun showMessage(message: String) {
        codeBox.removeAllViews()
        val text=label(message,18f,false).apply {setTextColor(WalletPalette.INK);gravity=Gravity.CENTER;setPadding(dp(18),0,dp(18),0)}
        val group=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER
            addView(text,LinearLayout.LayoutParams(-1,-2))
            if(valueView.text.isNotBlank()){
                (valueView.parent as? android.view.ViewGroup)?.removeView(valueView)
                addView(valueView,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
            }
        }
        codeBox.addView(group,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
    }
    private fun pin(card: Card) {
        val manager=getSystemService(ShortcutManager::class.java)
        val ok=runCatching {
            manager != null && manager.isRequestPinShortcutSupported && manager.requestPinShortcut(
                ShortcutInfo.Builder(this,"quick-card-"+card.id).setShortLabel(card.name.take(35).ifBlank{"Карта"})
                    .setIcon(Icon.createWithResource(this,R.mipmap.ic_launcher))
                    .setIntent(QuickCardActivity.intent(this,card.id)).build(),null)
        }.getOrDefault(false)
        if(!ok) Toast.makeText(this,"Рабочий стол не поддерживает ярлыки",Toast.LENGTH_SHORT).show()
    }
    private fun label(text: String, size: Float, bold: Boolean)=TextView(this).apply {
        this.text=text; textSize=size; setTextColor(Color.WHITE); gravity=Gravity.CENTER
        if(bold) typeface=Typeface.DEFAULT_BOLD
    }
    private fun rounded(color:Int,radius:Int)=GradientDrawable().apply{setColor(color);cornerRadius=dp(radius).toFloat()}
    private fun action(caption:String)=Button(this).apply{
        text=caption;isAllCaps=false;textSize=14f;minHeight=dp(48);minimumHeight=dp(48)
        setPadding(dp(10),dp(10),dp(10),dp(10));setTextColor(WalletPalette.INK)
        background=RippleDrawable(ColorStateList.valueOf(0x2291E0C8),rounded(WalletPalette.PANEL,12),rounded(Color.WHITE,12))
    }
    private fun dp(value:Int)=(value*resources.displayMetrics.density+0.5f).toInt()
    companion object {
        fun intent(context: Context, id: Long) = Intent(context,QuickCardActivity::class.java).apply {
            action=Intent.ACTION_VIEW; putExtra("card_id",id)
            flags=Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
    }
}
