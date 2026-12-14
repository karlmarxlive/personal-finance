package com.nsfr.mybalance.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCard
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.BudgetStatus
import com.nsfr.mybalance.data.BudgetTotals
import com.nsfr.mybalance.data.CategoryEntity
import com.nsfr.mybalance.data.CategoryType
import com.nsfr.mybalance.data.ReminderEntity
import com.nsfr.mybalance.data.ReminderType
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.TransactionType
import com.nsfr.mybalance.domain.FinanceMath
import com.nsfr.mybalance.io.CsvFilter
import com.nsfr.mybalance.ui.format.formatRubles
import com.nsfr.mybalance.ui.theme.ExpenseRed
import com.nsfr.mybalance.ui.theme.IncomeGreen
import com.nsfr.mybalance.ui.theme.SurfaceRaised
import com.nsfr.mybalance.ui.theme.Yellow
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class QuickAddRequest(val reminderId: Long? = null)

private enum class MainTab(val label: String, val icon: ImageVector) {
    FEED("Лента", Icons.AutoMirrored.Rounded.ViewList),
    BUDGETS("Бюджеты", Icons.Rounded.PieChart),
    ACCOUNTS("Счета", Icons.Rounded.AccountBalanceWallet),
    MORE("Ещё", Icons.Rounded.MoreHoriz),
}

private enum class PasswordMode { CREATE_BACKUP, RESTORE_BACKUP }

