package com.nsfr.mybalance.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Календарь выбора одной даты (без времени). Используется для даты операции и для периода CSV.
 * LocalDate throughout: selecting a day must not shift it through UTC.
 */
@Composable
internal fun OperationDatePicker(
    date: LocalDate,
    onSelect: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Дата операции",
) {
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(date).toString()) }
    var choosingYear by rememberSaveable { mutableStateOf(false) }
    val month = YearMonth.parse(monthText)
    val locale = Locale.forLanguageTag("ru-RU")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(onClick = { monthText = month.minusMonths(1).toString() }, enabled = month > YearMonth.of(1, 1)) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Предыдущий месяц")
                    }
                    TextButton(onClick = { choosingYear = !choosingYear }, modifier = Modifier.testTag("calendarYear")) {
                        Text(month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)))
                    }
                    IconButton(onClick = { monthText = month.plusMonths(1).toString() }, enabled = month < YearMonth.of(9999, 12)) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Следующий месяц")
                    }
                }
                if (choosingYear) {
                    LazyColumn(Modifier.height(288.dp), state = rememberLazyListState((month.year - 3).coerceAtLeast(0))) {
                        items((1..9999).toList()) { year ->
                            TextButton(onClick = { monthText = month.withYear(year).toString(); choosingYear = false },
                                modifier = Modifier.fillMaxWidth().testTag("year_$year")) { Text(year.toString()) }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEach {
                            Box(Modifier.weight(1f).height(32.dp), contentAlignment = Alignment.Center) { Text(it) }
                        }
                    }
                    val offset = month.atDay(1).dayOfWeek.value - 1
                    repeat(6) { week ->
                        Row(Modifier.fillMaxWidth()) {
                            repeat(7) { weekday ->
                                val day = week * 7 + weekday - offset + 1
                                Box(Modifier.weight(1f).height(42.dp), contentAlignment = Alignment.Center) {
                                    if (day in 1..month.lengthOfMonth()) {
                                        val candidate = month.atDay(day)
                                        TextButton(
                                            onClick = { onSelect(candidate) },
                                            modifier = Modifier.fillMaxSize().testTag("day_$candidate").semantics {
                                                selected = candidate == date
                                                contentDescription = candidate.format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale))
                                            },
                                            contentPadding = PaddingValues(0.dp),
                                            colors = ButtonDefaults.textButtonColors(
                                                containerColor = if (candidate == date) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                            ),
                                        ) { Text(day.toString()) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
