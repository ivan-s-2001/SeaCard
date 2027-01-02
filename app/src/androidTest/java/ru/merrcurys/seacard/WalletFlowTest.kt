package ru.merrcurys.seacard

import android.graphics.Color
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.swipeDown
import androidx.test.espresso.action.ViewActions.swipeLeft
import ru.merrcurys.seacard.features.quick.QuickFavorites
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.merrcurys.seacard.core.db.CardEntity
import ru.merrcurys.seacard.core.db.DatabaseProvider
import ru.merrcurys.seacard.features.main.MainActivity

@RunWith(AndroidJUnit4::class)
class WalletFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()

    private fun capture(context:android.content.Context,name:String) {
        // Gradle uninstalls the target package after connected tests; persist
        // synthetic screenshots in the emulator's shell-owned Download directory.
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        android.os.ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("screencap -p /sdcard/Download/seacard-$name.png")
        ).use{it.readBytes()}
    }

    @Test fun realWalletSearchAndCheckout() {
        val c=ui.activity
        val dao=DatabaseProvider.get(c).cardDao()
        val name="Тестовая карта для кассы"
        val id=runBlocking { dao.insert(CardEntity(name=name,code="1234567890128",type="ean13",addTime=System.currentTimeMillis(),usageCount=0,color=Color.BLUE,frontCoverPath="cards/lenta.webp",backCoverPath=null,note=null)) }
        try {
            ui.waitUntil(20_000){ ui.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
            ui.onNode(hasSetTextAction()).assertIsDisplayed()
            ui.onNodeWithText("X5 ID").assertDoesNotExist()
            ui.onNodeWithText("Магнит ID").assertDoesNotExist()
            ui.waitUntil(10_000){ui.onAllNodesWithTag("cover-ready-"+name,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
            capture(c,"wallet")
            ui.onNodeWithText(name).performClick()
            // Wait for the database and barcode background task, not only Activity visibility.
            val end=System.currentTimeMillis()+15000
            while(true) {
                try { onView(withContentDescription("Код карты "+name)).check(matches(isDisplayed()));break }
                catch(e:Throwable) { if(System.currentTimeMillis()>=end) throw e;Thread.sleep(250) }
            }
            onView(withText("1234567890128")).check(matches(isDisplayed()))
            // Explicit geometry check: the digits belong directly under the scannable glyph.
            onView(withText("1234567890128")).check { view, _ ->
                val parent=view.parent as android.view.ViewGroup
                val image=parent.getChildAt(0)
                check(image is android.widget.ImageView && view.top>=image.bottom && view.top-image.bottom <= 24*view.resources.displayMetrics.density)
            }
            onView(withId(ru.merrcurys.seacard.R.id.quick_card_face)).check{view,_->
                val plastic=view as android.view.ViewGroup
                val ticket=plastic.parent as android.widget.LinearLayout
                check(ticket.childCount==3)
                val seam=ticket.getChildAt(1)
                val paper=ticket.getChildAt(2)
                check(plastic.bottom==paper.top)
                check(seam.top<plastic.bottom&&seam.bottom>paper.top)
                check(kotlin.math.abs((seam.top+seam.bottom)/2f-paper.top)<=1f)
                check(plastic.width==paper.width&&seam.width==paper.width)
            }
            onView(withText("☆ Избранное")).check{view,_->
                val row=view.parent as android.view.ViewGroup
                check(row.childCount==2&&row.getChildAt(0).height==row.getChildAt(1).height)
                // Measure the actual laid-out labels, not just their button bounds.
                for (i in 0 until row.childCount) {
                    val button=row.getChildAt(i) as android.widget.TextView
                    val layout=checkNotNull(button.layout)
                    check(layout.lineCount>0)
                    check(layout.getLineEnd(layout.lineCount-1)==button.text.length)
                    check(layout.getLineBottom(layout.lineCount-1)<=button.height-button.compoundPaddingTop-button.compoundPaddingBottom)
                }
            }
            capture(c,"checkout")
            onView(withText("☆ Избранное")).perform(click())
            onView(withText("★ Избранное")).check(matches(isDisplayed()))
            onView(withId(ru.merrcurys.seacard.R.id.quick_card_face)).perform(swipeLeft())
            onView(withContentDescription("Код карты "+name)).check(matches(isDisplayed()))
            onView(withId(ru.merrcurys.seacard.R.id.quick_card_face)).perform(swipeDown())
            ui.waitUntil(15_000){ui.onAllNodesWithText("Найти карту").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            ui.onNodeWithText("Избранное").assertIsDisplayed()
            ui.onNodeWithText(name).assertIsDisplayed()
            ui.waitUntil(10_000){ui.onAllNodesWithTag("cover-ready-"+name,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
            capture(c,"favorites")
            ui.onNodeWithText("Избранные").performClick()
            ui.onNodeWithText(name).assertIsDisplayed()
            ui.onNodeWithText("Все").performClick()
            ui.onNode(hasSetTextAction()).performTextInput("несуществующий магазин")
            ui.onNodeWithText("По запросу ничего не найдено").assertIsDisplayed()
            capture(c,"search-empty")
            ui.onNodeWithContentDescription("Очистить поиск").performClick()
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            ui.onNodeWithText("Добавить карту").performClick()
            ui.onNodeWithText("Сканировать карту").assertIsDisplayed()
            ui.onNodeWithText("Выбрать магазин").assertIsDisplayed()
            ui.onNodeWithText("X5 ID").assertDoesNotExist()
            ui.onNodeWithText("Магнит ID").assertDoesNotExist()
            capture(c,"add-card")
            ui.onNodeWithText("Аккаунт магазина").assertDoesNotExist()
        } finally { if(id in QuickFavorites.ids(c))QuickFavorites.toggle(c,id);runBlocking { dao.deleteById(id) } }
    }
    @Test fun enabledMotionSettlesAndReopensWithoutStaleTransforms(){
        val c=ui.activity
        val dao=DatabaseProvider.get(c).cardDao()
        val name="Проверка плавного билета"
        val id=runBlocking{dao.insert(CardEntity(name=name,code="MOTION-CHECK",type="qr",addTime=System.currentTimeMillis(),usageCount=0,color=Color.RED,frontCoverPath="cards/lenta.webp",backCoverPath=null,note=null))}
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        fun animator(value:Int){
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("settings put global animator_duration_scale $value")).use{it.readBytes()}
        }
        try {
            animator(1)
            ui.waitUntil(20_000){ui.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty()}
            repeat(3){
                ui.onNodeWithText(name).performClick()
                val until=System.currentTimeMillis()+15_000
                while(true){
                    try{
                        onView(withContentDescription("Код карты "+name)).check(matches(isDisplayed()))
                        onView(withId(ru.merrcurys.seacard.R.id.quick_card_face)).check{view,_->
                            val ticket=view.parent as android.view.View
                            check(ticket.alpha==1f && ticket.clipBounds==null)
                            check(kotlin.math.abs(ticket.translationX)<.01f&&kotlin.math.abs(ticket.translationY)<.01f)
                            check(ticket.scaleX==1f&&ticket.scaleY==1f)
                        }
                        break
                    }catch(e:Throwable){if(System.currentTimeMillis()>=until)throw e;Thread.sleep(100)}
                }
                androidx.test.espresso.Espresso.pressBack()
                val closedBy=System.currentTimeMillis()+15_000
                while(true){
                    try{
                        onView(withContentDescription("Код карты "+name)).check(androidx.test.espresso.assertion.ViewAssertions.doesNotExist())
                        break
                    }catch(e:Throwable){if(System.currentTimeMillis()>=closedBy)throw e;Thread.sleep(100)}
                }
                ui.waitUntil(15_000){ui.onAllNodesWithText(name).fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            }
        }finally{animator(0);runBlocking{dao.deleteById(id)}}
    }
    @Test fun noCoverLongNameUsesWholeHeaderAndCodeRemainsVisible(){
        val c=ui.activity
        val dao=DatabaseProvider.get(c).cardDao()
        val name="Длинное название собственной карты для покупок в магазине"
        val id=runBlocking{dao.insert(CardEntity(name=name,code="LOCAL-TEST-1234",type="qr",addTime=System.currentTimeMillis(),usageCount=0,color=Color.BLUE,frontCoverPath=null,backCoverPath=null,note=null))}
        try{
            ui.waitUntil(20_000){ui.onAllNodesWithText(name).fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            ui.onNodeWithText(name).performClick()
            val until=System.currentTimeMillis()+15_000
            while(true){
                try{onView(withContentDescription("Код карты "+name)).check(matches(isDisplayed()));break}
                catch(e:Throwable){if(System.currentTimeMillis()>=until)throw e;Thread.sleep(150)}
            }
            onView(withId(ru.merrcurys.seacard.R.id.quick_card_face)).check{view,_->
                val metric=view.tag as ru.merrcurys.seacard.features.wallet.FaceMetrics
                check(!metric.hasImage&&metric.titleWidthPx>=view.width*.78f&&metric.titleLines<=3)
            }
            onView(withText("LOCAL-TEST-1234")).check(matches(isDisplayed()))
            androidx.test.espresso.Espresso.pressBack()
            ui.waitUntil(15_000){ui.onAllNodesWithText(name).fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
        }finally{runBlocking{dao.deleteById(id)}}
    }
    @Test fun overlappingCardsRemainIndividuallyClickable(){
        val c=ui.activity
        val dao=DatabaseProvider.get(c).cardDao()
        val names=listOf("Карта магазина А","Карта магазина Б","Карта магазина В")
        val ids=runBlocking { names.mapIndexed{index,name->
            dao.insert(CardEntity(name=name,code="1234567890128",type="ean13",addTime=System.currentTimeMillis()+index,usageCount=0,
                color=listOf(Color.RED,Color.GREEN,Color.BLUE)[index],
                frontCoverPath="cards/"+listOf("lenta.webp","fixprice.webp","vernyi.webp")[index],backCoverPath=null,note=null))
        }}
        try {
            ui.waitUntil(20_000){ names.all{ui.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()} }
            names.forEach{name->ui.onNodeWithText(name).assertIsDisplayed()}
            ui.waitUntil(10_000){names.all{ui.onAllNodesWithTag("cover-ready-"+it,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}}
            // The compact accessibility configuration intentionally shows rows.
            // Test real stack geometry on the normal font configuration, and verify
            // every accessible row still opens the correct card at large font sizes.
            val accessibilityRows=c.resources.configuration.fontScale>1.15f
            if(!accessibilityRows&&ui.onAllNodesWithContentDescription("Показать стопку").fetchSemanticsNodes().isNotEmpty()){
                ui.onNodeWithContentDescription("Показать стопку").performClick()
            }
            if(!accessibilityRows)ui.waitUntil(10_000){names.all{ui.onAllNodesWithTag("face-title-"+it,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}}
            capture(c,"deck")
            for(name in names){
                val source=if(accessibilityRows){
                    ui.onNodeWithTag("face-title-"+name,useUnmergedTree=true).assertDoesNotExist()
                    null
                }else{
                    val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    ui.onNodeWithTag("face-title-"+name,useUnmergedTree=true)
                        .performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                    layouts.single()
                }
                ui.onNodeWithText(name).performClick()
                val end=System.currentTimeMillis()+15_000
                while(true){
                    try{onView(withContentDescription("Код карты "+name)).check(matches(isDisplayed()));break}
                    catch(e:Throwable){if(System.currentTimeMillis()>=end)throw e;Thread.sleep(150)}
                }
                onView(withId(ru.merrcurys.seacard.R.id.quick_card_face)).check{view,_->
                    val destination=view.tag as ru.merrcurys.seacard.features.wallet.FaceMetrics
                    if(source!=null){
                        check(kotlin.math.abs(destination.titleWidthPx-source.size.width)<=2)
                        check(destination.titleLines==source.lineCount)
                        check(kotlin.math.abs(destination.titleFontSp-source.layoutInput.style.fontSize.value)<0.01f)
                    }else check(destination.titleWidthPx>0&&destination.titleLines in 1..3)
                }
                androidx.test.espresso.Espresso.pressBack()
                ui.waitUntil(15_000){ui.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty()}
            }
        }finally{runBlocking{ids.forEach{dao.deleteById(it)}}}
    }

    @Test fun liveCardsRequireOptInAndCancellingLeavesNoEntry() {
        ui.waitUntil(20_000){ui.onAllNodesWithText("Добавить карту").fetchSemanticsNodes().isNotEmpty()}
        for (shop in listOf("Пятёрочка","Магнит","Дикси","Лента")) {
            ui.onNodeWithText("Добавить карту").performClick()
            ui.onNodeWithText("Динамический код").performScrollTo().performClick()
            ui.onNodeWithText(shop).performScrollTo().performClick()
            ui.waitUntil(15_000){ui.onAllNodesWithText("Войти в магазин").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            ui.onNodeWithText("Войти в магазин").performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("live-qr").assertDoesNotExist()
            ui.onNodeWithContentDescription("Кошелёк").performClick()
            ui.waitUntil(15_000){ui.onAllNodesWithText("Мои карты").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            ui.onNodeWithText(shop).assertDoesNotExist()
        }
    }

    @Test fun retiredOnlineShortcutsDoNotAppear() {
        val prefs=ui.activity.getSharedPreferences("online-wallet-shortcuts",android.content.Context.MODE_PRIVATE)
        val old=prefs.getStringSet("providers",emptySet()).orEmpty().toSet()
        try {
            prefs.edit().putStringSet("providers",setOf("X5","MAGNIT")).commit()
            ui.activityRule.scenario.recreate()
            ui.waitUntil(20_000){ui.onAllNodesWithText("Добавить карту").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText("Пятёрочка").assertDoesNotExist()
            ui.onNodeWithText("Магнит").assertDoesNotExist()
            ui.onNodeWithText("Добавить карту").performClick()
            ui.onNodeWithText("Аккаунт магазина").assertDoesNotExist()
            ui.onNodeWithText("Сканировать карту").assertIsDisplayed()
        } finally {prefs.edit().putStringSet("providers",old).commit()}
    }
    @Test fun fullIllustratedCollectionHasOriginalAndSeparateMascot(){
        val context=ui.activity
        val catalog=ru.merrcurys.seacard.core.design.wallet.MascotCatalog
        check(catalog.enabled(context))
        val names=context.assets.list("cards").orEmpty().filter{it.endsWith(".webp")}
        check(names.size>=230)
        val approved=context.assets.list("cards-mascot").orEmpty().toSet()
        check(approved.size==32 && names.containsAll(approved))
        check(approved.containsAll(listOf("magnit.webp","pyaterochka.webp","diksi.webp","lenta.webp")))
        check(context.assets.list("mascots").orEmpty().toSet()==approved)
        approved.forEach { n->
            val original="cards/"+n
            val art=checkNotNull(catalog.art(context,original))
            check(catalog.cover(context,original)==art.coverPath)
            val cover=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
            context.assets.open(art.coverPath).use{android.graphics.BitmapFactory.decodeStream(it,null,cover)}
            check(cover.outWidth==600&&cover.outHeight==381)
            val mascot=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
            context.assets.open(art.mascotPath).use{android.graphics.BitmapFactory.decodeStream(it,null,mascot)}
            check(mascot.outWidth==512&&mascot.outHeight==512)
            val decoded=context.assets.open(art.mascotPath).use{android.graphics.BitmapFactory.decodeStream(it)}
            check(decoded!=null&&decoded.hasAlpha())
            check(android.graphics.Color.alpha(decoded.getPixel(0,0))<16)
            decoded.recycle()
        }
        check(catalog.cover(context,"cards/lenta.webp",illustrated=false)=="cards/lenta.webp")
    }
    @Test fun fortyDifferentCoversScrollAndOpenAtBothEnds(){
        val context=ui.activity
        val dao=DatabaseProvider.get(context).cardDao()
        val covers=context.assets.list("cards").orEmpty().filter{it.endsWith(".webp")}.sorted().take(40)
        check(covers.size==40)
        val names=covers.indices.map{ "Проверка прокрутки "+it.toString().padStart(2,'0') }
        val ids=runBlocking{covers.mapIndexed{i,cover->
            dao.insert(CardEntity(name=names[i],code="1234567890128",type="ean13",
                addTime=System.currentTimeMillis()+i,usageCount=0,color=Color.BLUE,frontCoverPath="cards/"+cover,backCoverPath=null,note=null))
        }}
        try {
            ui.waitUntil(20_000){ui.onAllNodesWithTag("wallet-list").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            for(name in listOf(names.last(),names.first())){
                ui.onNodeWithTag("wallet-list").performScrollToNode(hasText(name))
                ui.onNodeWithText(name).assertIsDisplayed()
                ui.onNodeWithText(name).performClick()
                val deadline=System.currentTimeMillis()+15_000
                while(true){
                    try{onView(withContentDescription("Код карты "+name)).check(matches(isDisplayed()));break}
                    catch(e:Throwable){if(System.currentTimeMillis()>=deadline)throw e;Thread.sleep(150)}
                }
                androidx.test.espresso.Espresso.pressBack()
                ui.waitUntil(15_000){ui.onAllNodesWithTag("wallet-list").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            }
        }finally{runBlocking{ids.forEach{dao.deleteById(it)}}}
    }


    @Test fun longPressAndListSwitchKeepActionsBoundToTheRightCard() {
        val c = ui.activity
        val dao = DatabaseProvider.get(c).cardDao()
        val names = listOf("Пятёрочка", "Лента", "Магнит", "Дикси")
        val files = listOf("pyaterochka", "lenta", "magnit", "diksi")
        val ids = runBlocking {
            names.mapIndexed { i, name ->
                dao.insert(CardEntity(name = name, code = "99200001234$i", type = "code128",
                    addTime = System.currentTimeMillis() + i, usageCount = 0, color = Color.BLUE,
                    frontCoverPath = "cards/" + files[i] + ".webp", backCoverPath = null, note = null))
            }
        }
        val palette = ru.merrcurys.seacard.core.design.wallet.WalletPalette
        val original = palette.appearance
        val prefs = c.getSharedPreferences("online-wallet-shortcuts", android.content.Context.MODE_PRIVATE)
        val mode = prefs.getBoolean("list-mode", false)
        try {
            ui.waitUntil(20_000) {
                ui.onAllNodesWithTag("cover-ready-Дикси", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithText("Дикси").performTouchInput { longClick() }
            ui.onNodeWithText("Добавить в избранное").performScrollTo().assertIsDisplayed()
            capture(c, "wallet-actions")
            ui.onNodeWithText("Добавить в избранное").performClick()
            ui.waitUntil(5000) { ids.last() in QuickFavorites.ids(c) }
            ui.onNodeWithText("Избранные").performClick()
            ui.onNodeWithText("Дикси").assertIsDisplayed()
            ui.onNodeWithText("Магнит").assertDoesNotExist()
            ui.onNodeWithText("Все").performClick()
            ui.onNodeWithText("Дикси").performTouchInput { longClick() }
            ui.onNodeWithText("Убрать из избранного").performScrollTo().performClick()
            ui.waitUntil(5000) { ids.last() !in QuickFavorites.ids(c) }
            ui.onNodeWithText("Дикси").assertIsDisplayed()
            ui.runOnIdle { palette.setAppearance(c, ru.merrcurys.seacard.core.design.wallet.WalletAppearance.DARK) }
            ui.waitForIdle()
            capture(c, "wallet-dark")
            ui.runOnIdle { palette.setAppearance(c, original) }
            if (c.resources.configuration.fontScale <= 1.15f && !mode) {
                ui.onNodeWithContentDescription("Показать список").performClick()
            }
            ui.onNodeWithText("•• 2343").assertIsDisplayed()
            ui.onNodeWithText("992000012343").assertDoesNotExist()
            ui.waitUntil(10_000) { names.all {
                ui.onAllNodesWithTag("cover-ready-" + it, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            } }
            capture(c, "wallet-list")
            if (c.resources.configuration.fontScale <= 1.15f && !mode) {
                ui.onNodeWithContentDescription("Показать стопку").performClick()
                ui.onNodeWithText("Дикси").assertIsDisplayed()
            }
        } finally {
            ui.runOnIdle { palette.setAppearance(c, original) }
            prefs.edit().putBoolean("list-mode", mode).apply()
            if (ids.last() in QuickFavorites.ids(c)) QuickFavorites.toggle(c, ids.last())
            runBlocking { ids.forEach { dao.deleteById(it) } }
        }
    }
}