@Composable
fun MyBalanceApp(
    state: FinanceUiState,
    viewModel: FinanceViewModel,
    quickAddRequest: QuickAddRequest?,
    onQuickAddConsumed: () -> Unit,
    onSaveCsv: (CsvFilter) -> Unit,
    onShareCsv: (CsvFilter) -> Unit,
    onCreateBackup: (CharArray) -> Unit,
    onChooseBackup: () -> Unit,
    restoreBytes: ByteArray?,
    onRestore: (CharArray, (Result<Unit>) -> Unit) -> Unit,
    onRestoreDismiss: () -> Unit,
    onRequestTile: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onConnectDrive: () -> Unit,
    onSwitchDriveAccount: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(MainTab.FEED) }
    var transactionSheet by rememberSaveable { mutableStateOf(false) }
    var editingTransaction by rememberSaveable(stateSaver = EditingTransactionSaver) { mutableStateOf<TransactionEntity?>(null) }
    var transactionPrefill by rememberSaveable(stateSaver = TransactionPrefillSaver) { mutableStateOf<TransactionPrefill?>(null) }
    var showAccountEditor by rememberSaveable { mutableStateOf(false) }
    var editingAccount by rememberSaveable(stateSaver = EditingAccountSaver) { mutableStateOf<AccountEntity?>(null) }
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var showCategoryEditor by remember { mutableStateOf(false) }
    var editingBudgetCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var budgetFeedCategoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    val budgetFeedCategory = budgetFeedCategoryId?.let { id -> state.categories.firstOrNull { it.id == id } }
    BackHandler(enabled = budgetFeedCategory != null) { budgetFeedCategoryId = null }
    var editingReminder by remember { mutableStateOf<ReminderEntity?>(null) }
    var showReminderEditor by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var passwordMode by remember { mutableStateOf<PasswordMode?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    var restoreError by remember { mutableStateOf<String?>(null) }
    var tileOfferVisible by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.accounts.size, state.settings.tilePrompted) {
        if (state.accounts.isNotEmpty() && !state.settings.tilePrompted) tileOfferVisible = true
    }
    LaunchedEffect(quickAddRequest, state.reminders, state.accounts.size) {
        if (quickAddRequest != null && state.accounts.isNotEmpty()) {
            val reminder = quickAddRequest.reminderId?.let { id -> state.reminders.firstOrNull { it.id == id } }
            transactionPrefill = reminder?.let {
                TransactionPrefill(
                    type = if (it.type == ReminderType.EXPENSE) TransactionType.EXPENSE else TransactionType.INCOME,
                    amountMinor = it.amountMinor,
                    accountId = it.accountId,
                    categoryId = it.categoryId,
                )
            }
            editingTransaction = null
            transactionSheet = true
            onQuickAddConsumed()
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }
    LaunchedEffect(restoreBytes) {
        if (restoreBytes != null) confirmRestore = true
    }

    Scaffold(
        topBar = {
            budgetFeedCategory?.let { category ->
                BudgetFeedTopBar(title = category.name, onBack = { budgetFeedCategoryId = null })
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (!transactionSheet && budgetFeedCategory == null) {
                NavigationBar {
                    MainTab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (state.accounts.any { !it.isArchived }) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingTransaction = null
                        transactionPrefill = null
                        transactionSheet = true
                    },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Операция") },
                )
            }
        },
    ) { padding ->
        when (tab) {
            MainTab.FEED -> FeedScreen(
                state,
                Modifier.padding(padding),
                viewModel::selectMonth,
                onTransaction = { editingTransaction = it; transactionPrefill = null; transactionSheet = true },
            )
            MainTab.BUDGETS -> if (budgetFeedCategory != null) {
                BudgetCategoryFeed(
                    category = budgetFeedCategory,
                    state = state,
                    modifier = Modifier.padding(padding),
                    onMonth = viewModel::selectMonth,
                    onTransaction = { editingTransaction = it; transactionPrefill = null; transactionSheet = true },
                )
            } else {
                BudgetsScreen(
                    state,
                    Modifier.padding(padding),
                    viewModel::selectMonth,
                    onOpenCategory = { budgetFeedCategoryId = it.id },
                    onEditLimit = { editingBudgetCategory = it },
                )
            }
            MainTab.ACCOUNTS -> AccountsScreen(
                state,
                Modifier.padding(padding),
                onAdd = { editingAccount = null; showAccountEditor = true },
                onEdit = { editingAccount = it; showAccountEditor = true },
            )
            MainTab.MORE -> MoreScreen(
                state,
                Modifier.padding(padding),
                onExport = { showExport = true },
                onBackup = { passwordMode = PasswordMode.CREATE_BACKUP },
                onRestore = onChooseBackup,
                onRequestTile = { onRequestTile(); viewModel.setTilePrompted() },
                onAddCategory = { editingCategory = null; showCategoryEditor = true },
                onEditCategory = { editingCategory = it; showCategoryEditor = true },
                onAddReminder = { onRequestNotificationPermission(); editingReminder = null; showReminderEditor = true },
                onEditReminder = { editingReminder = it; showReminderEditor = true },
                onDeleteReminder = viewModel::deleteReminder,
                onConnectDrive = onConnectDrive,
                onSwitchDriveAccount = onSwitchDriveAccount,
                onDisconnectDrive = viewModel::disconnectDrive,
                onAutoDriveChange = viewModel::setAutoDriveExport,
                onExportDriveNow = viewModel::exportDriveNow,
            )
        }
    }

    if (transactionSheet) {
        TransactionEditorSheet(
            accounts = state.accounts,
            categories = state.categories,
            categoryUsage = state.transactions
                .mapNotNull { it.categoryId }
                .groupingBy { it }
                .eachCount(),
            transaction = editingTransaction,
            prefill = transactionPrefill,
            onDismiss = { transactionSheet = false },
            onSave = { viewModel.saveTransaction(it) },
            onDelete = { viewModel.deleteTransaction(it) },
        )
    }
    if (showAccountEditor) {
        val account = editingAccount
        val currentBalance = account?.let { FinanceMath.balance(it, state.transactions) } ?: 0L
        AccountEditorDialog(
            account = account,
            currentBalanceMinor = currentBalance,
            onDismiss = { showAccountEditor = false },
            onCreate = { name, type, balance, primary -> viewModel.createAccount(name, type, balance, primary) },
            onUpdate = { account, balance -> viewModel.updateAccount(account, balance) },
        )
    }
    if (showCategoryEditor) {
        CategoryEditorDialog(
            category = editingCategory,
            onDismiss = { showCategoryEditor = false },
            onSave = { viewModel.saveCategory(it) },
        )
    }
    editingBudgetCategory?.let { category ->
        val budget = state.budgets.firstOrNull { it.categoryId == category.id }
        BudgetEditorDialog(
            category = category,
            budget = budget,
            onDismiss = { editingBudgetCategory = null },
            onSave = { amount, mode -> viewModel.saveBudget(category.id, amount, mode) },
            onDelete = budget?.let { { viewModel.deleteBudget(category.id) } },
        )
    }
    if (showReminderEditor) {
        ReminderEditorDialog(
            accounts = state.accounts,
            categories = state.categories,
            reminder = editingReminder,
            onDismiss = { showReminderEditor = false },
            onSave = { viewModel.saveReminder(it) },
        )
    }
    if (showExport) {
        ExportDialog(
            accounts = state.accounts,
            categories = state.categories,
            onDismiss = { showExport = false },
            onSave = onSaveCsv,
            onShare = onShareCsv,
        )
    }
    when (passwordMode) {
        PasswordMode.CREATE_BACKUP -> PasswordDialog(
            title = "Защитить резервную копию",
            confirmPassword = true,
            onDismiss = { passwordMode = null },
            onConfirm = onCreateBackup,
        )
        PasswordMode.RESTORE_BACKUP -> PasswordDialog(
            title = "Пароль резервной копии",
            confirmPassword = false,
            onDismiss = { passwordMode = null },
            onConfirm = { password ->
                onRestore(password) { result -> restoreError = result.exceptionOrNull()?.message }
            },
        )
        null -> Unit
    }
    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false; onRestoreDismiss() },
            title = { Text("Заменить все данные?") },
            text = { Text("Восстановление удалит данные на устройстве и заменит их содержимым резервной копии.") },
            confirmButton = { TextButton(onClick = { confirmRestore = false; passwordMode = PasswordMode.RESTORE_BACKUP }) { Text("Продолжить") } },
            dismissButton = { TextButton(onClick = { confirmRestore = false; onRestoreDismiss() }) { Text("Отмена") } },
        )
    }
    restoreError?.let { error ->
        AlertDialog(
            onDismissRequest = { restoreError = null; onRestoreDismiss() },
            title = { Text("Не удалось восстановить данные") },
            text = { Text(error) },
            confirmButton = { TextButton(onClick = { restoreError = null; onRestoreDismiss() }) { Text("Закрыть") } },
        )
    }
    state.budgetAlerts.firstOrNull()?.let { alert ->
        AlertDialog(
            onDismissRequest = viewModel::consumeBudgetAlert,
            title = { Text(if (alert.threshold == 100) "Лимит исчерпан" else "Бюджет близок к лимиту") },
            text = { Text("Категория «${alert.categoryName}» достигла ${alert.threshold}% месячного бюджета.") },
            confirmButton = { TextButton(onClick = viewModel::consumeBudgetAlert) { Text("Понятно") } },
        )
    }
    if (tileOfferVisible) {
        AlertDialog(
            onDismissRequest = { tileOfferVisible = false; viewModel.setTilePrompted() },
            title = { Text("Добавлять расходы из шторки?") },
            text = { Text("Плитка открывает форму операции из быстрых настроек Android.") },
            confirmButton = { TextButton(onClick = { tileOfferVisible = false; onRequestTile() }) { Text("Добавить плитку") } },
            dismissButton = { TextButton(onClick = { tileOfferVisible = false; viewModel.setTilePrompted() }) { Text("Не сейчас") } },
        )
    }
}

