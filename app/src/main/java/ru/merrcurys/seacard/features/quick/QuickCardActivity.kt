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
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.activity.OnBackPressedCallback
import androidx.core.content.res.ResourcesCompat
import ru.merrcurys.seacard.core.design.wallet.MascotCatalog
import ru.merrcurys.seacard.core.design.wallet.MatteCardHeaderDrawable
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
    private lateinit var ticket: LinearLayout
    private lateinit var seam: TicketSeamView
    private var origin:CardMotionOrigin?=null
    private var openMotion:ValueAnimator?=null
    private var opened=false
    private var progress=0f
    private var anchorValid=true
    private lateinit var backdrop:ColorDrawable
    private lateinit var controls:List<View>
    private var motionX=0f
    private var motionY=0f
    private var motionScaleX=1f
    private var motionScaleY=1f
    private var motionHeight=1
    private var motionAnchored=false
    private val clip=Rect()
    private var closing=false
    private var compactTicket=false
    private var faceHeightDp=164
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
        origin=if(savedInstanceState==null)CardMotionOrigin.from(intent) else null
        val prefs = getSharedPreferences(SettingsKeys.PREFS_NAME, MODE_PRIVATE)
        if (prefs.getBoolean(SettingsKeys.KEY_KEEP_SCREEN_ON,true)) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (prefs.getBoolean(SettingsKeys.KEY_MAX_BRIGHTNESS,true)) window.attributes = window.attributes.apply { screenBrightness = 1f }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            clipChildren=false;clipToPadding=false
            backdrop=ColorDrawable(WalletPalette.BG);background=backdrop
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, wi ->
            val i = wi.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(i.left+dp(18),i.top+dp(8),i.right+dp(18),i.bottom+dp(10)); wi
        }
        val close = action("←  Кошелёк").apply { gravity=Gravity.CENTER_VERTICAL or Gravity.START; setOnClickListener {closeToWallet()} }
        root.addView(close, LinearLayout.LayoutParams(-2,-2).apply {gravity=Gravity.START})
        titleView = label("Открываем карту",29f,true).apply {
            maxLines=3;ellipsize=TextUtils.TruncateAt.END;gravity=Gravity.START or Gravity.TOP
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this,15,29,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            setTextColor(WalletPalette.INK);setPadding(dp(18),dp(16),dp(6),dp(6))
        }
        brandLogo=ImageView(this).apply {scaleType=ImageView.ScaleType.FIT_CENTER;visibility=View.INVISIBLE}
        brandHeader=FrameLayout(this).apply {
            background=roundedEdge(WalletPalette.PANEL,true)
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
        val coverHeight=if(compact)124 else ((resources.configuration.screenWidthDp-36)/1.62f).toInt().coerceIn(140,232)
        compactTicket=compact;faceHeightDp=coverHeight
        ticket=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL;clipChildren=false;clipToPadding=false
            background=rounded(Color.WHITE,24);elevation=dp(4).toFloat()
        }
        root.addView(ticket,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
        ticket.addView(brandHeader,LinearLayout.LayoutParams(-1,dp(coverHeight)))
        seam=TicketSeamView(this)
        ticket.addView(seam,LinearLayout.LayoutParams(-1,dp(22)))
        codeBox = FrameLayout(this).apply {
            background=roundedEdge(Color.WHITE,false)
            setPadding(dp(16),dp(14),dp(16),dp(16))
        }
        ticket.addView(codeBox,LinearLayout.LayoutParams(-1,dp(paperHeightDp(false))))
        valueView = label("",16f,false).apply {setTextColor(0xFF17171B.toInt());maxLines=2}
        // One continuous card-and-ticket. Dragging only its artwork down returns to the wallet.
        var downY=0f
        var downX=0f
        var distance=0f
        var dragging=false
        var horizontal=false
        var canDrag=false
        var dragBase=0f
        var rotationBase=0f
        val slop=ViewConfiguration.get(this).scaledTouchSlop
        if(!compact)brandHeader.setOnTouchListener { _,event->
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN->{downY=event.rawY;downX=event.rawX;distance=0f;dragging=false;horizontal=false;canDrag=opened&&!closing;if(canDrag){ticket.animate().cancel();dragBase=ticket.translationY;rotationBase=ticket.rotation};true}
                MotionEvent.ACTION_MOVE->{
                    val dx=kotlin.math.abs(event.rawX-downX);val dy=event.rawY-downY
                    if(!dragging&&!horizontal&&(dx>slop||kotlin.math.abs(dy)>slop)){
                        if(dy>slop&&dy>dx)dragging=true else horizontal=true
                    }
                    if(dragging&&canDrag&&!closing){distance=dy.coerceAtLeast(0f);ticket.translationY=(dragBase+(distance-slop).coerceAtLeast(0f)*0.78f);ticket.rotation=(rotationBase+(event.rawX-downX)*0.018f).coerceIn(-3f,3f)}
                    true
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{
                    if(!canDrag||closing)return@setOnTouchListener true
                    if(event.actionMasked==MotionEvent.ACTION_UP&&dragging&&distance>=dp(80)){
                        closeToWallet()
                    }else if(ValueAnimator.areAnimatorsEnabled())ticket.animate().translationY(0f).rotation(0f).setInterpolator(PathInterpolator(0.2f,0.8f,0.3f,1f)).setDuration(300).start()
                    else {ticket.translationY=0f;ticket.rotation=0f}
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
        root.addView(quickTools,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12) })
        if(!compact)root.addView(View(this),LinearLayout.LayoutParams(-1,0,1f))
        edit = action("Редактировать").apply { setOnClickListener { card?.let {
            startActivity(Intent(this@QuickCardActivity, CardDetailActivity::class.java).putExtra("card_id",it.id))
        }}}
        root.addView(edit,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8)})
        controls=listOf(close,quickTools,edit)
        if(compact)setContentView(ScrollView(this).apply{isFillViewport=true;addView(root,FrameLayout.LayoutParams(-1,-2))}) else setContentView(root)
        if(savedInstanceState==null&&ValueAnimator.areAnimatorsEnabled()){
            ticket.alpha=0f;ticket.elevation=0f
            controls.forEach{it.alpha=0f}
            if(origin!=null)backdrop.alpha=0
        }else {opened=true;progress=1f}
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){override fun handleOnBackPressed(){closeToWallet()}})
        load(intent.getLongExtra("card_id",-1),countUsage=savedInstanceState==null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); completeOpening();origin=CardMotionOrigin.from(intent);anchorValid=true;setIntent(intent); load(intent.getLongExtra("card_id",-1))
    }
    override fun onRestart() { super.onRestart(); load(intent.getLongExtra("card_id",-1),false) }

    private fun stopMotion() {
        openMotion?.let{it.removeAllListeners();it.removeAllUpdateListeners();it.cancel()}
        openMotion=null
    }
    private fun completeOpening(){
        stopMotion();progress=1f;opened=true
        ticket.alpha=1f;ticket.translationX=0f;ticket.translationY=0f
        ticket.scaleX=1f;ticket.scaleY=1f;ticket.rotation=0f;ticket.clipBounds=null
        ticket.elevation=dp(4).toFloat();backdrop.alpha=255
        controls.forEach{it.alpha=1f;it.translationY=0f}
    }
    private fun measureMotion(useOrigin:Boolean){
        val from=origin?.takeIf{useOrigin&&anchorValid&&it.valid()&& !compactTicket}
        motionAnchored=from!=null
        val p=IntArray(2);ticket.getLocationInWindow(p)
        // Ticket is normally untransformed here; drag offset is folded into the animation below.
        val w=ticket.width.coerceAtLeast(1);val h=brandHeader.height.coerceAtLeast(1)
        motionX=from?.let{it.x-p[0]}?.toFloat()?:0f
        motionY=from?.let{(it.y-p[1]).toFloat()+ticket.translationY}?:dp(18).toFloat()
        motionScaleX=from?.let{it.width.toFloat()/w}?:1f
        motionScaleY=from?.let{it.height.toFloat()/h}?:1f
        motionHeight=from?.let{(h*it.visibleHeight.toFloat()/it.height).toInt().coerceIn(1,h)}?:h
    }
    private fun renderMotion(p:Float,dragY:Float=0f,dragRotation:Float=0f){
        progress=p
        val frame=TicketMotion.frame(p,ticket.width.coerceAtLeast(1),brandHeader.height.coerceAtLeast(1),
            ticket.height.coerceAtLeast(1),motionX,motionY,motionScaleX,motionScaleY,motionHeight,motionAnchored)
        ticket.pivotX=0f;ticket.pivotY=0f
        ticket.translationX=frame.x;ticket.translationY=frame.y+dragY
        ticket.scaleX=frame.scaleX;ticket.scaleY=frame.scaleY;ticket.rotation=dragRotation
        clip.set(0,0,ticket.width,frame.clipHeight);ticket.clipBounds=clip
        ticket.alpha=frame.alpha;ticket.elevation=dp(4)*frame.elevation
        backdrop.alpha=(frame.backdrop*255).toInt()
        controls.forEach{it.alpha=frame.tools;it.translationY=dp(10)*(1f-frame.tools)}
    }
    private fun beginOpening(){
        if(opened||openMotion!=null||closing)return
        ticket.doOnLayout{
            if(opened||closing||openMotion!=null)return@doOnLayout
            if(!ValueAnimator.areAnimatorsEnabled()){completeOpening();return@doOnLayout}
            measureMotion(true);renderMotion(0f)
            openMotion=ValueAnimator.ofFloat(0f,1f).apply {
                duration=if(motionAnchored)370L else 240L
                interpolator=LinearInterpolator()
                addUpdateListener{renderMotion(it.animatedValue as Float)}
                addListener(object:AnimatorListenerAdapter(){override fun onAnimationEnd(animation:Animator){completeOpening()}})
                start()
            }
        }
    }
    private fun closeToWallet(){
        if(closing)return
        closing=true
        fun finishNow(){
            if(isTaskRoot)startActivity(Intent(this,MainActivity::class.java))
            finish()
            if(origin!=null)overridePendingTransition(0,0)
        }
        if(!ValueAnimator.areAnimatorsEnabled()||ticket.width==0||progress<=0f){stopMotion();finishNow();return}
        ticket.animate().cancel()
        val initial=progress
        val wasOpened=opened
        val drag=if(wasOpened)ticket.translationY else 0f
        val rotation=if(wasOpened)ticket.rotation else 0f
        stopMotion()
        if(wasOpened)measureMotion(!intent.getBooleanExtra("wallet_unstable_sort",false))
        // Reverse the exact same timeline from the current frame. No snap to the fully opened ticket.
        openMotion=ValueAnimator.ofFloat(initial,0f).apply{
            duration=(if(motionAnchored)310L else 220L).times(initial).toLong().coerceAtLeast(100L)
            interpolator=LinearInterpolator()
            addUpdateListener{
                val p=it.animatedValue as Float
                val remaining=if(initial>0f)p/initial else 0f
                renderMotion(p,drag*remaining,rotation*remaining)
            }
            addListener(object:AnimatorListenerAdapter(){override fun onAnimationEnd(animation:Animator){openMotion=null;finishNow()}})
            start()
        }
    }
    override fun onDestroy(){
        stopMotion()
        super.onDestroy()
    }
    private fun paperHeightDp(square:Boolean):Int{
        val ideal=if(square)310 else 208
        if(compactTicket)return ideal
        val remaining=resources.configuration.screenHeightDp-faceHeightDp-244
        return minOf(ideal,remaining.coerceAtLeast(if(square)218 else 170))
    }
    private fun updateHeaderWidth(containerWidth:Int=brandHeader.width){
        if(containerWidth<=0)return
        brandLogo.layoutParams=(brandLogo.layoutParams as FrameLayout.LayoutParams).apply{width=(containerWidth*0.48f).toInt()}
        titleView.layoutParams=(titleView.layoutParams as FrameLayout.LayoutParams).apply{width=if(headerHasArt)(containerWidth*0.55f).toInt() else containerWidth}
    }
    private fun prepareLoading(){
        card=null;scanReady=false;headerHasArt=false
        titleView.text="Открываем карту"; valueView.text=""
        brandHeader.background=roundedEdge(WalletPalette.PANEL,true);seam.tone=WalletPalette.PANEL;titleView.setTextColor(WalletPalette.INK);titleView.setPadding(dp(18),dp(16),dp(6),dp(6))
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
                titleView.text="Карта не найдена"; beginOpening();showMessage("Откройте кошелёк и выберите другую карту"); return@launch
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
            val square=result.type.lowercase() in setOf("qr","aztec","datamatrix")
            codeBox.layoutParams=(codeBox.layoutParams as LinearLayout.LayoutParams).apply{height=dp(paperHeightDp(square))}
            val art=if(style)MascotCatalog.art(this@QuickCardActivity,result.frontCoverPath) else null
            val tone=art?.background?:WalletPalette.cardTone(result.color)
            brandHeader.background=art?.let{MatteCardHeaderDrawable(it.material,dp(24).toFloat(),compactTicket)}?:roundedEdge(tone,true);seam.tone=tone
            titleView.setPadding(dp(18),dp(if(art!=null && !compactTicket)32 else 16),dp(6),dp(6))
            titleView.setTextColor(art?.foreground?:WalletPalette.cardForeground(tone))
            // Reserve cover space before measuring the code, so late artwork cannot reflow it.
            headerHasArt=!result.frontCoverPath.isNullOrBlank();updateHeaderWidth()
            brandLogo.visibility=if(headerHasArt) View.INVISIBLE else View.GONE
            // Start the card transition independently of cover decoding; the QR must never wait for art.
            beginOpening()
            // Artwork loads independently; the scannable code is never gated by it.
            lifecycleScope.launch {
                val cover=withContext(Dispatchers.IO){loadCover(result.frontCoverPath,art?.mascotPath)}
                if(generation!=token){cover?.recycle();return@launch}
                if(cover!=null){
                    brandLogo.setImageBitmap(cover);brandLogo.alpha=if(opened)1f else 0f;brandLogo.visibility=View.VISIBLE
                    if(!opened&&ValueAnimator.areAnimatorsEnabled())brandLogo.animate().alpha(1f).setDuration(150).start() else brandLogo.alpha=1f
                }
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
                val availableWidth=codeBox.width-codeBox.paddingLeft-codeBox.paddingRight
                val availableHeight=codeBox.height-codeBox.paddingTop-codeBox.paddingBottom-numberReserve
                lifecycleScope.launch {
                    val bitmap=withContext(Dispatchers.IO) {
                        // Same format encoder as the original SeaCard detail and editor.
                        ru.merrcurys.seacard.core.barcode.generateBarcodeBitmap(result.code,result.type)
                    }
                    if(generation!=token) { bitmap?.recycle(); return@launch }
                    if(bitmap==null) showMessage(if(result.type=="none") "У карты нет кода" else "Не удалось показать код. Откройте редактирование.")
                    else {
                        codeBox.removeAllViews()
                        val image=ImageView(this@QuickCardActivity).apply {
                            scaleType=ImageView.ScaleType.FIT_CENTER
                            setPadding(dp(8),dp(8),dp(8),dp(8))
                            bitmap.density=resources.displayMetrics.densityDpi
                            setImageDrawable(BitmapDrawable(resources,bitmap).apply { isFilterBitmap=false })
                            setBackgroundColor(Color.WHITE)
                        }
                        val scanGroup=LinearLayout(this@QuickCardActivity).apply {
                            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER
                            val boundWidth=(availableWidth-dp(16)).coerceAtLeast(1)
                            val boundHeight=(availableHeight-dp(16)).coerceAtLeast(1)
                            val ratio=minOf(1f,boundWidth.toFloat()/bitmap.width,boundHeight.toFloat()/bitmap.height)
                            addView(image,LinearLayout.LayoutParams((bitmap.width*ratio).toInt().coerceAtLeast(1)+dp(16),(bitmap.height*ratio).toInt().coerceAtLeast(1)+dp(16)))
                            if(valueView.text.isNotBlank()){
                                (valueView.parent as? android.view.ViewGroup)?.removeView(valueView)
                                addView(valueView,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
                            }
                        }
                        codeBox.addView(scanGroup,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
                        // Publish the scannable state only once the generated pixels are laid out.
                        // Some devices finish the async bitmap during a layout/animation traversal.
                        scanGroup.requestLayout();codeBox.requestLayout();root.requestLayout()
                        image.doOnLayout {
                            if(generation==token && image.width>0 && image.height>0){
                                image.contentDescription="Код карты "+result.name;scanReady=true
                            }
                        }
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
        anchorValid=false // moving between sections invalidates the old source position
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
    private fun roundedEdge(color:Int,top:Boolean)=GradientDrawable().apply{setColor(color);val r=dp(24).toFloat();cornerRadii=if(top)floatArrayOf(r,r,r,r,0f,0f,0f,0f) else floatArrayOf(0f,0f,0f,0f,r,r,r,r)}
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
