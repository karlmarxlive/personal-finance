package com.nsfr.mybalance.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.AccountType
import com.nsfr.mybalance.data.BudgetAlert
import com.nsfr.mybalance.data.BudgetEntity
import com.nsfr.mybalance.data.CarryoverMode
import com.nsfr.mybalance.data.CategoryEntity
import com.nsfr.mybalance.data.FinanceRepository
import com.nsfr.mybalance.data.ReminderEntity
import com.nsfr.mybalance.data.SettingsRepository
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.UserSettings
import com.nsfr.mybalance.drive.DriveAccountManager
import com.nsfr.mybalance.drive.DriveExportScheduler
import com.nsfr.mybalance.io.BackupService
import com.nsfr.mybalance.io.CsvExporter
import com.nsfr.mybalance.io.CsvFilter
import com.nsfr.mybalance.system.ReminderScheduler
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FinanceUiState(
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val budgets: List<BudgetEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val settings: UserSettings = UserSettings(),
    val selectedMonth: YearMonth = YearMonth.now(),
    val budgetAlerts: List<BudgetAlert> = emptyList(),
    val message: String? = null,
)

private data class CoreData(
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
    val budgets: List<BudgetEntity>,
    val reminders: List<ReminderEntity>,
)

class FinanceViewModel(
    private val repository: FinanceRepository,
    private val settingsRepository: SettingsRepository,
    private val reminderScheduler: ReminderScheduler,
    private val driveExportScheduler: DriveExportScheduler,
    private val driveAccounts: DriveAccountManager,
) : ViewModel() {
    private val selectedMonth = MutableStateFlow(YearMonth.now())
    private val budgetAlerts = MutableStateFlow<List<BudgetAlert>>(emptyList())
    private val message = MutableStateFlow<String?>(null)

    private val core = combine(
        repository.accounts,
        repository.categories,
        repository.transactions,
        repository.budgets,
        repository.reminders,
    ) { accounts, categories, transactions, budgets, reminders ->
        CoreData(accounts, categories, transactions, budgets, reminders)
    }

    val uiState: StateFlow<FinanceUiState> = combine(
        core,
        settingsRepository.settings,
        selectedMonth,
        budgetAlerts,
        message,
    ) { data, settings, month, alerts, currentMessage ->
        FinanceUiState(
            accounts = data.accounts,
            categories = data.categories,
            transactions = data.transactions,
            budgets = data.budgets,
            reminders = data.reminders,
            settings = settings,
            selectedMonth = month,
            budgetAlerts = alerts,
            message = currentMessage,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FinanceUiState())

    fun selectMonth(month: YearMonth) {
        selectedMonth.value = month
    }

    fun createAccount(name: String, type: AccountType, balanceMinor: Long, makePrimary: Boolean) = launchAction {
        require(name.isNotBlank()) { "Введите название счёта" }
        repository.createAccount(name, type, type.name.lowercase(), balanceMinor, makePrimary)
    }

    fun updateAccount(account: AccountEntity, requestedBalanceMinor: Long?) = launchAction {
        require(account.name.isNotBlank()) { "Введите название счёта" }
        repository.updateAccount(account, requestedBalanceMinor)
    }

    fun saveCategory(category: CategoryEntity) = launchAction { repository.saveCategory(category) }

    fun saveTransaction(transaction: TransactionEntity, onSaved: (() -> Unit)? = null) = launchAction {
        val alerts = repository.saveTransaction(transaction)
        if (alerts.isNotEmpty()) budgetAlerts.value = budgetAlerts.value + alerts
        onSaved?.invoke()
    }

    fun deleteTransaction(transaction: TransactionEntity) = launchAction { repository.deleteTransaction(transaction) }

    fun saveBudget(categoryId: Long, limitMinor: Long, mode: CarryoverMode) = launchAction {
        repository.saveBudget(categoryId, limitMinor, mode)
    }

    fun deleteBudget(categoryId: Long) = launchAction { repository.deleteBudget(categoryId) }

    fun saveReminder(reminder: ReminderEntity) = launchAction {
        val id = repository.saveReminder(reminder)
        reminderScheduler.schedule(reminder.copy(id = id))
    }

    fun deleteReminder(reminder: ReminderEntity) = launchAction {
        reminderScheduler.cancel(reminder.id)
        repository.deleteReminder(reminder)
    }

    fun setTilePrompted() = launchAction { settingsRepository.setTilePrompted(true) }

    fun setAutoDriveExport(enabled: Boolean) = launchAction {
        settingsRepository.setDriveAutoEnabled(enabled)
        driveExportScheduler.setAutoEnabled(enabled)
    }

    fun exportDriveNow() {
        driveExportScheduler.runNow()
    }

    /** Вход в Google Drive подтверждён: сохраняем аккаунт и заново планируем автовыгрузку, если она включена. */
    fun onDriveAuthorized(accessToken: String) = launchAction {
        driveAccounts.onAuthorized(accessToken)
    }

    /** Отзыв доступа старого аккаунта и очистка; [onReady] запускает экран выбора аккаунта после очистки. */
    fun switchDriveAccount(onReady: () -> Unit) = launchAction {
        driveAccounts.switchAccount()
        onReady()
    }

    fun disconnectDrive() = launchAction {
        driveAccounts.disconnect()
    }

    fun onDriveError(message: String) = launchAction {
        settingsRepository.recordDriveAttempt(period = null, at = System.currentTimeMillis(), error = message)
    }

    fun consumeBudgetAlert() {
        budgetAlerts.value = budgetAlerts.value.drop(1)
    }

    fun clearMessage() {
        message.value = null
    }

    fun createCsv(filter: CsvFilter): ByteArray {
        val state = uiState.value
        return CsvExporter.export(state.transactions, state.accounts, state.categories, filter)
    }

    fun createBackup(password: CharArray, onResult: (Result<ByteArray>) -> Unit) {
        viewModelScope.launch {
            onResult(runCatching {
                BackupService.encrypt(
                    repository.snapshot().copy(tilePrompted = uiState.value.settings.tilePrompted),
                    password,
                )
            })
        }
    }

    fun restoreBackup(bytes: ByteArray, password: CharArray, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            onResult(runCatching {
                val snapshot = BackupService.decrypt(bytes, password)
                repository.restore(snapshot)
                settingsRepository.setTilePrompted(snapshot.tilePrompted)
                snapshot.reminders.filter { it.enabled }.forEach(reminderScheduler::schedule)
            })
        }
    }

    private fun launchAction(block: suspend () -> Unit) = viewModelScope.launch {
        runCatching { block() }.onFailure { error ->
            message.value = error.message ?: "Не удалось выполнить действие"
        }
    }

    class Factory(
        private val repository: FinanceRepository,
        private val settingsRepository: SettingsRepository,
        private val reminderScheduler: ReminderScheduler,
        private val driveExportScheduler: DriveExportScheduler,
        private val driveAccounts: DriveAccountManager,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FinanceViewModel(repository, settingsRepository, reminderScheduler, driveExportScheduler, driveAccounts) as T
        }
    }
}
