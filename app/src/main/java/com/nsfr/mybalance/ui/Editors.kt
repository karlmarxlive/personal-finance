package com.nsfr.mybalance.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.AccountType
import com.nsfr.mybalance.data.BudgetEntity
import com.nsfr.mybalance.data.CarryoverMode
import com.nsfr.mybalance.data.CategoryEntity
import com.nsfr.mybalance.data.CategoryType
import com.nsfr.mybalance.data.ReminderEntity
import com.nsfr.mybalance.data.ReminderFrequency
import com.nsfr.mybalance.data.ReminderType
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.TransactionType
import com.nsfr.mybalance.domain.FinanceMath
import com.nsfr.mybalance.io.CsvFilter
import com.nsfr.mybalance.ui.format.AmountVisualTransformation
import com.nsfr.mybalance.ui.format.amountInput
import com.nsfr.mybalance.ui.format.normalizeAmountInput
import com.nsfr.mybalance.ui.format.parseAmountToMinor
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun AccountEditorDialog(
    account: AccountEntity?,
    currentBalanceMinor: Long,
    onDismiss: () -> Unit,
    onCreate: (String, AccountType, Long, Boolean) -> Unit,
    onUpdate: (AccountEntity, Long) -> Unit,
) {
    var name by rememberSaveable(account?.id) { mutableStateOf(account?.name.orEmpty()) }
    var type by rememberSaveable(account?.id) { mutableStateOf(account?.type ?: AccountType.CARD) }
    val balance = rememberMoneyInputState(account?.id, amountInput(if (account == null) 0 else currentBalanceMinor))
    var primary by rememberSaveable(account?.id) { mutableStateOf(account?.isPrimary ?: false) }
    var archived by rememberSaveable(account?.id) { mutableStateOf(account?.isArchived ?: false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    MoneyEditorSheet(balance, onDismiss) {
        Column(Modifier.fillMaxSize()) {
            Text(if (account == null) "Новый счёт" else "Изменить счёт",
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
            MoneyAmountField(balance, if (account == null) "Начальный баланс" else "Текущий баланс", Modifier.padding(horizontal = 16.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccountType.entries.forEach { value ->
                        FilterChip(selected = type == value, onClick = { type = value }, label = { Text(value.title()) },
                            leadingIcon = { Icon(accountIcon(value), contentDescription = null) })
                    }
                }
                ToggleRow("Основной счёт", primary) { primary = it }
                if (account != null) ToggleRow("Скрыть счёт", archived) { archived = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    TextButton(onClick = {
                        runCatching {
                            require(name.isNotBlank()) { "Введите название счёта" }
                            val parsed = balance.result(requirePositive = false)
                            if (account == null) onCreate(name, type, parsed, primary)
                            else onUpdate(account.copy(name = name.trim(), type = type, iconKey = type.name.lowercase(), isPrimary = primary, isArchived = archived), parsed)
                            onDismiss()
                        }.onFailure { error = it.message }
                    }) { Text("Сохранить") }
                }
            }
            MoneyKeyboard(balance)
        }
    }
}

@Composable
fun CategoryEditorDialog(
    category: CategoryEntity?,
    onDismiss: () -> Unit,
    onSave: (CategoryEntity) -> Unit,
) {
    var name by remember(category?.id) { mutableStateOf(category?.name.orEmpty()) }
    var type by remember(category?.id) { mutableStateOf(category?.type ?: CategoryType.EXPENSE) }
    var icon by remember(category?.id) { mutableStateOf(category?.iconKey ?: "other") }
    var color by remember(category?.id) { mutableStateOf(category?.colorArgb ?: 0xFFFFC107) }
    var archived by remember(category?.id) { mutableStateOf(category?.isArchived ?: false) }
    var error by remember { mutableStateOf<String?>(null) }
    val icons = listOf("groceries", "restaurant", "transport", "home", "health", "shopping", "subscriptions", "sport", "education", "travel", "gift", "other")
    val colors = listOf(0xFFFFC107, 0xFFFF7043, 0xFF42A5F5, 0xFFAB47BC, 0xFF26C6DA, 0xFFEF5350, 0xFFEC407A, 0xFF66BB6A)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (category == null) "Новая категория" else "Изменить категорию") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CategoryType.entries.forEach { value ->
                        FilterChip(value == type, { type = value }, label = { Text(value.title()) })
                    }
                }
                Text("Иконка", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    icons.forEach { key ->
                        FilterChip(
                            selected = icon == key,
                            onClick = { icon = key },
                            label = { Icon(categoryIcon(key), contentDescription = key) },
                        )
                    }
                }
                Text("Цвет", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    colors.forEach { value ->
                        FilterChip(
                            selected = color == value,
                            onClick = { color = value },
                            label = { Text("●", color = Color(value)) },
                        )
                    }
                }
                if (category != null) ToggleRow("Скрыть категорию", archived) { archived = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching {
                    require(name.isNotBlank()) { "Введите название категории" }
                    onSave((category ?: CategoryEntity(name = name, type = type, iconKey = icon, colorArgb = color)).copy(name = name.trim(), type = type, iconKey = icon, colorArgb = color, isArchived = archived))
                    onDismiss()
                }.onFailure { error = it.message }
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
fun BudgetEditorDialog(
    category: CategoryEntity,
    budget: BudgetEntity?,
    onDismiss: () -> Unit,
    onSave: (Long, CarryoverMode) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var amount by remember(category.id) { mutableStateOf(budget?.monthlyLimitMinor?.let(::amountInput).orEmpty()) }
    var carry by remember(category.id) { mutableStateOf(budget?.carryoverMode == CarryoverMode.CARRY) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(category.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    amount,
                    { amount = normalizeAmountInput(it) },
                    label = { Text("Лимит на месяц") },
                    suffix = { Text("₽") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    visualTransformation = AmountVisualTransformation,
                )
                ToggleRow("Переносить остаток", carry) { carry = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching {
                    onSave(parseAmountToMinor(amount), if (carry) CarryoverMode.CARRY else CarryoverMode.RESET)
                    onDismiss()
                }.onFailure { error = it.message }
            }) { Text("Сохранить") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = { onDelete(); onDismiss() }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        },
    )
}

@Composable
fun TransactionEditorSheet(
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    categoryUsage: Map<Long, Int>,
    transaction: TransactionEntity?,
    prefill: TransactionPrefill?,
    onDismiss: () -> Unit,
    onSave: (TransactionEntity) -> Unit,
    onDelete: ((TransactionEntity) -> Unit)?,
) {
    val activeAccounts = accounts.filterNot { it.isArchived }
    val defaultAccount = activeAccounts.firstOrNull { it.isPrimary } ?: activeAccounts.firstOrNull()
    val initialType = when {
        transaction?.type == TransactionType.ADJUSTMENT -> TransactionType.ADJUSTMENT
        transaction != null -> transaction.type
        prefill != null -> prefill.type
        else -> TransactionType.EXPENSE
    }
    var type by rememberSaveable(transaction?.id, prefill) { mutableStateOf(initialType) }
    val amount = rememberMoneyInputState(transaction?.id to prefill,
        when {
            transaction != null -> java.math.BigDecimal.valueOf(transaction.amountMinor, 2).abs().stripTrailingZeros().toPlainString()
            prefill != null -> amountInput(prefill.amountMinor)
            else -> ""
        })
    var sourceId by rememberSaveable(transaction?.id, prefill) { mutableStateOf(transaction?.sourceAccountId ?: prefill?.accountId ?: defaultAccount?.id) }
    var targetId by rememberSaveable(transaction?.id) { mutableStateOf(transaction?.targetAccountId ?: activeAccounts.firstOrNull { it.id != sourceId }?.id) }
    var categoryId by rememberSaveable(transaction?.id, prefill) { mutableStateOf(transaction?.categoryId ?: prefill?.categoryId) }
    var note by rememberSaveable(transaction?.id) { mutableStateOf(transaction?.note.orEmpty()) }
    val initialDateTime = transaction?.occurredAt?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() } ?: LocalDateTime.now()
    var date by rememberSaveable(transaction?.id) { mutableStateOf(initialDateTime.toLocalDate().toString()) }
    var time by rememberSaveable(transaction?.id) { mutableStateOf(initialDateTime.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))) }
    var details by rememberSaveable(transaction?.id) { mutableStateOf(transaction != null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }


    LaunchedEffect(type, categories) {
        if (type == TransactionType.TRANSFER || type == TransactionType.ADJUSTMENT) categoryId = null
        if (type != TransactionType.TRANSFER) targetId = null
        if (categories.isNotEmpty() && (type == TransactionType.EXPENSE || type == TransactionType.INCOME)) {
            val expected = if (type == TransactionType.EXPENSE) CategoryType.EXPENSE else CategoryType.INCOME
            if (categories.none { it.id == categoryId && it.type == expected }) categoryId = categories.firstOrNull { !it.isArchived && it.type == expected }?.id
        }
    }

    MoneyEditorSheet(amount, onDismiss) {
        Column(Modifier.fillMaxSize()) {
            Text(if (transaction == null) "Новая операция" else "Изменить операцию",
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
            MoneyAmountField(amount, "Сумма", Modifier.padding(horizontal = 16.dp))
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (type != TransactionType.ADJUSTMENT) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER).forEach { value ->
                            FilterChip(type == value, { type = value }, label = { Text(value.title()) })
                        }
                    }
                } else {
                    AssistChip(onClick = {}, label = { Text("Корректировка счёта") })
                }
                ChoiceField("Счёт", activeAccounts, sourceId, { it.id }, { it.name }) { sourceId = it }
                if (type == TransactionType.TRANSFER) {
                    ChoiceField("Куда", activeAccounts.filter { it.id != sourceId }, targetId, { it.id }, { it.name }) { targetId = it }
                } else if (type != TransactionType.ADJUSTMENT) {
                    val expected = if (type == TransactionType.EXPENSE) CategoryType.EXPENSE else CategoryType.INCOME
                    val available = categoriesByUsage(categories, categoryUsage, expected)
                    Text("Категория", style = MaterialTheme.typography.labelMedium)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        available.chunked(3).forEach { rowCategories ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                rowCategories.forEach { category ->
                                    FilterChip(
                                        selected = categoryId == category.id,
                                        onClick = { categoryId = category.id },
                                        modifier = Modifier.height(64.dp).weight(1f),
                                        label = {
                                            Text(
                                                category.name,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        leadingIcon = { Icon(categoryIcon(category.iconKey), null, tint = Color(category.colorArgb)) },
                                    )
                                }
                                repeat(3 - rowCategories.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = { details = !details }) { Text(if (details) "Скрыть детали" else "Добавить дату и заметку") }
                if (details) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val formattedDate = LocalDate.parse(date).format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                        Box(Modifier.weight(1f)) {
                            OutlinedTextField(
                                value = formattedDate,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Дата") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                            )
                            Box(Modifier.matchParentSize().testTag("operationDate")
                                .semantics { contentDescription = "Дата: $formattedDate" }
                                .clickable(role = Role.Button) { amount.hideKeyboard(); showDatePicker = true })
                        }
                        OutlinedTextField(time, { time = it }, Modifier.weight(0.7f), label = { Text("Время") }, placeholder = { Text("ЧЧ:ММ") }, singleLine = true)
                    }
                    OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Заметка") }, maxLines = 3)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    if (transaction != null && onDelete != null) {
                        OutlinedButton(onClick = { onDelete(transaction); onDismiss() }) {
                            Icon(Icons.Rounded.Delete, null)
                            Text("Удалить")
                        }
                    }
                    OutlinedButton(onClick = onDismiss) { Text("Отмена") }
                    androidx.compose.material3.Button(onClick = {
                        runCatching {
                            val parsed = amount.result(requirePositive = true)
                            val occurred = LocalDateTime.of(LocalDate.parse(date), LocalTime.parse(time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                            val signedAmount = if (type == TransactionType.ADJUSTMENT && (transaction?.amountMinor ?: 0L) < 0) -parsed else parsed
                            val saved = (transaction ?: TransactionEntity(type = type, amountMinor = signedAmount, sourceAccountId = requireNotNull(sourceId), occurredAt = occurred)).copy(
                                    type = type,
                                    amountMinor = signedAmount,
                                    sourceAccountId = requireNotNull(sourceId),
                                    targetAccountId = if (type == TransactionType.TRANSFER) targetId else null,
                                    categoryId = if (type == TransactionType.EXPENSE || type == TransactionType.INCOME) categoryId else null,
                                    occurredAt = occurred,
                                    note = note.trim(),
                                )
                            FinanceMath.validateTransaction(saved)
                            onSave(saved)
                            onDismiss()
                        }.onFailure { error = it.message ?: "Проверьте заполненные поля" }
                    }) { Text("Сохранить") }
                }
            }
            MoneyKeyboard(amount, requirePositive = true)
        }
    }
    if (showDatePicker) {
        OperationDatePicker(LocalDate.parse(date), onSelect = {
            date = it.toString()
            showDatePicker = false
        }, onDismiss = { showDatePicker = false })
    }
}

data class TransactionPrefill(
    val type: TransactionType,
    val amountMinor: Long,
    val accountId: Long,
    val categoryId: Long,
)

@Composable
fun ExportDialog(
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onSave: (CsvFilter) -> Unit,
    onShare: (CsvFilter) -> Unit,
    initialFrom: LocalDate = LocalDate.now().withDayOfMonth(1),
    initialTo: LocalDate = LocalDate.now(),
) {
    var filtered by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf(initialFrom) }
    var to by remember { mutableStateOf(initialTo) }
    var pickingBound by remember { mutableStateOf<ExportDateBound?>(null) }
    var accountId by remember { mutableStateOf<Long?>(null) }
    var categoryId by remember { mutableStateOf<Long?>(null) }
    var type by remember { mutableStateOf<TransactionType?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Производное от дат: сбрасывается автоматически, как только даты становятся корректными.
    val rangeError = if (filtered) exportRangeError(from, to) else null

    fun filter(): CsvFilter {
        if (!filtered) return CsvFilter()
        rangeError?.let { throw IllegalArgumentException(it) }
        val zone = ZoneId.systemDefault()
        return CsvFilter(
            fromInclusive = from.atStartOfDay(zone).toInstant().toEpochMilli(),
            toExclusive = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            accountId = accountId,
            categoryId = categoryId,
            type = type,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Экспорт CSV") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ToggleRow("Использовать фильтры", filtered) { filtered = it }
                if (filtered) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CalendarDateField("С даты", from, Modifier.weight(1f), "exportFrom") { pickingBound = ExportDateBound.FROM }
                        CalendarDateField("По дату", to, Modifier.weight(1f), "exportTo") { pickingBound = ExportDateBound.TO }
                    }
                    rangeError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("exportRangeError")) }
                    NullableChoiceField("Счёт", accounts.filterNot { it.isArchived }, accountId, { it.id }, { it.name }) { accountId = it }
                    NullableChoiceField("Категория", categories.filterNot { it.isArchived }, categoryId, { it.id }, { it.name }) { categoryId = it }
                    NullableChoiceField("Тип", TransactionType.entries, type, { it }, { it.title() }) { type = it }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Row {
                TextButton(enabled = rangeError == null, onClick = { runCatching { onShare(filter()); onDismiss() }.onFailure { error = it.message } }) { Text("Отправить") }
                TextButton(enabled = rangeError == null, onClick = { runCatching { onSave(filter()); onDismiss() }.onFailure { error = it.message } }) { Text("Сохранить") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )

    pickingBound?.let { bound ->
        val label = if (bound == ExportDateBound.FROM) "С даты" else "По дату"
        OperationDatePicker(
            date = if (bound == ExportDateBound.FROM) from else to,
            onSelect = { picked ->
                if (bound == ExportDateBound.FROM) from = picked else to = picked
                error = null
                pickingBound = null
            },
            onDismiss = { pickingBound = null },
            title = label,
        )
    }
}

private enum class ExportDateBound { FROM, TO }

/** Период CSV: «С» не может быть позже «По». Возвращает текст ошибки или null. */
internal fun exportRangeError(from: LocalDate, to: LocalDate): String? =
    if (from.isAfter(to)) "Дата «С» не может быть позже даты «По»" else null

/**
 * Поле даты для периода CSV: открывает тот же календарь, что и дата операции.
 * Кнопка, а не read-only TextField: так же, как выбор счёта/категории в этом диалоге.
 */
@Composable
private fun CalendarDateField(
    label: String,
    date: LocalDate,
    modifier: Modifier,
    testTag: String,
    onClick: () -> Unit,
) {
    val formatted = date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
    OutlinedButton(onClick = onClick, modifier = modifier.testTag(testTag)) {
        Text("$label: $formatted", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun PasswordDialog(
    title: String,
    confirmPassword: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (CharArray) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(password, { password = it }, label = { Text("Пароль") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                if (confirmPassword) OutlinedTextField(confirmation, { confirmation = it }, label = { Text("Повторите пароль") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (password.length < 8) error = "Используйте не меньше восьми символов"
                else if (confirmPassword && password != confirmation) error = "Пароли не совпадают"
                else { onConfirm(password.toCharArray()); onDismiss() }
            }) { Text("Продолжить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
fun ReminderEditorDialog(
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    reminder: ReminderEntity?,
    onDismiss: () -> Unit,
    onSave: (ReminderEntity) -> Unit,
) {
    val activeAccounts = accounts.filterNot { it.isArchived }
    var title by remember(reminder?.id) { mutableStateOf(reminder?.title.orEmpty()) }
    var type by remember(reminder?.id) { mutableStateOf(reminder?.type ?: ReminderType.EXPENSE) }
    var amount by remember(reminder?.id) { mutableStateOf(reminder?.amountMinor?.let(::amountInput).orEmpty()) }
    var accountId by remember(reminder?.id) { mutableStateOf(reminder?.accountId ?: activeAccounts.firstOrNull { it.isPrimary }?.id ?: activeAccounts.firstOrNull()?.id) }
    var categoryId by remember(reminder?.id, type) { mutableStateOf(reminder?.categoryId ?: categories.firstOrNull { !it.isArchived && it.type.name == type.name }?.id) }
    var frequency by remember(reminder?.id) { mutableStateOf(reminder?.frequency ?: ReminderFrequency.MONTHLY) }
    var time by remember(reminder?.id) { mutableStateOf(String.format(Locale.ROOT, "%02d:%02d", reminder?.hour ?: 9, reminder?.minute ?: 0)) }
    var day by remember(reminder?.id) { mutableStateOf((reminder?.dayOfMonth ?: reminder?.dayOfWeek ?: 1).toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    val availableCategories = categories.filter { !it.isArchived && it.type.name == type.name }

    LaunchedEffect(type) {
        if (availableCategories.none { it.id == categoryId }) categoryId = availableCategories.firstOrNull()?.id
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (reminder == null) "Новое напоминание" else "Изменить напоминание") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Название") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReminderType.entries.forEach { value -> FilterChip(type == value, { type = value }, label = { Text(value.title()) }) }
                }
                OutlinedTextField(
                    amount,
                    { amount = normalizeAmountInput(it) },
                    label = { Text("Сумма") },
                    suffix = { Text("₽") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    visualTransformation = AmountVisualTransformation,
                )
                ChoiceField("Счёт", activeAccounts, accountId, { it.id }, { it.name }) { accountId = it }
                ChoiceField("Категория", availableCategories, categoryId, { it.id }, { it.name }) { categoryId = it }
                ChoiceField("Повторение", ReminderFrequency.entries, frequency, { it }, { it.title() }) { frequency = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(time, { time = it }, Modifier.weight(1f), label = { Text("Время") })
                    if (frequency != ReminderFrequency.DAILY) OutlinedTextField(day, { day = it }, Modifier.weight(1f), label = { Text(if (frequency == ReminderFrequency.WEEKLY) "День 1–7" else "День 1–28") })
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching {
                    val parsedTime = LocalTime.parse(time)
                    val parsedDay = day.toIntOrNull() ?: 1
                    require(title.isNotBlank()) { "Введите название" }
                    onSave(
                        (reminder ?: ReminderEntity(title = title, type = type, amountMinor = 0, accountId = 0, categoryId = 0, frequency = frequency, hour = 9, minute = 0)).copy(
                            title = title.trim(), type = type, amountMinor = parseAmountToMinor(amount), accountId = requireNotNull(accountId), categoryId = requireNotNull(categoryId),
                            frequency = frequency, hour = parsedTime.hour, minute = parsedTime.minute,
                            dayOfWeek = if (frequency == ReminderFrequency.WEEKLY) parsedDay.coerceIn(1, 7) else null,
                            dayOfMonth = if (frequency == ReminderFrequency.MONTHLY) parsedDay.coerceIn(1, 28) else null,
                        ),
                    )
                    onDismiss()
                }.onFailure { error = it.message }
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Switch(checked, onChange)
    }
}

@Composable
fun <T, K> ChoiceField(label: String, items: List<T>, selected: K?, key: (T) -> K, title: (T) -> String, onSelect: (K) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedTitle = items.firstOrNull { key(it) == selected }?.let(title) ?: "Не выбрано"
    Column {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("$label: $selectedTitle") }
        DropdownMenu(expanded, { expanded = false }) {
            items.forEach { item -> DropdownMenuItem(text = { Text(title(item)) }, onClick = { onSelect(key(item)); expanded = false }) }
        }
    }
}

@Composable
private fun <T, K> NullableChoiceField(label: String, items: List<T>, selected: K?, key: (T) -> K, title: (T) -> String, onSelect: (K?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedTitle = items.firstOrNull { key(it) == selected }?.let(title) ?: "Все"
    Column {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("$label: $selectedTitle") }
        DropdownMenu(expanded, { expanded = false }) {
            DropdownMenuItem(text = { Text("Все") }, onClick = { onSelect(null); expanded = false })
            items.forEach { item -> DropdownMenuItem(text = { Text(title(item)) }, onClick = { onSelect(key(item)); expanded = false }) }
        }
    }
}

private fun AccountType.title() = when (this) { AccountType.CASH -> "Наличные"; AccountType.CARD -> "Карта"; AccountType.SAVINGS -> "Накопления" }
private fun CategoryType.title() = if (this == CategoryType.EXPENSE) "Расход" else "Доход"
fun TransactionType.title() = when (this) { TransactionType.EXPENSE -> "Расход"; TransactionType.INCOME -> "Доход"; TransactionType.TRANSFER -> "Перевод"; TransactionType.ADJUSTMENT -> "Корректировка" }
private fun ReminderType.title() = if (this == ReminderType.EXPENSE) "Расход" else "Доход"
private fun ReminderFrequency.title() = when (this) { ReminderFrequency.DAILY -> "Каждый день"; ReminderFrequency.WEEKLY -> "Каждую неделю"; ReminderFrequency.MONTHLY -> "Каждый месяц" }

internal fun categoriesByUsage(
    categories: List<CategoryEntity>,
    categoryUsage: Map<Long, Int>,
    type: CategoryType,
): List<CategoryEntity> = categories
    .withIndex()
    .filter { !it.value.isArchived && it.value.type == type }
    .sortedWith(
        compareByDescending<IndexedValue<CategoryEntity>> { categoryUsage[it.value.id] ?: 0 }
            .thenBy { it.index },
    )
    .map { it.value }
