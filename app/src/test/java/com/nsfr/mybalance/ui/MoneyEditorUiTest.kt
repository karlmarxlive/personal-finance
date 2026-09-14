package com.nsfr.mybalance.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import com.nsfr.mybalance.ui.theme.MyBalanceTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import com.nsfr.mybalance.data.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MoneyEditorUiTest {
    @get:Rule val compose = createComposeRule()
    private val account = AccountEntity(1, "Карта", AccountType.CARD, "card", 0, true)
    private val category = CategoryEntity(1, "Продукты", CategoryType.EXPENSE, "groceries", 0xFFFFC107)
    private val occurred = LocalDateTime.of(2026, 9, 12, 15, 42).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun keyboardCalculatesAndClosesOnlyOnCheck() {
        compose.setContent {
            MyBalanceTheme { Surface { Column {
                val state = rememberMoneyInputState(null, "")
                MoneyAmountField(state, "Сумма")
                MoneyKeyboard(state, true)
            } } }
        }
        compose.onNodeWithTag("moneyAmount").performClick()
        listOf("2", "+", "3", "×", "4").forEach { compose.onNodeWithTag("key_$it").performClick() }
        compose.onNodeWithContentDescription("Вычислить").assertExists().performClick()
        compose.onNodeWithTag("moneyAmount").assertTextContains("14")
        compose.onNodeWithTag("moneyKeyboard").assertIsDisplayed()
        compose.onNodeWithContentDescription("Подтвердить сумму").performClick()
        compose.onNodeWithTag("moneyKeyboard").assertDoesNotExist()
        compose.onNodeWithTag("moneyAmount").performClick()
        compose.onNodeWithTag("moneyKeyboard").assertIsDisplayed()
    }

    @Test fun accountAcceptsNegativeExpressionAndRetainsFormOnCheck() {
        var saved: Long? = null
        var dismissed = false
        compose.setContent { MyBalanceTheme {
            AccountEditorDialog(account, 10000, { dismissed = true }, { _, _, _, _ -> }, { _, value -> saved = value })
        } }
        compose.onNodeWithTag("moneyAmount").performClick().performTextReplacement("100−150")
        screenshot("account-keyboard")
        compose.onNodeWithContentDescription("Вычислить").performClick()
        compose.onNodeWithTag("moneyAmount").assertTextContains("-50")
        compose.onNodeWithContentDescription("Подтвердить сумму").performClick()
        assertFalse(dismissed)
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        assertEquals(-5000L, saved)
        assertTrue(dismissed)
    }

    @Test fun transactionSavesExpressionAndSelectedDatePreservingTime() {
        var saved: TransactionEntity? = null
        val transaction = TransactionEntity(1, TransactionType.EXPENSE, 10000, 1, categoryId = 1, occurredAt = occurred)
        compose.setContent { MyBalanceTheme {
            TransactionEditorSheet(listOf(account), listOf(category), emptyMap(), transaction, null, {}, { saved = it }, null)
        } }
        compose.onNodeWithTag("moneyAmount").performClick().performTextReplacement("100+50×2")
        val editorDialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        screenshot("transaction-keyboard")
        compose.onNodeWithTag("operationDate").performScrollTo().performClick()
        screenshot("operation-calendar")
        compose.onNodeWithTag("day_2026-09-08").performClick()
        compose.onNodeWithText("Дата операции").assertDoesNotExist()
        compose.onNodeWithTag("operationDate").assertContentDescriptionEquals("Дата: 08.09.2026")
        screenshot("operation-date-field", editorDialog)
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        assertEquals(20000L, saved?.amountMinor)
        assertEquals(LocalDateTime.of(2026, 9, 8, 15, 42),
            java.time.Instant.ofEpochMilli(saved!!.occurredAt).atZone(ZoneId.systemDefault()).toLocalDateTime())
    }

    @Test fun calendarCurrentDayMonthAndYearSelection() {
        var selected: LocalDate? = null
        compose.setContent { MyBalanceTheme {
            OperationDatePicker(LocalDate.of(2026, 9, 12), { selected = it }, {})
        } }
        compose.onNodeWithTag("day_2026-09-12").performClick()
        assertEquals(LocalDate.of(2026, 9, 12), selected)
        compose.onNodeWithContentDescription("Следующий месяц").performClick()
        compose.onNodeWithTag("day_2026-10-01").performClick()
        assertEquals(LocalDate.of(2026, 10, 1), selected)
        compose.onNodeWithTag("calendarYear").performClick()
        compose.onNodeWithTag("year_2025").performClick()
        compose.onNodeWithTag("day_2025-10-01").performClick()
        assertEquals(LocalDate.of(2025, 10, 1), selected)
    }

    @Test fun invalidTransactionDoesNotDismissOrSave() {
        var dismissed = false
        compose.setContent { MyBalanceTheme {
            TransactionEditorSheet(listOf(account), listOf(category), emptyMap(), null, null, { dismissed = true }, { fail("Invalid save") }, null)
        } }
        compose.onNodeWithTag("moneyAmount").performClick().performTextReplacement("1÷0")
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        compose.onNodeWithText("Нельзя делить на ноль").assertExists()
        compose.onNodeWithTag("moneyAmount").assertTextContains("1÷0")
        assertFalse(dismissed)
        compose.onNodeWithTag("moneyAmount").performTextReplacement("-5")
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        compose.onNodeWithText("Сумма должна быть больше нуля").assertExists()
        assertFalse(dismissed)
    }

    @Test fun amountSurvivesStateRestoration() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MyBalanceTheme { Column {
            val state = rememberMoneyInputState(null, "")
            MoneyAmountField(state, "Сумма")
            MoneyKeyboard(state)
        } } }
        compose.onNodeWithTag("moneyAmount").performClick().performTextReplacement("25+3")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("moneyAmount").assertTextContains("25+3")
        compose.onNodeWithTag("moneyKeyboard").assertIsDisplayed()
    }

    @Test fun backHidesKeyboardBeforeClosingAccount() {
        var dismissed = false
        compose.setContent { MyBalanceTheme {
            AccountEditorDialog(account, 10000, { dismissed = true }, { _, _, _, _ -> }, { _, _ -> })
        } }
        compose.onNodeWithTag("moneyAmount").performClick()
        compose.runOnIdle {
            (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog)
                .onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()
        assertFalse(dismissed)
        compose.onNodeWithTag("moneyKeyboard").assertDoesNotExist()
        compose.onNodeWithTag("moneyAmount").assertIsDisplayed().performClick()
        compose.onNodeWithTag("moneyKeyboard").assertIsDisplayed()
        compose.onNodeWithContentDescription("Подтвердить сумму").performClick()
        compose.runOnIdle {
            (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog)
                .onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()
        assertTrue(dismissed)
    }

    @Test fun newAccountSavesExpressionWithoutEquals() {
        var saved: Long? = null
        compose.setContent { MyBalanceTheme {
            AccountEditorDialog(null, 0, {}, { _, _, value, _ -> saved = value }, { _, _ -> fail("Update instead of create") })
        } }
        compose.onNodeWithTag("moneyAmount").performClick().performTextReplacement("500−750")
        compose.onNodeWithText("Название").performScrollTo().performClick().performTextReplacement("Новый счёт")
        compose.onNodeWithTag("moneyKeyboard").assertDoesNotExist()
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        assertEquals(-25000L, saved)
    }

    @Test fun negativeAdjustmentKeepsItsSign() {
        var saved: TransactionEntity? = null
        val transaction = TransactionEntity(2, TransactionType.ADJUSTMENT, -10000, 1, occurredAt = occurred)
        compose.setContent { MyBalanceTheme {
            TransactionEditorSheet(listOf(account), listOf(category), emptyMap(), transaction, null, {}, { saved = it }, null)
        } }
        compose.onNodeWithTag("moneyAmount").performClick().performTextReplacement("50+25")
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        assertEquals(-7500L, saved?.amountMinor)
    }

    private fun screenshot(name: String, dialog: android.app.Dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()) {
        val file = File("build/reports/ui/$name.png")
        requireNotNull(file.parentFile).mkdirs()
        compose.runOnIdle {
            val view = requireNotNull(dialog.window).decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
