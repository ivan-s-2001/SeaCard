package ru.merrcurys.seacard

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
@OptIn(ExperimentalTestApi::class)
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
    @Test fun walletStartsWithoutSignInAndShowsItsOwnIdentity() {
        waitText("Картёнок")
        waitText("Пока нет карт")
        ui.onNodeWithText("Войти").assertDoesNotExist()
        ui.onNodeWithText("Открыть каталог").assertIsDisplayed()
        capture("wallet-empty")
        openMenu("Настройки")
        waitText("Цвет оформления")
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("О приложении"))
        ui.onNodeWithText("О приложении").performClick()
        waitText("Картёнок")
        ui.onNodeWithText("Лицензия GNU GPL-3.0").assertExists()
        capture("about")
        ui.onNodeWithText("Как хранятся данные").performClick()
        waitText("Данные на устройстве")
        ui.onNodeWithText("Закрыть").performClick()
    }

    @Test fun purchasesTabManualReceiptDeduplicatesAndDeletes(){
        waitText("Картёнок")
        ui.onNodeWithTag("tab-purchases").performClick()
        waitText("Мои покупки")
        waitText("Пока нет чеков")
        capture("purchases-empty")
        ui.onNodeWithText("Ввести QR вручную").performClick()
        waitText("QR чека")
        ui.onNode(hasSetTextAction()).performTextInput("t=20270101T2045&s=125.50&fn=1234567890123456&i=12&fp=1234567890&n=1")
        Espresso.closeSoftKeyboard()
        ui.onNodeWithText("Продолжить").performClick()
        waitText("Добавить чек")
        ui.onNode(hasSetTextAction()).performTextInput("Тестовый магазин")
        Espresso.closeSoftKeyboard()
        ui.onNodeWithText("Сохранить").performClick()
        waitText("Тестовый магазин")
        capture("purchases-list")
        ui.onNode(hasSetTextAction()).performTextInput("несуществующий товар")
        waitText("Чеки не найдены")
        ui.onNodeWithText("Тестовый магазин").assertDoesNotExist()
        capture("purchases-search-empty")
        ui.onNodeWithText("Сбросить фильтры").performScrollTo().performClick()
        waitText("Тестовый магазин")
        // A second insert with identical fiscal identifiers must not change the stored check.
        val synthetic=ru.merrcurys.seacard.features.purchases.FiscalReceipt.parse("t=20270101T2045&s=125.50&fn=1234567890123456&i=12&fp=1234567890&n=1")!!
        ru.merrcurys.seacard.features.purchases.ReceiptStore(ui.activity).use{store->
            check(!store.insert(synthetic,"Дубликат"))
            check(store.all().count{it.fiscal.key==synthetic.key}==1)
        }
        ui.onNodeWithText("Тестовый магазин").performClick()
        waitText("Список товаров не получен. Чек не проверен ФНС.")
        capture("purchase-detail")
        ui.onNodeWithText("Удалить").performClick()
        ui.onNodeWithText("Удалить чек",substring=false).performClick()
        waitText("Пока нет чеков")
        ui.onNodeWithTag("tab-cards").performClick()
        waitText("Картёнок")
    }
    @Test fun manualEntryIsReachableWithoutOpeningTheCamera() {
        waitText("Картёнок")
        ui.onNodeWithText("Добавить карту").performClick()
        ui.onNodeWithText("Ввести номер").performClick()
        waitText("Сначала введите номер")
        ui.onNodeWithText("Варианты").assertDoesNotExist()
        ui.onNodeWithContentDescription("Назад").performClick()
        waitText("Картёнок")
        ui.onNodeWithText("Добавить карту").performClick()
        ui.onNodeWithText("Без штрихкода").performScrollTo().performClick()
        waitText("Сохранить карту")
        ui.onNodeWithText("Нет штрих-кода").assertExists()
        ui.onNodeWithText("Сохранить карту").assertIsNotEnabled()
    }
    @Test fun settingsCatalogueManagementAndScanner() {
        val runtime=InstrumentationRegistry.getInstrumentation()
        android.os.ParcelFileDescriptor.AutoCloseInputStream(runtime.uiAutomation.executeShellCommand("pm grant "+runtime.targetContext.packageName+" android.permission.CAMERA")).use{it.readBytes()}
        waitText("Картёнок")
        openMenu("Настройки")
        waitText("Цвет оформления")
        ui.onNodeWithText("Цвет оформления").assertIsDisplayed()
        capture("settings")
        ui.onNodeWithText("Цвет оформления").performClick()
        ui.onNodeWithText("Закрыть").assertIsDisplayed()
        capture("appearance")
        ui.onNodeWithText("Закрыть").performClick()
        ui.onNodeWithText("Тема приложения").performScrollTo().performClick()
        ui.onNodeWithText("Тёмная").performClick()
        check(ru.merrcurys.seacard.core.design.wallet.WalletPalette.isDark)
        ui.onNodeWithText("Тема приложения").performScrollTo().performClick()
        ui.onNodeWithText("Светлая").performClick()
        check(!ru.merrcurys.seacard.core.design.wallet.WalletPalette.isDark)
        // Toggle only the synthetic emulator, never a user's production wallet.
        val folderRow=ui.onNodeWithText("Вкладки")
        folderRow.performScrollTo().performClick()
        Espresso.pressBack()
        waitText("Картёнок")
        openMenu("Управление картами")
        waitText("Карты")
        capture("manage")
        ui.onNodeWithContentDescription("Создать вкладку").performClick()
        capture("folder")
        Espresso.pressBack()
        ui.onNodeWithContentDescription("Кошелёк").performClick()
        waitText("Картёнок")
        openMenu("Часы")
        onView(withText("Карты на часах")).check(matches(isDisplayed()))
        capture("watch")
        Espresso.pressBack()
        waitText("Картёнок")
        ui.onNodeWithText("Добавить карту").performClick()
        ui.onNodeWithText("Выбрать магазин").performClick()
        waitText("Выберите магазин")
        ui.waitUntil(20_000) {
            ui.onAllNodesWithTag("catalogue-cover-ready", useUnmergedTree = true)
                .fetchSemanticsNodes(atLeastOneRootRequired = false).size >= 2
        }
        ui.onAllNodesWithTag("catalogue-cover-ready", useUnmergedTree = true)[0].assertIsDisplayed()
        capture("catalogue")
        ui.onNode(hasSetTextAction()).performTextInput("5ка")
        ui.waitUntil(20_000) {
            ui.onAllNodesWithTag("catalogue-cover-ready", useUnmergedTree = true)
                .fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1
        }
        capture("catalogue-search")
        ui.onNodeWithContentDescription("Очистить поиск").performClick()
        Espresso.closeSoftKeyboard()
        waitText("Сканировать без обложки")
        // The catalogue can launch scanner without supplying a cover.
        ui.onNodeWithText("Сканировать без обложки").performClick()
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
