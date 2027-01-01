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
    @Test fun settingsCatalogueManagementAndScanner() {
        val runtime=InstrumentationRegistry.getInstrumentation()
        android.os.ParcelFileDescriptor.AutoCloseInputStream(runtime.uiAutomation.executeShellCommand("pm grant "+runtime.targetContext.packageName+" android.permission.CAMERA")).use{it.readBytes()}
        waitText("Мои карты")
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
