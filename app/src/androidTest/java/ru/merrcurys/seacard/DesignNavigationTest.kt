package ru.merrcurys.seacard

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.espresso.Espresso
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.merrcurys.seacard.features.main.MainActivity

/** Real destinations, not standalone decorative preview compositions. */
@RunWith(AndroidJUnit4::class)
class DesignNavigationTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()

    private fun capture(name:String) {
        runCatching { ui.waitForIdle() }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(250)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /sdcard/Download/seacard-$name.png")
        ).use{it.readBytes()}
    }
    private fun waitText(text:String) {
        // A real Activity transition can briefly have zero resumed Compose roots.
        // Missing target still fails after the bounded wait; do not skip assertions.
        ui.waitUntil(20_000){ui.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
    }
    private fun openMenu(item:String) {
        ui.onNodeWithContentDescription("Инструменты").performClick()
        ui.onNodeWithText(item).performClick()
    }
    @Test fun personalKeyPersistsOnlyOnThePhoneUntilDisconnected() {
        val context = ui.activity.applicationContext
        val stored = ru.merrcurys.seacard.features.purchases.ReceiptLookupKey(context)
        // Disposable Android test data. No receipt is ever scanned with this value.
        val sample = "local-" + java.util.UUID.randomUUID().toString()
        check(stored.get() == null)
        try {
            waitText("Мои карты")
            ui.onNodeWithTag("tab-purchases").performClick()
            waitText("Мои покупки")
            fun settings() {
                ui.onNodeWithContentDescription("Инструменты покупок").performClick()
                ui.onNodeWithText("Получение состава чека").performClick()
                waitText("Товары из чеков")
            }
            settings()
            ui.onNodeWithText("Подключить").assertIsNotEnabled()
            ui.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performScrollTo().performTextInput(sample)
            Espresso.closeSoftKeyboard()
            ui.onNodeWithText("Подключить").assertIsEnabled().performClick()
            ui.waitUntil(10_000) { ui.onAllNodesWithText("Товары из чеков").fetchSemanticsNodes().isEmpty() }
            check(stored.get() == sample)
            val prefs = context.getSharedPreferences("receipt_lookup_private", android.content.Context.MODE_PRIVATE)
            check(prefs.getString("key", null)?.contains(sample) == false)
            ui.activityRule.scenario.recreate()
            waitText("Мои покупки")
            settings()
            ui.onNodeWithText("Ключ сохранён на этом телефоне").assertIsDisplayed()
            ui.onNodeWithText("Отключить и удалить ключ").performScrollTo().performClick()
            ui.waitUntil(5000) { stored.get() == null && !prefs.contains("key") }
        } finally {
            stored.clear()
        }
    }

    @Test fun purchasesTabManualReceiptDeduplicatesAndDeletes(){
        waitText("Мои карты")
        ui.onNodeWithTag("tab-purchases").performClick()
        waitText("Мои покупки")
        capture("purchases-empty")
        ui.onNodeWithTag("receipt-manual-top").assertIsDisplayed().performClick()
        waitText("QR чека")
        ui.onNodeWithText("Отмена").performClick()
        // On compact screens the empty action can require scrolling. Verify both real entry points.
        ui.onNodeWithTag("purchases-list").performScrollToNode(hasTestTag("receipt-manual-empty"))
        ui.onNodeWithTag("receipt-manual-empty").assertIsDisplayed().performClick()
        waitText("QR чека")
        ui.onNode(hasSetTextAction()).performTextInput("t=20270101T2045&s=125.50&fn=1234567890123456&i=12&fp=1234567890&n=1")
        Espresso.closeSoftKeyboard()
        ui.onNodeWithText("Продолжить").performClick()
        waitText("Добавить чек")
        ui.onNode(hasSetTextAction()).performTextInput("Тестовый магазин")
        Espresso.closeSoftKeyboard()
        ui.onNodeWithText("Сохранить").performClick()
        waitText("История")
        ui.onNodeWithTag("purchases-list").performScrollToNode(hasText("Тестовый магазин"))
        ui.onNodeWithText("Тестовый магазин").assertIsDisplayed()
        capture("purchases-list")
        // A second insert with identical fiscal identifiers must not change the stored check.
        val synthetic=ru.merrcurys.seacard.features.purchases.FiscalReceipt.parse("t=20270101T2045&s=125.50&fn=1234567890123456&i=12&fp=1234567890&n=1")!!
        ru.merrcurys.seacard.features.purchases.ReceiptStore(ui.activity).use{store->
            check(!store.insert(synthetic,"Дубликат"))
            check(store.all().count{it.fiscal.key==synthetic.key}==1)
        }
        ui.onNodeWithText("Тестовый магазин").performClick()
        waitText("Список товаров не получен. Чек не проверен ФНС.")
        ui.onNodeWithText("Загрузить из JSON").performScrollTo().assertIsDisplayed()
        capture("purchase-detail")
        ui.onNodeWithText("Подключить API").performScrollTo().performClick()
        waitText("Товары из чеков")
        ui.onNodeWithText("Личный кабинет").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Подключить").assertIsNotEnabled()
        Espresso.pressBack()
        waitText("Удалить")
        ui.onNodeWithText("Удалить").performClick()
        ui.onNodeWithText("Удалить чек",substring=false).performClick()
        waitText("Пока нет чеков")
        ui.onNodeWithTag("tab-cards").performClick()
        waitText("Мои карты")
    }
    @Test fun settingsCatalogueManagementAndScanner() {
        val runtime=InstrumentationRegistry.getInstrumentation()
        android.os.ParcelFileDescriptor.AutoCloseInputStream(runtime.uiAutomation.executeShellCommand("pm grant "+runtime.targetContext.packageName+" android.permission.CAMERA")).use{it.readBytes()}
        waitText("Мои карты")
        openMenu("Настройки")
        waitText("Тема приложения")
        ui.onNodeWithText("Тема приложения").assertIsDisplayed()
        ui.onNodeWithText("Цвет оформления").assertDoesNotExist()
        ui.onNodeWithText("Отключать NFC").assertDoesNotExist()
        ui.onNodeWithText("Отображение карт").assertDoesNotExist()
        ui.onNodeWithText("Иллюстрации карт").assertDoesNotExist()
        capture("settings")
        ui.onNodeWithText("Тема приложения").performClick()
        ui.onNodeWithText("Тёмная").assertIsDisplayed()
        capture("appearance")
        ui.onNodeWithText("Тёмная").performClick()
        check(ru.merrcurys.seacard.core.design.wallet.WalletPalette.isDark)
        ui.onNodeWithText("Тема приложения").performScrollTo().performClick()
        ui.onNodeWithText("Светлая").performClick()
        check(!ru.merrcurys.seacard.core.design.wallet.WalletPalette.isDark)
        ui.onNodeWithText("Создать резервную копию").performScrollTo().assertIsDisplayed()
        Espresso.pressBack()
        waitText("Мои карты")
        openMenu("Управление картами")
        waitText("Карты")
        capture("manage")
        ui.onNodeWithContentDescription("Создать вкладку").performClick()
        capture("folder")
        Espresso.pressBack()
        ui.onNodeWithContentDescription("Кошелёк").performClick()
        waitText("Мои карты")
        openMenu("Часы")
        onView(withText("Карты на часах")).check(matches(isDisplayed()))
        capture("watch")
        Espresso.pressBack()
        waitText("Мои карты")
        ui.onNodeWithText("Добавить карту").performClick()
        ui.onNodeWithText("Выбрать магазин").performClick()
        waitText("Выберите магазин")
        ui.waitUntil(20_000){ui.onAllNodesWithTag("catalogue-cover-ready",useUnmergedTree=true).fetchSemanticsNodes(atLeastOneRootRequired=false).size>=2}
        capture("catalogue")
        // The catalogue can launch scanner without supplying a cover.
        ui.onNodeWithText("Добавить вручную").performClick()
        waitText("Варианты")
        capture("scanner")
        ui.onNodeWithText("Варианты").performClick()
        waitText("Способ добавления")
        capture("scan-options")
        ui.onNodeWithText("Ручной ввод номера").performClick()
        ui.onNodeWithText("Продолжить").performClick()
        waitText("Номер карты")
        ui.onNodeWithText("Сначала введите номер").assertIsDisplayed()
        ui.onNodeWithText("EAN 13").assertDoesNotExist()
        capture("manual-code")
        ui.onNode(hasSetTextAction()).performTextInput("5901234123457")
        Espresso.closeSoftKeyboard()
        waitText("Aztec")
        ui.onNodeWithTag("manual-code-list").performScrollToNode(hasContentDescription("EAN 13 — образец"))
        ui.onNodeWithContentDescription("EAN 13 — образец").assertIsDisplayed()
        capture("manual-valid")
        ui.onNodeWithContentDescription("Назад").performClick()
        waitText("Варианты")
        ui.onNodeWithText("Варианты").performClick()
        ui.onNodeWithText("Добавить карту без штрих-кода").performClick()
        waitText("Сохранить карту")
        capture("card-editor")
    }
}
