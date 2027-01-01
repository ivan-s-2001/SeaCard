package ru.merrcurys.seacard.features.quick

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Color
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.view.View
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.text.TextUtils
import androidx.core.widget.TextViewCompat
import android.animation.ValueAnimator
import androidx.core.content.res.ResourcesCompat
import ru.merrcurys.seacard.core.design.wallet.MascotCatalog
import ru.merrcurys.seacard.core.design.applySeaCardSystemBarColors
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
import androidx.core.view.doOnLayout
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
    private lateinit var brandHeader: FrameLayout
    private lateinit var brandLogo: ImageView
    private lateinit var codeBox: FrameLayout
    private lateinit var valueView: TextView
    private lateinit var favorite: Button
    private lateinit var shortcut: Button
    private lateinit var edit: Button
    private var card: Card? = null
    private var job: Job? = null
    private var generation = 0
    private var scanReady=false
    private var headerHasArt=false
    private var renderedStyle=true
    private var renderedDark=false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySeaCardSystemBarColors()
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
        val close = action("←  Кошелёк").apply { gravity=Gravity.CENTER_VERTICAL or Gravity.START; setOnClickListener {closeToWallet()} }
        root.addView(close, LinearLayout.LayoutParams(-2,-2).apply {gravity=Gravity.START})
        titleView = label("Открываем карту",24f,true).apply {
            maxLines=3;ellipsize=TextUtils.TruncateAt.END;gravity=Gravity.START or Gravity.TOP
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this,15,24,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            setTextColor(WalletPalette.INK);setPadding(dp(18),dp(16),dp(6),dp(6))
        }
        brandLogo=ImageView(this).apply {scaleType=ImageView.ScaleType.FIT_CENTER;visibility=View.INVISIBLE}
        brandHeader=FrameLayout(this).apply {
            background=rounded(WalletPalette.PANEL,24)
            clipToOutline=true
            addView(brandLogo,FrameLayout.LayoutParams(dp(140),-1,Gravity.END or Gravity.CENTER_VERTICAL).apply{rightMargin=dp(10)})
            addView(titleView,FrameLayout.LayoutParams(dp(180),-1,Gravity.START or Gravity.TOP))
            addOnLayoutChangeListener{_,left,_,right,_,oldLeft,_,oldRight,_->
                val w=right-left
                if(w>0&&w!=oldRight-oldLeft){
                    updateHeaderWidth(w)
                }
            }
        }
        val compact=resources.configuration.screenHeightDp<520||resources.configuration.fontScale>1.3f
        val coverHeight=if(compact)124 else if(resources.configuration.screenHeightDp<700)140 else 164
        root.addView(brandHeader,LinearLayout.LayoutParams(-1,dp(coverHeight)).apply{topMargin=dp(8)})
        codeBox = FrameLayout(this).apply {
            background=rounded(Color.WHITE,24)
            setPadding(dp(12),dp(12),dp(12),dp(12))
        }
        root.addView(codeBox,(if(compact)LinearLayout.LayoutParams(-1,dp(300)) else LinearLayout.LayoutParams(-1,0,1f)).apply{topMargin=-dp(8)})
        valueView = label("",16f,false).apply {setTextColor(0xFF17171B.toInt());maxLines=2}
        // One continuous card-and-ticket. Dragging only its artwork down returns to the wallet.
        var downY=0f
        var downX=0f
        var distance=0f
        var dragging=false
        var horizontal=false
        val slop=ViewConfiguration.get(this).scaledTouchSlop
        if(!compact)brandHeader.setOnTouchListener { _,event->
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN->{downY=event.rawY;downX=event.rawX;distance=0f;dragging=false;horizontal=false;root.animate().cancel();root.alpha=1f;root.translationY=0f;true}
                MotionEvent.ACTION_MOVE->{
                    val dx=kotlin.math.abs(event.rawX-downX);val dy=event.rawY-downY
                    if(!dragging&&!horizontal&&(dx>slop||kotlin.math.abs(dy)>slop)){
                        if(dy>slop&&dy>dx)dragging=true else horizontal=true
                    }
                    if(dragging){distance=dy.coerceAtLeast(0f);root.translationY=distance*0.75f}
                    true
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{
                    if(event.actionMasked==MotionEvent.ACTION_UP&&dragging&&distance>=dp(80)){
                        if(ValueAnimator.areAnimatorsEnabled())root.animate().translationY(root.height.toFloat()).setDuration(180).withEndAction{closeToWallet()}.start()
                        else closeToWallet()
                    }else if(ValueAnimator.areAnimatorsEnabled())root.animate().translationY(0f).alpha(1f).setDuration(180).start()
                    else {root.translationY=0f;root.alpha=1f}
                    true
                }
                else->true
            }
        }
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
        if(compact)setContentView(ScrollView(this).apply{isFillViewport=true;setBackgroundColor(WalletPalette.BG);addView(root,FrameLayout.LayoutParams(-1,-2))}) else setContentView(root)
        if(ValueAnimator.areAnimatorsEnabled()){root.alpha=0.88f;root.translationY=dp(18).toFloat();root.animate().alpha(1f).translationY(0f).setDuration(230).start()}
        load(intent.getLongExtra("card_id",-1))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent); load(intent.getLongExtra("card_id",-1))
    }
    override fun onRestart() { super.onRestart(); load(intent.getLongExtra("card_id",-1),false) }

    private fun closeToWallet(){
        if(isTaskRoot)startActivity(Intent(this,MainActivity::class.java))
        finish()
    }
    private fun updateHeaderWidth(containerWidth:Int=brandHeader.width){
        if(containerWidth<=0)return
        brandLogo.layoutParams=(brandLogo.layoutParams as FrameLayout.LayoutParams).apply{width=(containerWidth*0.46f).toInt()}
        titleView.layoutParams=(titleView.layoutParams as FrameLayout.LayoutParams).apply{width=if(headerHasArt)(containerWidth*0.54f).toInt() else containerWidth}
    }
    private fun prepareLoading(){
        card=null;scanReady=false;headerHasArt=false
        titleView.text="Открываем карту"; valueView.text=""
        brandHeader.background=rounded(WalletPalette.PANEL,24);titleView.setTextColor(WalletPalette.INK)
        brandLogo.setImageDrawable(null);brandLogo.visibility=View.GONE;updateHeaderWidth()
        favorite.isEnabled=false; shortcut.isEnabled=false; edit.isEnabled=false
        codeBox.removeAllViews()
        codeBox.addView(ProgressBar(this),FrameLayout.LayoutParams(dp(42),dp(42),Gravity.CENTER))
    }
    private fun load(id: Long, countUsage: Boolean = true) {
        job?.cancel()
        val previous=card
        val reuse=!countUsage&&scanReady&&previous?.id==id
        val token=++generation
        if(!reuse)prepareLoading()
        job=lifecycleScope.launch {
            val result=runCatching { withContext(Dispatchers.IO) {
                val dao=DatabaseProvider.get(this@QuickCardActivity).cardDao()
                val found=dao.getById(id)?.toCard()
                if(found!=null && countUsage) dao.incrementUsage(id)
                found
            }}.getOrNull()
            if(generation!=token) return@launch
            if(result==null) {
                if(reuse)prepareLoading()
                titleView.text="Карта не найдена"; showMessage("Откройте кошелёк и выберите другую карту"); return@launch
            }
            val style=MascotCatalog.enabled(this@QuickCardActivity)
            if(reuse&&previous!=null&&previous.copy(usageCount=result.usageCount)==result&&renderedStyle==style&&renderedDark==WalletPalette.isDark){
                card=result
                favorite.text=if(result.id in QuickFavorites.ids(this@QuickCardActivity)) "★ Избранное" else "☆ В избранное"
                return@launch
            }
            if(reuse)prepareLoading()
            renderedStyle=style;renderedDark=WalletPalette.isDark
            card=result; titleView.text=result.name
            val art=if(style)MascotCatalog.art(this@QuickCardActivity,result.frontCoverPath) else null
            val tone=art?.background?:WalletPalette.cardTone(result.color)
            brandHeader.background=rounded(tone,24)
            titleView.setTextColor(art?.foreground?:WalletPalette.cardForeground(tone))
            // Reserve cover space before measuring the code, so late artwork cannot reflow it.
            headerHasArt=!result.frontCoverPath.isNullOrBlank();updateHeaderWidth()
            brandLogo.visibility=if(headerHasArt) View.INVISIBLE else View.GONE
            // Artwork loads independently; the scannable code is never gated by it.
            lifecycleScope.launch {
                val cover=withContext(Dispatchers.IO){loadCover(result.frontCoverPath,art?.mascotPath)}
                if(generation!=token){cover?.recycle();return@launch}
                if(cover!=null){brandLogo.setImageBitmap(cover);brandLogo.visibility=View.VISIBLE}
                else {headerHasArt=false;updateHeaderWidth()}
            }
            valueView.text=if(result.code.length <= 45) result.code else ""
            favorite.isEnabled=true; shortcut.isEnabled=true; edit.isEnabled=true
            favorite.text=if(result.id in QuickFavorites.ids(this@QuickCardActivity)) "★ Избранное" else "☆ В избранное"
            codeBox.doOnLayout {
                if(generation!=token) return@doOnLayout
                val numberReserve=if(valueView.text.isNotBlank()){
                    valueView.measure(View.MeasureSpec.makeMeasureSpec((codeBox.width-codeBox.paddingLeft-codeBox.paddingRight).coerceAtLeast(0),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                    valueView.measuredHeight+dp(12)
                }else 0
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
                        codeBox.addView(scanGroup,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));scanReady=true
                    }
                }
            }
        }
    }
    private fun loadCover(path:String?,mascotPath:String?=null):Bitmap? {
        if(path.isNullOrBlank())return null
        return runCatching {
            fun stream()=if(mascotPath!=null)assets.open(mascotPath) else if(path.startsWith("cards/"))assets.open(path) else File(path).inputStream()
            val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            stream().use{BitmapFactory.decodeStream(it,null,opts)}
            if(opts.outWidth<=0||opts.outHeight<=0)return null
            var sample=1
            while(maxOf(opts.outWidth,opts.outHeight)/sample>512)sample*=2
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
        val text=label(message,18f,false).apply {setTextColor(0xFF17171B.toInt());gravity=Gravity.CENTER;setPadding(dp(18),0,dp(18),0)}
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
        typeface=ResourcesCompat.getFont(this@QuickCardActivity,if(bold)R.font.manrope_700 else R.font.inter_400)?:if(bold)Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
    private fun rounded(color:Int,radius:Int)=GradientDrawable().apply{setColor(color);cornerRadius=dp(radius).toFloat()}
    private fun action(caption:String)=Button(this).apply{
        text=caption;isAllCaps=false;textSize=14f;minHeight=dp(48);minimumHeight=dp(48);maxLines=2
        setPadding(dp(10),dp(10),dp(10),dp(10));setTextColor(WalletPalette.INK)
        typeface=ResourcesCompat.getFont(this@QuickCardActivity,R.font.inter_700)?:Typeface.DEFAULT_BOLD
        background=RippleDrawable(ColorStateList.valueOf(0x224D65FF),rounded(WalletPalette.PANEL,20),rounded(Color.WHITE,20))
    }
    private fun dp(value:Int)=(value*resources.displayMetrics.density+0.5f).toInt()
    companion object {
        fun intent(context: Context, id: Long) = Intent(context,QuickCardActivity::class.java).apply {
            action=Intent.ACTION_VIEW; putExtra("card_id",id)
            flags=Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
    }
}
