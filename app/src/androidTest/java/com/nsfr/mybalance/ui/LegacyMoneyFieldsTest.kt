package com.nsfr.mybalance.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nsfr.mybalance.data.CategoryEntity
import com.nsfr.mybalance.data.CategoryType
import com.nsfr.mybalance.ui.theme.MyBalanceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run on a device: Robolectric does not reach layout idle for this existing AlertDialog. */
@RunWith(AndroidJUnit4::class)
class LegacyMoneyFieldsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun budgetKeepsNormalAmountField() {
        var saved: Long? = null
        val category = CategoryEntity(1, "Budget", CategoryType.EXPENSE, "groceries", 0xFFFFC107)
        compose.setContent { MyBalanceTheme {
            BudgetEditorDialog(category, null, {}, { amount, _ -> saved = amount }, null)
        } }
        compose.onNode(hasSetTextAction()).performTextReplacement("123,45")
        compose.onNodeWithTag("moneyKeyboard").assertDoesNotExist()
        compose.onNodeWithText("\u0421\u043e\u0445\u0440\u0430\u043d\u0438\u0442\u044c").performClick()
        assertEquals(12345L, saved)
    }
}