@Composable
private fun FeedScreen(
    state: FinanceUiState,
    modifier: Modifier,
    onMonth: (YearMonth) -> Unit,
    onTransaction: (TransactionEntity) -> Unit,
) {
    val month = state.selectedMonth
    val activeAccounts = state.accounts.filterNot { it.isArchived }
    val totalBalance = activeAccounts.sumOf { FinanceMath.balance(it, state.transactions) }
    val totals = FinanceMath.monthlyTotals(state.transactions, month)
    val monthTransactions = state.transactions.filter { FinanceMath.monthOf(it.occurredAt) == month }
    val categories = state.categories.associateBy { it.id }
    val accounts = state.accounts.associateBy { it.id }
    val budgetStatuses = state.budgets.map { FinanceMath.budgetStatus(it, month, state.transactions) }.sortedByDescending { it.progress }
    val grouped = monthTransactions.groupBy { epochDate(it.occurredAt) }.toSortedMap(reverseOrder())

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text("Мой баланс", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item { MonthSelector(month, onMonth) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Yellow, contentColor = Color(0xFF111111))) {
                Column(Modifier.padding(16.dp)) {
                    Text("Общий баланс", style = MaterialTheme.typography.labelLarge)
                    Text(formatRubles(totalBalance), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("Доходы", formatRubles(totals.incomeMinor), IncomeGreen, Modifier.weight(1f))
                MetricCard("Расходы", formatRubles(totals.expenseMinor), ExpenseRed, Modifier.weight(1f))
            }
        }
        if (budgetStatuses.isNotEmpty()) {
            item { Text("Бюджеты", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(budgetStatuses.take(3), key = { "budget-${it.budget.categoryId}" }) { status ->
                val category = categories[status.budget.categoryId]
                BudgetProgress(
                    label = category?.name ?: "Категория",
                    progress = status.progress,
                    caption = "Осталось ${formatRubles(status.remainingMinor)}",
                    color = if (status.progress >= 1f) ExpenseRed else Color(category?.colorArgb ?: 0xFFFFD60A),
                )
            }
        }
        item { Text("Операции", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
        if (grouped.isEmpty()) item { EmptyHint("В этом месяце пока нет операций") }
        transactionDays(grouped, accounts, categories, onTransaction)
    }
}

/** Лента трат одной категории за выбранный месяц: та же разметка, что и «Лента», но только траты категории. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BudgetCategoryFeed(
    category: CategoryEntity,
    state: FinanceUiState,
    modifier: Modifier,
    onMonth: (YearMonth) -> Unit,
    onTransaction: (TransactionEntity) -> Unit,
) {
    val month = state.selectedMonth
    // Тот же период и та же выборка, по которым карточка бюджета считает «Потрачено».
    val transactions = FinanceMath.categoryTransactions(state.transactions, category.id, month)
    val spentMinor = transactions.sumOf { it.amountMinor }
    val limitMinor = state.budgets.firstOrNull { it.categoryId == category.id }
        ?.let { FinanceMath.budgetStatus(it, month, state.transactions).effectiveLimitMinor }
    val grouped = transactions.groupBy { epochDate(it.occurredAt) }.toSortedMap(reverseOrder())
    val accounts = state.accounts.associateBy { it.id }
    val categories = state.categories.associateBy { it.id }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { MonthSelector(month, onMonth) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceRaised)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Потрачено за месяц", style = MaterialTheme.typography.labelLarge)
                    Text(formatRubles(spentMinor), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    if (limitMinor != null) {
                        Text("из ${formatRubles(limitMinor)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { Text("Операции", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
        if (grouped.isEmpty()) item { EmptyHint("В этом месяце по категории пока нет трат") }
        transactionDays(grouped, accounts, categories, onTransaction)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BudgetFeedTopBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад") }
        },
    )
}

/** Дни с итогами дня и строками операций; общая часть ленты [FeedScreen] и ленты категории. */
private fun LazyListScope.transactionDays(
    grouped: Map<LocalDate, List<TransactionEntity>>,
    accounts: Map<Long, AccountEntity>,
    categories: Map<Long, CategoryEntity>,
    onTransaction: (TransactionEntity) -> Unit,
) {
    grouped.forEach { (date, transactions) ->
        item(key = "date-$date") {
            val dayIncome = transactions.sumOf { if (it.type == TransactionType.INCOME || (it.type == TransactionType.ADJUSTMENT && it.amountMinor > 0)) kotlin.math.abs(it.amountMinor) else 0 }
            val dayExpense = transactions.sumOf { if (it.type == TransactionType.EXPENSE || (it.type == TransactionType.ADJUSTMENT && it.amountMinor < 0)) kotlin.math.abs(it.amountMinor) else 0 }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(date.format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru-RU"))), fontWeight = FontWeight.SemiBold)
                Text("+${formatRubles(dayIncome)}  −${formatRubles(dayExpense)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(transactions, key = { "transaction-${it.id}" }) { transaction ->
            TransactionRow(transaction, accounts, categories, onTransaction)
        }
    }
}

@Composable
private fun TransactionRow(
    transaction: TransactionEntity,
    accounts: Map<Long, AccountEntity>,
    categories: Map<Long, CategoryEntity>,
    onClick: (TransactionEntity) -> Unit,
) {
    val category = transaction.categoryId?.let(categories::get)
    val title = when (transaction.type) {
        TransactionType.TRANSFER -> "Перевод"
        TransactionType.ADJUSTMENT -> "Корректировка счёта"
        else -> category?.name ?: transaction.type.title()
    }
    val subtitle = if (transaction.type == TransactionType.TRANSFER) {
        "${accounts[transaction.sourceAccountId]?.name.orEmpty()} → ${transaction.targetAccountId?.let(accounts::get)?.name.orEmpty()}"
    } else {
        accounts[transaction.sourceAccountId]?.name.orEmpty()
    }
    val positive = transaction.type == TransactionType.INCOME || (transaction.type == TransactionType.ADJUSTMENT && transaction.amountMinor > 0)
    val neutral = transaction.type == TransactionType.TRANSFER
    val amountColor = when { neutral -> MaterialTheme.colorScheme.onSurface; positive -> IncomeGreen; else -> ExpenseRed }
    val prefix = when { neutral -> ""; positive -> "+"; else -> "−" }

    Surface(
        modifier = Modifier.fillMaxWidth().clickable { onClick(transaction) },
        color = SurfaceRaised,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(38.dp).background(Color(category?.colorArgb ?: 0xFF666666), MaterialTheme.shapes.small),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (transaction.type == TransactionType.TRANSFER) Icons.Rounded.SwapHoriz else categoryIcon(category?.iconKey ?: "other"), null, tint = Color.Black)
            }
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (transaction.note.isNotBlank()) Text(transaction.note, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("$prefix${formatRubles(kotlin.math.abs(transaction.amountMinor))}", color = amountColor, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun BudgetsScreen(
    state: FinanceUiState,
    modifier: Modifier,
    onMonth: (YearMonth) -> Unit,
    onOpenCategory: (CategoryEntity) -> Unit,
    onEditLimit: (CategoryEntity) -> Unit,
) {
    val categories = FinanceMath.budgetCategories(state.categories)
    val budgets = state.budgets.associateBy { it.categoryId }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text("Бюджеты", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item { MonthSelector(state.selectedMonth, onMonth) }
        item {
            BudgetTotalsSummary(
                FinanceMath.budgetTotals(state.categories, state.budgets, state.transactions, state.selectedMonth),
            )
        }
        items(categories, key = { it.id }) { category ->
            val budget = budgets[category.id]
            val status = budget?.let { FinanceMath.budgetStatus(it, state.selectedMonth, state.transactions) }
            Card(onClick = { onOpenCategory(category) }, colors = CardDefaults.cardColors(containerColor = SurfaceRaised)) {
                Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(categoryIcon(category.iconKey), null, tint = Color(category.colorArgb))
                        Text(category.name, Modifier.padding(start = 10.dp).weight(1f), fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { onEditLimit(category) }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Изменить лимит: ${category.name}", modifier = Modifier.size(20.dp))
                        }
                        Icon(Icons.Rounded.ChevronRight, null)
                    }
                    if (status == null) {
                        Text("Лимит не задан", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        BudgetProgress(
                            label = "Потрачено ${formatRubles(status.spentMinor)}",
                            progress = status.progress,
                            caption = "из ${formatRubles(status.effectiveLimitMinor)}",
                            color = if (status.progress >= 1f) ExpenseRed else Color(category.colorArgb),
                        )
                        Text(
                            if (budget.carryoverMode.name == "CARRY") "Остаток переносится" else "Лимит сбрасывается ежемесячно",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetTotalsSummary(totals: BudgetTotals) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("Общий бюджет", formatRubles(totals.budgetMinor), Yellow, Modifier.weight(1f))
            MetricCard("Общие траты", formatRubles(totals.spentMinor), ExpenseRed, Modifier.weight(1f))
        }
        Text(
            "Остаток: ${formatRubles(totals.remainingMinor)}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (totals.remainingMinor < 0) ExpenseRed else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            "Остаток считается по категориям с лимитом",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AccountsScreen(
    state: FinanceUiState,
    modifier: Modifier,
    onAdd: () -> Unit,
    onEdit: (AccountEntity) -> Unit,
) {
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Счета", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Button(onClick = onAdd) { Icon(Icons.Rounded.AddCard, null); Text("Добавить") }
            }
        }
        if (state.accounts.isEmpty()) item { EmptyHint("Добавьте первый счёт и укажите его актуальный остаток") }
        items(state.accounts, key = { it.id }) { account ->
            Card(
                onClick = { onEdit(account) },
                colors = CardDefaults.cardColors(containerColor = if (account.isArchived) MaterialTheme.colorScheme.surface else SurfaceRaised),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(accountIcon(account.type), null, tint = if (account.isArchived) MaterialTheme.colorScheme.onSurfaceVariant else Yellow)
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(account.name, fontWeight = FontWeight.SemiBold)
                            if (account.isPrimary) Text("  Основной", style = MaterialTheme.typography.labelSmall, color = Yellow)
                        }
                        Text(if (account.isArchived) "Скрыт" else account.type.name.lowercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(formatRubles(FinanceMath.balance(account, state.transactions)), fontWeight = FontWeight.Bold)
                    Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun MoreScreen(
    state: FinanceUiState,
    modifier: Modifier,
    onExport: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onRequestTile: () -> Unit,
    onAddCategory: () -> Unit,
    onEditCategory: (CategoryEntity) -> Unit,
    onAddReminder: () -> Unit,
    onEditReminder: (ReminderEntity) -> Unit,
    onDeleteReminder: (ReminderEntity) -> Unit,
    onConnectDrive: () -> Unit,
    onSwitchDriveAccount: () -> Unit,
    onDisconnectDrive: () -> Unit,
    onAutoDriveChange: (Boolean) -> Unit,
    onExportDriveNow: () -> Unit,
) {
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text("Ещё", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item { SectionTitle("Быстрый ввод") }
        item { ActionCard(Icons.Rounded.GridView, "Плитка «Добавить расход»", "Открывает форму из быстрых настроек Android", onRequestTile) }
        item { SectionTitle("Данные") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallActionCard(Icons.Rounded.Download, "CSV", onExport, Modifier.weight(1f))
                SmallActionCard(Icons.Rounded.Backup, "Копия", onBackup, Modifier.weight(1f))
                SmallActionCard(Icons.Rounded.Restore, "Восстановить", onRestore, Modifier.weight(1f))
            }
        }
        item { SectionTitle("Google Drive") }
        item {
            DriveExportCard(
                drive = state.settings.drive,
                onAutoChange = onAutoDriveChange,
                onConnect = onConnectDrive,
                onSwitchAccount = onSwitchDriveAccount,
                onDisconnect = onDisconnectDrive,
                onExportNow = onExportDriveNow,
            )
        }
        item { SectionTitle("Аналитика") }
        item { AnalyticsPanel(state) }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Категории")
                TextButton(onClick = onAddCategory) { Icon(Icons.Rounded.Add, null); Text("Добавить") }
            }
        }
        items(state.categories, key = { "category-${it.id}" }) { category ->
            Row(
                Modifier.fillMaxWidth().clickable { onEditCategory(category) }.padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(categoryIcon(category.iconKey), null, tint = Color(category.colorArgb))
                Column(Modifier.weight(1f)) {
                    Text(category.name)
                    Text(if (category.type == CategoryType.EXPENSE) "Расход" else "Доход", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (category.isArchived) Text("Скрыта", style = MaterialTheme.typography.labelSmall)
                Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Напоминания")
                TextButton(onClick = onAddReminder, enabled = state.accounts.isNotEmpty()) { Icon(Icons.Rounded.Add, null); Text("Добавить") }
            }
        }
        if (state.reminders.isEmpty()) item { EmptyHint("Регулярные напоминания пока не настроены") }
        items(state.reminders, key = { "reminder-${it.id}" }) { reminder ->
            Card(onClick = { onEditReminder(reminder) }, colors = CardDefaults.cardColors(containerColor = SurfaceRaised)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Notifications, null, tint = Yellow)
                    Column(Modifier.padding(start = 10.dp).weight(1f)) {
                        Text(reminder.title)
                        Text("${formatRubles(reminder.amountMinor)} · ${reminder.frequency.name.lowercase()}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { onDeleteReminder(reminder) }) { Text("Удалить", color = ExpenseRed) }
                }
            }
        }
    }
}

@Composable
private fun AnalyticsPanel(state: FinanceUiState) {
    var accountId by remember { mutableStateOf<Long?>(null) }
    val transactions = state.transactions.filter { transaction ->
        accountId == null || transaction.sourceAccountId == accountId || transaction.targetAccountId == accountId
    }
    val month = state.selectedMonth
    val current = FinanceMath.monthlyTotals(transactions, month)
    val previous = FinanceMath.monthlyTotals(transactions, month.minusMonths(1))
    val series = FinanceMath.monthlySeries(transactions, month, 6)
    val categoryTotals = FinanceMath.categoryExpenses(transactions, month)
    val categoryMap = state.categories.associateBy { it.id }
    val average = if (series.isEmpty()) 0L else series.sumOf { it.expenseMinor } / series.size
    val trend = when {
        series.size < 2 -> "Недостаточно данных"
        series.last().expenseMinor > series.first().expenseMinor * 11 / 10 -> "Расходы растут"
        series.last().expenseMinor < series.first().expenseMinor * 9 / 10 -> "Расходы снижаются"
        else -> "Расходы стабильны"
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(accountId == null, { accountId = null }, label = { Text("Все счета") })
            state.accounts.filterNot { it.isArchived }.forEach { account ->
                FilterChip(accountId == account.id, { accountId = account.id }, label = { Text(account.name) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("Средние расходы", formatRubles(average), Yellow, Modifier.weight(1f))
            MetricCard("Тенденция", trend, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        }
        Text(
            "К прошлому месяцу: доходы ${deltaText(current.incomeMinor, previous.incomeMinor)}, расходы ${deltaText(current.expenseMinor, previous.expenseMinor)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Динамика за шесть месяцев", fontWeight = FontWeight.SemiBold)
        MonthlyBarChart(series)
        series.forEach { item ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(YearMonth.parse(item.month).format(DateTimeFormatter.ofPattern("LLL yyyy", Locale.forLanguageTag("ru-RU"))))
                Text("+${formatRubles(item.incomeMinor)}  −${formatRubles(item.expenseMinor)}", style = MaterialTheme.typography.labelMedium)
            }
        }
        HorizontalDivider()
        Text("Расходы по категориям", fontWeight = FontWeight.SemiBold)
        if (categoryTotals.isEmpty()) Text("Нет данных за выбранный месяц", color = MaterialTheme.colorScheme.onSurfaceVariant)
        categoryTotals.forEach { total ->
            val category = categoryMap[total.categoryId]
            val max = categoryTotals.firstOrNull()?.amountMinor?.coerceAtLeast(1) ?: 1
            BudgetProgress(
                category?.name ?: "Категория",
                total.amountMinor.toFloat() / max,
                formatRubles(total.amountMinor),
                Color(category?.colorArgb ?: 0xFFFFD60A),
            )
        }
    }
}

@Composable
private fun MonthlyBarChart(series: List<com.nsfr.mybalance.data.MonthTotal>) {
    val max = series.maxOfOrNull { maxOf(it.incomeMinor, it.expenseMinor) }?.coerceAtLeast(1L) ?: 1L
    Canvas(Modifier.fillMaxWidth().height(120.dp).background(SurfaceRaised, MaterialTheme.shapes.medium).padding(12.dp)) {
        if (series.isEmpty()) return@Canvas
        val groupWidth = size.width / series.size
        val baseline = size.height
        series.forEachIndexed { index, item ->
            val center = groupWidth * index + groupWidth / 2
            val incomeHeight = size.height * item.incomeMinor.toFloat() / max
            val expenseHeight = size.height * item.expenseMinor.toFloat() / max
            drawLine(IncomeGreen, Offset(center - 5.dp.toPx(), baseline), Offset(center - 5.dp.toPx(), baseline - incomeHeight), strokeWidth = 7.dp.toPx(), cap = StrokeCap.Round)
            drawLine(ExpenseRed, Offset(center + 5.dp.toPx(), baseline), Offset(center + 5.dp.toPx(), baseline - expenseHeight), strokeWidth = 7.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun ActionCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = SurfaceRaised)) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = Yellow)
            Column(Modifier.weight(1f)) { Text(title); Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Icon(Icons.Rounded.ChevronRight, null)
        }
    }
}

@Composable
private fun SmallActionCard(icon: ImageVector, title: String, onClick: () -> Unit, modifier: Modifier) {
    Card(modifier = modifier, onClick = onClick, colors = CardDefaults.cardColors(containerColor = SurfaceRaised)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 13.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, null, tint = Yellow)
            Text(title, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Surface(color = SurfaceRaised, shape = MaterialTheme.shapes.medium) {
        Text(text, Modifier.fillMaxWidth().padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun epochDate(epochMillis: Long): LocalDate = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()

private fun deltaText(current: Long, previous: Long): String {
    if (previous == 0L) return if (current == 0L) "без изменений" else "нет базы для сравнения"
    val percent = ((current - previous) * 100.0 / previous).toInt()
    return if (percent >= 0) "+$percent%" else "$percent%"
}
