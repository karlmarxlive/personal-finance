package com.nsfr.mybalance.ui

import androidx.compose.material3.Surface
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.nsfr.mybalance.io.CsvFilter
import com.nsfr.mybalance.ui.theme.MyBalanceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ExportDialogUiTest {
    @get:Rule val compose = createComposeRule()
    private val zone = ZoneId.systemDefault()
    private val rangeMessage = "Дата «С» не может быть позже даты «По»"

    private fun startOfDay(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun showWithFilters(onSave: (CsvFilter) -> Unit) {
        compose.setContent { MyBalanceTheme { Surface {
            ExportDialog(
                accounts = emptyList(),
                categories = emptyList(),
                onDismiss = {},
                onSave = onSave,
                onShare = {},
                initialFrom = LocalDate.of(2026, 9, 1),
                initialTo = LocalDate.of(2026, 9, 10),
            )
        } } }
        compose.onNodeWithText("Использовать фильтры").performClick()
    }

    @Test fun calendarOpensForBothBoundsAndSavesChosenRange() {
        var saved: CsvFilter? = null
        showWithFilters { saved = it }

        compose.onNodeWithTag("exportFrom").performClick()
        compose.onNodeWithTag("day_2026-09-05").performClick()
        compose.onNodeWithTag("exportTo").performClick()
        compose.onNodeWithTag("day_2026-09-12").performClick()
        compose.onNodeWithText("Сохранить").performClick()

        assertEquals(
            CsvFilter(
                fromInclusive = startOfDay(LocalDate.of(2026, 9, 5)),
                toExclusive = startOfDay(LocalDate.of(2026, 9, 13)),
            ),
            saved,
        )
    }

    @Test fun rangeErrorBlocksSaveAndClearsWhenDatesBecomeValid() {
        var saved: CsvFilter? = null
        showWithFilters { saved = it }

        compose.onNodeWithTag("exportFrom").performClick()
        compose.onNodeWithTag("day_2026-09-20").performClick()
        compose.onNodeWithText(rangeMessage).assertExists()
        compose.onNodeWithText("Сохранить").assertIsNotEnabled()
        compose.onNodeWithText("Отправить").assertIsNotEnabled()

        compose.onNodeWithTag("exportFrom").performClick()
        compose.onNodeWithTag("day_2026-09-05").performClick()
        compose.onNodeWithText(rangeMessage).assertDoesNotExist()
        compose.onNodeWithText("Сохранить").assertIsEnabled().performClick()

        assertEquals(startOfDay(LocalDate.of(2026, 9, 5)), saved?.fromInclusive)
    }

    @Test fun sameDayRangeIsAllowed() {
        var saved: CsvFilter? = null
        showWithFilters { saved = it }

        compose.onNodeWithTag("exportTo").performClick()
        compose.onNodeWithTag("day_2026-09-01").performClick()
        compose.onNodeWithText(rangeMessage).assertDoesNotExist()
        compose.onNodeWithText("Сохранить").performClick()

        assertEquals(startOfDay(LocalDate.of(2026, 9, 1)), saved?.fromInclusive)
        assertEquals(startOfDay(LocalDate.of(2026, 9, 2)), saved?.toExclusive)
    }

    @Test fun operationDatePickerKeepsDefaultTitle() {
        compose.setContent { MyBalanceTheme { OperationDatePicker(LocalDate.of(2026, 9, 12), {}, {}) } }
        compose.onNodeWithText("Дата операции").assertExists()
    }
}
