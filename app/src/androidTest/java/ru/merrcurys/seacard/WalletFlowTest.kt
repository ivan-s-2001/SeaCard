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
        val id=runBlocking { dao.insert(CardEntity(name=name,code="1234567890128",type="ean13",addTime=System.currentTimeMillis(),usageCount=0,color=Color.BLUE,frontCoverPath="cards/pyaterochka.webp",backCoverPath=null,note=null)) }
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
            onView(withText(name)).check{view,_->
                val plastic=view.parent as android.view.ViewGroup
                val ticket=plastic.parent as android.widget.LinearLayout
                check(ticket.childCount==3)
                val seam=ticket.getChildAt(1)
                val paper=ticket.getChildAt(2)
                check(seam.bottom==paper.top&&plastic.bottom==seam.top)
                check(plastic.width==paper.width&&seam.width==paper.width)
            }
            capture(c,"checkout")
            onView(withText("☆ В избранное")).perform(click())
            onView(withText("★ Избранное")).check(matches(isDisplayed()))
            onView(withText(name)).perform(swipeLeft())
            onView(withContentDescription("Код карты "+name)).check(matches(isDisplayed()))
            onView(withText(name)).perform(swipeDown())
            ui.waitUntil(15_000){ui.onAllNodesWithText("Найти карту").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            ui.onNodeWithText("Избранное").assertIsDisplayed()
            ui.onNodeWithText(name).assertIsDisplayed()
            ui.waitUntil(10_000){ui.onAllNodesWithTag("cover-ready-"+name,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
            capture(c,"favorites")
            ui.onNodeWithText("Избранное").performClick()
            ui.onNodeWithText("Избранное").assertIsSelected()
            ui.onNodeWithText(name).assertIsDisplayed()
            ui.onNodeWithText("Все карты").performClick()
            ui.onNodeWithText("Все карты").assertIsSelected()
            ui.onNode(hasSetTextAction()).performTextInput("несуществующий магазин")
            ui.onNodeWithText("Карты не найдены").assertIsDisplayed()
            ui.onNodeWithText("Сбросить поиск").assertIsDisplayed()
            capture(c,"search-empty")
            ui.onNodeWithContentDescription("Очистить поиск").performClick()
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            ui.onNodeWithText("Добавить карту").performClick()
            ui.onNodeWithText("Сканировать карту").assertIsDisplayed()
            ui.onNodeWithText("Выбрать магазин").assertIsDisplayed()
            ui.onNodeWithText("Из галереи").assertIsDisplayed()
            ui.onNodeWithText("Ввести номер").assertIsDisplayed()
            ui.onNodeWithText("X5 ID").assertDoesNotExist()
            ui.onNodeWithText("Магнит ID").assertDoesNotExist()
            capture(c,"add-card")
            ui.onNodeWithText("Аккаунт магазина").performScrollTo().performClick()
            ui.onNodeWithText("X5 ID").assertIsDisplayed()
            ui.onNodeWithText("Магнит ID").performScrollTo().assertIsDisplayed()
            ui.waitUntil(10_000){listOf("Пятёрочка","Магнит").all{ui.onAllNodesWithTag("cover-ready-"+it,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}}
            capture(c,"accounts")
            ui.onNodeWithContentDescription("Назад к добавлению").performClick()
            ui.onNodeWithText("Сканировать карту").assertIsDisplayed()
            ui.onNodeWithText("X5 ID").assertDoesNotExist()
        } finally { if(id in QuickFavorites.ids(c))QuickFavorites.toggle(c,id);runBlocking { dao.deleteById(id) } }
    }
    @Test fun lastDigitsAndFavoriteActionsWorkWithoutOpeningCheckout() {
        val context = ui.activity
        val dao = DatabaseProvider.get(context).cardDao()
        val name = "Карта для проверки поиска"
        val id = runBlocking {
            dao.insert(CardEntity(name = name, code = "5901234123457", type = "ean13",
                addTime = System.currentTimeMillis(), usageCount = 0, color = Color.BLUE,
                frontCoverPath = "cards/magnit.webp", backCoverPath = null, note = null))
        }
        try {
            ui.waitUntil(20_000) { ui.onAllNodesWithText(name).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
            ui.onNode(hasSetTextAction()).performTextInput("3457")
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            ui.onNodeWithText(name).assertIsDisplayed()
            ui.onNodeWithText("Избранное").performClick()
            ui.onNodeWithText("Показать найденные").performClick()
            ui.onNodeWithText(name).performSemanticsAction(SemanticsActions.OnLongClick) { it() }
            ui.onNodeWithText("В избранное").performClick()
            ui.onNodeWithText("Избранное").performClick()
            ui.onNodeWithText(name).assertIsDisplayed()
            check(id in QuickFavorites.ids(context))
            check(runBlocking { dao.getById(id) }?.usageCount == 0)
        } finally {
            if (id in QuickFavorites.ids(context)) QuickFavorites.toggle(context, id)
            runBlocking { dao.deleteById(id) }
        }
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
            onView(withText(name)).check{view,_->
                val header=view.parent as android.view.ViewGroup
                check(view.width>=header.width*0.9f)
                check(view is android.widget.TextView&&view.lineCount<=3)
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
                frontCoverPath="cards/"+listOf("pyaterochka.webp","magnit.webp","x5.webp")[index],backCoverPath=null,note=null))
        }}
        try {
            ui.waitUntil(20_000){ names.all{ui.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()} }
            names.forEach{name->ui.onNodeWithText(name).assertIsDisplayed()}
            ui.waitUntil(10_000){names.all{ui.onAllNodesWithTag("cover-ready-"+it,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}}
            capture(c,"deck")
            for(name in names){
                ui.onNodeWithText(name).performClick()
                val end=System.currentTimeMillis()+15_000
                while(true){
                    try{onView(withContentDescription("Код карты "+name)).check(matches(isDisplayed()));break}
                    catch(e:Throwable){if(System.currentTimeMillis()>=end)throw e;Thread.sleep(150)}
                }
                androidx.test.espresso.Espresso.pressBack()
                ui.waitUntil(15_000){ui.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty()}
            }
        }finally{runBlocking{ids.forEach{dao.deleteById(it)}}}
    }

    @Test fun onlineProviderOpensFromWalletAndRemainsReachable(){
        val prefs=ui.activity.getSharedPreferences("online-wallet-shortcuts",android.content.Context.MODE_PRIVATE)
        val old=prefs.getStringSet("providers",emptySet()).orEmpty().toSet()
        val oldFav=prefs.getStringSet("linked-favorites",emptySet()).orEmpty().toSet()
        val portalPrefs=ui.activity.getSharedPreferences("portal-display",android.content.Context.MODE_PRIVATE)
        val hadFlag=portalPrefs.contains("card-requested-X5")
        val oldFlag=portalPrefs.getBoolean("card-requested-X5",false)
        try {
            portalPrefs.edit().remove("card-requested-X5").commit()
            ui.waitUntil(20_000){ui.onAllNodesWithText("Добавить карту").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            ui.onNodeWithText("Добавить карту").performClick()
            ui.onNodeWithText("Аккаунт магазина").performScrollTo().performClick()
            ui.onNodeWithText("X5 ID").performClick()
            ui.waitUntil(20_000){ui.onAllNodesWithTag("portal-section-CARD").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            ui.onNodeWithTag("portal-section-ACCOUNT").assertIsSelected()
            ui.onNodeWithTag("official-web").assertExists()
            ui.onNodeWithTag("portal-section-CARD").performClick()
            ui.onNodeWithTag("portal-section-CARD").assertIsSelected()
            ui.onNodeWithContentDescription("К кошельку").performClick()
            ui.waitUntil(20_000){ui.onAllNodesWithText("Пятёрочка").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            ui.onNodeWithText("Перекрёсток").assertIsDisplayed()
            ui.onNodeWithText("Перекрёсток",useUnmergedTree=true).performSemanticsAction(SemanticsActions.GetTextLayoutResult){get->
                val results=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                check(get(results)&&results.single().lineCount==1){"Название магазина не должно разбиваться посреди слова"}
            }
            ui.onNodeWithText("Онлайн-карты").assertDoesNotExist()
            ui.onNodeWithText("Все карты").assertIsDisplayed()
            capture(ui.activity,"linked-common-deck")
            ui.onNodeWithText("Пятёрочка").performClick()
            ui.waitUntil(20_000){ui.onAllNodesWithTag("portal-section-CARD").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            ui.onNodeWithTag("portal-section-ACCOUNT").assertIsSelected()
            ui.onNodeWithContentDescription("К кошельку").performClick()
            ui.waitUntil(20_000){ui.onAllNodesWithText("Перекрёсток").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            ui.onNodeWithText("Перекрёсток").performClick()
            ui.waitUntil(20_000){ui.onAllNodesWithTag("portal-section-CARD").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            check(ui.onAllNodesWithText("Перекрёсток").fetchSemanticsNodes().isNotEmpty())
            ui.onNodeWithTag("portal-section-ACCOUNT").assertIsSelected()
            ui.onNodeWithContentDescription("К кошельку").performClick()
            ui.waitUntil(20_000){ui.onAllNodesWithText("Пятёрочка").fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            ui.onNodeWithText("Пятёрочка").performSemanticsAction(SemanticsActions.OnLongClick){it()}
            ui.onNodeWithText("В избранное").performClick()
            ui.onNodeWithText("Избранное").performClick()
            ui.onNodeWithText("Избранное").assertIsSelected()
            ui.onNodeWithText("Пятёрочка").assertIsDisplayed()
            ui.onNodeWithText("Перекрёсток").assertDoesNotExist()
            ui.onNodeWithText("Все карты").performClick()
            ui.onNodeWithText("Все карты").assertIsSelected()
            ui.onNodeWithText("Пятёрочка").performSemanticsAction(SemanticsActions.OnLongClick){it()}
            ui.onNodeWithText("Убрать карту").performClick()
            ui.onNodeWithText("Убрать").performClick()
            ui.onNodeWithText("Пятёрочка").assertDoesNotExist()
            ui.onNodeWithText("Перекрёсток").assertIsDisplayed()
        } finally {
            prefs.edit().putStringSet("providers",old).putStringSet("linked-favorites",oldFav).commit()
            if(hadFlag)portalPrefs.edit().putBoolean("card-requested-X5",oldFlag).commit() else portalPrefs.edit().remove("card-requested-X5").commit()
        }
    }
    @Test fun fullIllustratedCollectionHasOriginalAndSeparateMascot(){
        val context=ui.activity
        val catalog=ru.merrcurys.seacard.core.design.wallet.MascotCatalog
        val saved=catalog.enabled(context)
        val names=context.assets.list("cards").orEmpty().filter{it.endsWith(".webp")}
        check(names.size==230)
        check(context.assets.list("cards-mascot").orEmpty().toSet()==names.toSet())
        check(context.assets.list("mascots").orEmpty().toSet()==names.toSet())
        try {
            catalog.setEnabled(context,true)
            names.forEach { n->
                val original="cards/"+n
                val art=checkNotNull(catalog.art(context,original))
                check(catalog.cover(context,original)==art.coverPath)
                val cover=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
                context.assets.open(art.coverPath).use{android.graphics.BitmapFactory.decodeStream(it,null,cover)}
                check(cover.outWidth==600&&cover.outHeight==381)
                val mascot=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
                context.assets.open(art.mascotPath).use{android.graphics.BitmapFactory.decodeStream(it,null,mascot)}
                check(mascot.outWidth>0&&mascot.outHeight>0)
            }
            catalog.setEnabled(context,false)
            check(catalog.cover(context,"cards/pyaterochka.webp")=="cards/pyaterochka.webp")
        } finally {catalog.setEnabled(context,saved)}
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

}
