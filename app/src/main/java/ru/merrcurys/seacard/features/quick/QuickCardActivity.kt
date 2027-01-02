package ru.merrcurys.seacard.features.quick

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Color
import android.view.View
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.animation.ValueAnimator
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.material3.MaterialTheme
import ru.merrcurys.seacard.core.design.Typography
import ru.merrcurys.seacard.core.design.wallet.WalletColorScheme
import ru.merrcurys.seacard.core.design.wallet.WalletShapes
import ru.merrcurys.seacard.features.wallet.WalletFace
import ru.merrcurys.seacard.features.wallet.SharedCardFace
import ru.merrcurys.seacard.features.wallet.FaceMetrics
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.delay
import androidx.core.content.res.ResourcesCompat
import ru.merrcurys.seacard.core.design.wallet.MascotCatalog
import ru.merrcurys.seacard.core.design.applySeaCardSystemBarColors
import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import ru.merrcurys.seacard.core.design.wallet.WalletPalette
import ru.merrcurys.seacard.core.design.wallet.CheckoutDesign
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
    private lateinit var codeBox: FrameLayout
    private lateinit var valueView: TextView
    private lateinit var favorite: Button
    private lateinit var shortcut: Button
    private lateinit var edit: Button
    private var card: Card? = null
    private var job: Job? = null
    private var generation = 0
    private var scanReady=false
    private var faceState=mutableStateOf<WalletFace?>(null)
    private var faceStar=mutableStateOf(false)
    private val faceVisible = mutableFloatStateOf(1f)
    private var faceAttachment=mutableFloatStateOf(1f)
    private var renderedStyle=true
    private var artWait:Job?=null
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
            val edge=dp(CheckoutDesign.edge(resources.configuration.screenWidthDp))
            view.setPadding(i.left+edge,i.top+dp(CheckoutDesign.TOP),i.right+edge,i.bottom+dp(CheckoutDesign.BOTTOM)); wi
        }
        val close = action("←  Кошелёк").apply { gravity=Gravity.CENTER_VERTICAL or Gravity.START; setOnClickListener {closeToWallet()} }
        root.addView(close, LinearLayout.LayoutParams(-2,-2).apply {gravity=Gravity.START})
        brandHeader=object:FrameLayout(this){
            // The face is decorative; its ComposeView must not steal the native ticket drag.
            override fun onInterceptTouchEvent(ev:MotionEvent):Boolean =
                !compactTicket || super.onInterceptTouchEvent(ev)
        }.apply {
            id=R.id.quick_card_face
            addView(ComposeView(this@QuickCardActivity).apply{
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent{
                    MaterialTheme(colorScheme=WalletColorScheme,typography=Typography,shapes=WalletShapes){
                        val face=faceState.value
                        if(face!=null)SharedCardFace(face,faceStar.value,Modifier.fillMaxSize(),
                            onImageReady={brandHeader.post{if(card?.id==face.card?.id){artWait?.cancel();beginOpening()}}},
                            onMetrics={brandHeader.tag=it},attachmentProgress=faceAttachment.floatValue,
                            visibleFraction = { faceVisible.floatValue })
                    }
                }
            },FrameLayout.LayoutParams(-1,-1))
        }
        val config=resources.configuration
        val compact=CheckoutDesign.compact(config.screenHeightDp,config.fontScale)
        val coverHeight=CheckoutDesign.faceHeight(CheckoutDesign.contentWidth(config.screenWidthDp).toFloat(),compact).toInt()
        compactTicket=compact;faceHeightDp=coverHeight
        ticket=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL;clipChildren=false;clipToPadding=false
            background=rounded(CheckoutDesign.PAPER,CheckoutDesign.CARD_RADIUS);elevation=dp(CheckoutDesign.ELEVATION).toFloat()
        }
        root.addView(ticket,LinearLayout.LayoutParams(if(!compact)origin?.width?:-1 else -1,-2).apply{topMargin=dp(CheckoutDesign.GAP);gravity=android.view.Gravity.CENTER_HORIZONTAL})
        ticket.addView(brandHeader,LinearLayout.LayoutParams(-1,if(!compact)origin?.height?:dp(coverHeight) else dp(coverHeight)))
        seam=TicketSeamView(this).apply{
            // The seam overlays BOTH pieces instead of consuming separate layout space.
            translationZ=dp(1).toFloat()
        }
        ticket.addView(seam,LinearLayout.LayoutParams(-1,dp(CheckoutDesign.SEAM)).apply{
            topMargin=-dp(CheckoutDesign.SEAM)/2
            bottomMargin=-(dp(CheckoutDesign.SEAM)+topMargin)
        })
        codeBox = FrameLayout(this).apply {
            background=roundedEdge(CheckoutDesign.PAPER,false)
            setPadding(dp(CheckoutDesign.PAPER_PADDING),dp(CheckoutDesign.PAPER_PADDING),dp(CheckoutDesign.PAPER_PADDING),dp(CheckoutDesign.PAPER_PADDING))
        }
        ticket.addView(codeBox,LinearLayout.LayoutParams(-1,dp(paperHeightDp(false))))
        valueView = label("",16f,false).apply {
            setTextColor(CheckoutDesign.PAPER_INK)
            fontFeatureSettings = "tnum"
            letterSpacing = .045f
            maxLines = 2
        }
        // One continuous card-and-ticket. Dragging only its artwork down returns to the wallet.
        var downY=0f
        var downX=0f
        var distance=0f
        var dragging=false
        var horizontal=false
        var canDrag=false
        var dragBase=0f
        val threshold = dp(TicketMotion.DISMISS_DP).toFloat()
        val slop=ViewConfiguration.get(this).scaledTouchSlop
        if(!compact)brandHeader.setOnTouchListener { view,event->
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN->{downY=event.rawY;downX=event.rawX;distance=0f;dragging=false;horizontal=false;canDrag=opened&&!closing;if(canDrag){ticket.animate().cancel();dragBase=ticket.translationY};true}
                MotionEvent.ACTION_MOVE->{
                    val dx=kotlin.math.abs(event.rawX-downX);val dy=event.rawY-downY
                    if(!dragging&&!horizontal&&(dx>slop||kotlin.math.abs(dy)>slop)){
                        if (dy > slop && dy > dx) {
                            dragging = true
                            view.parent.requestDisallowInterceptTouchEvent(true)
                        } else horizontal = true
                    }
                    if (dragging && canDrag && !closing) {
                        distance = (dy - slop).coerceAtLeast(0f)
                        ticket.translationY = dragBase + TicketMotion.dragOffset(distance, threshold)
                    }
                    true
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{
                    if(!canDrag||closing)return@setOnTouchListener true
                    if(event.actionMasked==MotionEvent.ACTION_UP&&dragging&&distance>=threshold){
                        closeToWallet()
                    }else if(ValueAnimator.areAnimatorsEnabled())ticket.animate().translationY(0f).rotation(0f).setInterpolator(PathInterpolator(0.2f,0.8f,0.3f,1f)).setDuration(TicketMotion.RETURN_MS.toLong()).start()
                    else {ticket.translationY=0f;ticket.rotation=0f}
                    true
                }
                else->true
            }
        }
        // Number and scan glyph share one centered group; actions remain at the bottom.
        val quickTools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        favorite = action("☆ Избранное").apply { setOnClickListener { card?.let {
            val selected=QuickFavorites.ids(this@QuickCardActivity)
            if(it.id !in selected && selected.size==QuickFavorites.MAX_SLOTS) {
                android.app.AlertDialog.Builder(this@QuickCardActivity).setTitle("Быстрые карты")
                    .setMessage("В виджете уже четыре карты. Заменить последнюю?")
                    .setNegativeButton("Отмена",null).setPositiveButton("Заменить"){_,_->toggleFavorite(it.id)}.show()
            } else toggleFavorite(it.id)
        }}}
        shortcut = action("Ярлык").apply { setOnClickListener { card?.let { pin(it) } } }
        quickTools.addView(favorite,LinearLayout.LayoutParams(0,-1,1f).apply{rightMargin=dp(CheckoutDesign.SMALL_GAP/2)})
        quickTools.addView(shortcut,LinearLayout.LayoutParams(0,-1,1f).apply{leftMargin=dp(CheckoutDesign.SMALL_GAP/2)})
        root.addView(quickTools,LinearLayout.LayoutParams(-1,dp(CheckoutDesign.actionHeight(config.fontScale))).apply { topMargin=dp(CheckoutDesign.GAP) })
        edit = action("Редактировать").apply { setOnClickListener { card?.let {
            startActivity(Intent(this@QuickCardActivity, CardDetailActivity::class.java).putExtra("card_id",it.id))
        }}}
        root.addView(edit,LinearLayout.LayoutParams(-1,dp(CheckoutDesign.actionHeight(config.fontScale))).apply{topMargin=dp(CheckoutDesign.SMALL_GAP)})
        controls=listOf(close,quickTools,edit)
        // Allow the last action to scroll into view on short windows and with three-button navigation.
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(root, FrameLayout.LayoutParams(-1, -2))
        })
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
        faceVisible.floatValue=1f;faceAttachment.floatValue=1f;seam.alpha=1f
        ticket.alpha=1f;ticket.translationX=0f;ticket.translationY=0f
        ticket.scaleX=1f;ticket.scaleY=1f;ticket.rotation=0f;ticket.clipBounds=null
        ticket.elevation=dp(CheckoutDesign.ELEVATION).toFloat();backdrop.alpha=255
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
    private fun renderMotion(p:Float,dragY:Float=0f){
        progress=p
        val frame=TicketMotion.frame(p,ticket.width.coerceAtLeast(1),brandHeader.height.coerceAtLeast(1),
            ticket.height.coerceAtLeast(1),motionX,motionY,motionScaleX,motionScaleY,motionHeight,motionAnchored)
        ticket.pivotX=0f;ticket.pivotY=0f
        ticket.translationX=frame.x;ticket.translationY=frame.y+dragY
        ticket.scaleX=frame.scaleX;ticket.scaleY=frame.scaleY
        clip.set(0,0,ticket.width,frame.clipHeight);ticket.clipBounds=clip
        val attached=((frame.clipHeight-brandHeader.height).toFloat()/dp(CheckoutDesign.SEAM).coerceAtLeast(1)).coerceIn(0f,1f)
        faceVisible.floatValue = (frame.clipHeight.toFloat() / brandHeader.height.coerceAtLeast(1)).coerceAtMost(1f)
        faceAttachment.floatValue=attached;seam.alpha=attached
        ticket.alpha=frame.alpha;ticket.elevation=dp(CheckoutDesign.ELEVATION)*frame.elevation
        backdrop.alpha=((if(origin!=null&&!motionAnchored)frame.alpha else frame.backdrop)*255).toInt()
        controls.forEach{it.alpha=frame.tools;it.translationY=dp(10)*(1f-frame.tools)}
    }
    private fun beginOpening(){
        if(opened||openMotion!=null||closing)return
        ticket.doOnLayout{
            if(opened||closing||openMotion!=null)return@doOnLayout
            if(!ValueAnimator.areAnimatorsEnabled()){completeOpening();return@doOnLayout}
            measureMotion(true);renderMotion(0f)
            openMotion=ValueAnimator.ofFloat(0f,1f).apply {
                duration=TicketMotion.openMillis(motionAnchored).toLong()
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
        stopMotion()
        if(wasOpened)measureMotion(!intent.getBooleanExtra("wallet_unstable_sort",false))
        // Reverse the exact same timeline from the current frame. No snap to the fully opened ticket.
        openMotion=ValueAnimator.ofFloat(initial,0f).apply{
            duration=TicketMotion.closeMillis(motionAnchored,initial).toLong()
            interpolator=LinearInterpolator()
            addUpdateListener{
                val p=it.animatedValue as Float
                val remaining=if(initial>0f)p/initial else 0f
                renderMotion(p,drag*remaining)
            }
            addListener(object:AnimatorListenerAdapter(){override fun onAnimationEnd(animation:Animator){openMotion=null;finishNow()}})
            start()
        }
    }
    override fun onDestroy(){
        artWait?.cancel();stopMotion()
        super.onDestroy()
    }
    private fun paperHeightDp(square:Boolean)=CheckoutDesign.paperHeight(
        square,resources.configuration.screenHeightDp,faceHeightDp,compactTicket)
    private fun prepareLoading(){
        card=null;scanReady=false;artWait?.cancel();faceState.value=null;valueView.text=""
        brandHeader.tag=null
        favorite.isEnabled=false;shortcut.isEnabled=false;edit.isEnabled=false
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
                if(reuse){anchorValid=false;prepareLoading()}
                beginOpening();showMessage("Откройте кошелёк и выберите другую карту"); return@launch
            }
            val style=MascotCatalog.enabled(this@QuickCardActivity)
            if(reuse&&previous!=null&&previous.copy(usageCount=result.usageCount)==result&&renderedStyle==style&&renderedDark==WalletPalette.isDark){
                card=result
                faceStar.value=result.id in QuickFavorites.ids(this@QuickCardActivity)
                renderFavorite(faceStar.value)
                return@launch
            }
            if(reuse){anchorValid=false;prepareLoading()}
            renderedStyle=style;renderedDark=WalletPalette.isDark
            card=result;faceStar.value=result.id in QuickFavorites.ids(this@QuickCardActivity);faceState.value=WalletFace(result)
            val square=result.type.lowercase() in setOf("qr","aztec","datamatrix")
            codeBox.layoutParams=(codeBox.layoutParams as LinearLayout.LayoutParams).apply{height=dp(paperHeightDp(square))}
            // Source image is already cached in the deck; never switch to a different
            // title/art layout. If its image is slow, fall back to a normal fade.
            if(!opened){
                artWait=lifecycleScope.launch{
                    delay(TicketMotion.ART_WAIT_MS)
                    if(generation==token&&!opened&&openMotion==null){
                        anchorValid=false;beginOpening()
                    }
                }
            }
            valueView.text=if(result.code.length <= 45) result.code else ""
            favorite.isEnabled=true; shortcut.isEnabled=true; edit.isEnabled=true
            renderFavorite(faceStar.value)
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
    private fun toggleFavorite(id: Long) {
        anchorValid=false // moving between sections invalidates the old source position
        val enabled=QuickFavorites.toggle(this,id)
        faceStar.value=enabled
        renderFavorite(enabled)
        favorite.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
    }
    private fun renderFavorite(selected: Boolean) {
        favorite.isSelected = selected
        favorite.text = if (selected) "★ Избранное" else "☆ Избранное"
        favorite.setTextColor(if (selected) WalletPalette.SELECTED_INK else WalletPalette.INK)
        favorite.background = actionBackground(if (selected) WalletPalette.SELECTED else WalletPalette.PANEL)
    }
    private fun showMessage(message: String) {
        codeBox.removeAllViews()
        val text=label(message,18f,false).apply {setTextColor(CheckoutDesign.PAPER_INK);gravity=Gravity.CENTER;setPadding(dp(18),0,dp(18),0)}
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
    private fun roundedEdge(color:Int,top:Boolean)=GradientDrawable().apply{setColor(color);val r=dp(CheckoutDesign.CARD_RADIUS).toFloat();cornerRadii=if(top)floatArrayOf(r,r,r,r,0f,0f,0f,0f) else floatArrayOf(0f,0f,0f,0f,r,r,r,r)}
    private fun rounded(color:Int,radius:Int)=GradientDrawable().apply{setColor(color);cornerRadius=dp(radius).toFloat()}
    private fun action(caption:String)=Button(this).apply{
        text=caption;isAllCaps=false;textSize=CheckoutDesign.actionTextSize(resources.configuration.screenWidthDp,resources.configuration.fontScale);minHeight=dp(CheckoutDesign.actionHeight(resources.configuration.fontScale));minimumHeight=minHeight;maxLines=2
        includeFontPadding=false;stateListAnimator=null;elevation=0f
        minWidth=0; minimumWidth=0; gravity=Gravity.CENTER
        setPadding(dp(8),dp(6),dp(8),dp(6));setTextColor(WalletPalette.INK)
        typeface=ResourcesCompat.getFont(this@QuickCardActivity,R.font.inter_700)?:Typeface.DEFAULT_BOLD
        background = actionBackground(WalletPalette.PANEL)
    }
    private fun actionBackground(color: Int): RippleDrawable {
        val radius = CheckoutDesign.ACTION_RADIUS
        return RippleDrawable(ColorStateList.valueOf(if (WalletPalette.isDark) 0x22FFFFFF else 0x18000000),
            rounded(color, radius), rounded(Color.WHITE, radius))
    }
    private fun dp(value:Int)=(value*resources.displayMetrics.density+0.5f).toInt()
    companion object {
        fun intent(context: Context, id: Long) = Intent(context,QuickCardActivity::class.java).apply {
            action=Intent.ACTION_VIEW; putExtra("card_id",id)
            flags=Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
    }
}
