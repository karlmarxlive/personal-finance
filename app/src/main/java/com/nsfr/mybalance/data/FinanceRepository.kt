package com.nsfr.mybalance.data

import androidx.room.withTransaction
import com.nsfr.mybalance.domain.FinanceMath
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow

class FinanceRepository(private val database: AppDatabase) {
    private val dao = database.financeDao()

    val accounts: Flow<List<AccountEntity>> = dao.observeAccounts()
    val categories: Flow<List<CategoryEntity>> = dao.observeCategories()
    val transactions: Flow<List<TransactionEntity>> = dao.observeTransactions()
    val budgets: Flow<List<BudgetEntity>> = dao.observeBudgets()
    val reminders: Flow<List<ReminderEntity>> = dao.observeReminders()

    suspend fun seedCategories() {
        if (dao.categoryCount() != 0) return
        dao.insertCategories(defaultCategories())
    }

    suspend fun createAccount(
        name: String,
        type: AccountType,
        iconKey: String,
        openingBalanceMinor: Long,
        makePrimary: Boolean,
    ): Long = database.withTransaction {
        val shouldBePrimary = makePrimary || dao.accounts().none { !it.isArchived }
        if (shouldBePrimary) dao.clearPrimaryAccount()
        dao.insertAccount(
            AccountEntity(
                name = name.trim(),
                type = type,
                iconKey = iconKey,
                initialBalanceMinor = openingBalanceMinor,
                isPrimary = shouldBePrimary,
            ),
        )
    }

    suspend fun updateAccount(account: AccountEntity, requestedBalanceMinor: Long?) {
        database.withTransaction {
            val allTransactions = dao.transactions()
            val oldAccount = dao.accounts().first { it.id == account.id }
            val currentBalance = FinanceMath.balance(oldAccount, allTransactions)
            val mustKeepPrimary = oldAccount.isPrimary && !account.isArchived && !account.isPrimary
            val normalized = account.copy(
                initialBalanceMinor = oldAccount.initialBalanceMinor,
                isPrimary = !account.isArchived && (account.isPrimary || mustKeepPrimary),
            )
            if (normalized.isPrimary) dao.clearPrimaryAccount()
            dao.updateAccount(normalized)
            if (normalized.isArchived && oldAccount.isPrimary) {
                dao.accounts().firstOrNull { it.id != normalized.id && !it.isArchived }?.let { dao.setPrimaryAccount(it.id) }
            }
            if (requestedBalanceMinor != null) {
                val delta = requestedBalanceMinor - currentBalance
                if (delta != 0L) {
                    dao.insertTransaction(
                        TransactionEntity(
                            type = TransactionType.ADJUSTMENT,
                            amountMinor = delta,
                            sourceAccountId = account.id,
                            occurredAt = System.currentTimeMillis(),
                            note = "Корректировка счёта",
                        ),
                    )
                }
            }
        }
    }

    suspend fun saveCategory(category: CategoryEntity): Long = database.withTransaction {
        if (category.id == 0L) dao.insertCategory(category) else {
            dao.updateCategory(category)
            category.id
        }
    }

    suspend fun saveTransaction(transaction: TransactionEntity): List<BudgetAlert> {
        FinanceMath.validateTransaction(transaction)
        return database.withTransaction {
            if (transaction.id == 0L) {
                dao.insertTransaction(transaction)
            } else {
                dao.updateTransaction(transaction.copy(updatedAt = System.currentTimeMillis()))
            }
            triggeredBudgetAlerts(transaction.categoryId)
        }
    }

    suspend fun deleteTransaction(transaction: TransactionEntity) {
        dao.deleteTransaction(transaction)
    }

    suspend fun saveBudget(categoryId: Long, limitMinor: Long, mode: CarryoverMode) {
        require(limitMinor > 0) { "Лимит должен быть больше нуля" }
        val existing = dao.budgets().firstOrNull { it.categoryId == categoryId }
        dao.upsertBudget(
            BudgetEntity(
                categoryId = categoryId,
                monthlyLimitMinor = limitMinor,
                carryoverMode = mode,
                createdMonth = existing?.createdMonth ?: YearMonth.now().toString(),
            ),
        )
    }

    suspend fun deleteBudget(categoryId: Long) = dao.deleteBudget(categoryId)

    suspend fun saveReminder(reminder: ReminderEntity): Long = if (reminder.id == 0L) {
        dao.insertReminder(reminder)
    } else {
        dao.updateReminder(reminder)
        reminder.id
    }

    suspend fun deleteReminder(reminder: ReminderEntity) = dao.deleteReminder(reminder)
    suspend fun reminder(id: Long): ReminderEntity? = dao.reminder(id)

    suspend fun snapshot(): FinanceSnapshot = FinanceSnapshot(
        accounts = dao.accounts(),
        categories = dao.categories(),
        transactions = dao.transactions(),
        budgets = dao.budgets(),
        alerts = dao.budgetAlerts(),
        reminders = dao.reminders(),
    )

    suspend fun restore(snapshot: FinanceSnapshot) {
        database.withTransaction {
            dao.clearAlerts()
            dao.clearReminders()
            dao.clearBudgets()
            dao.clearTransactions()
            dao.clearCategories()
            dao.clearAccounts()
            dao.insertAccounts(snapshot.accounts)
            dao.insertCategories(snapshot.categories)
            dao.insertTransactions(snapshot.transactions)
            dao.insertBudgets(snapshot.budgets)
            dao.insertAlerts(snapshot.alerts)
            dao.insertReminders(snapshot.reminders)
        }
    }

    private suspend fun triggeredBudgetAlerts(categoryId: Long?): List<BudgetAlert> {
        if (categoryId == null) return emptyList()
        val budget = dao.budgets().firstOrNull { it.categoryId == categoryId } ?: return emptyList()
        val month = YearMonth.now()
        val status = FinanceMath.budgetStatus(budget, month, dao.transactions())
        val already = dao.alertsFor(categoryId, month.toString()).map { it.threshold }.toSet()
        val thresholds = buildList {
            if (status.progress >= 0.8f && 80 !in already) add(80)
            if (status.progress >= 1f && 100 !in already) add(100)
        }
        val name = dao.categories().firstOrNull { it.id == categoryId }?.name ?: "Категория"
        thresholds.forEach { dao.insertAlert(BudgetAlertEntity(categoryId, month.toString(), it)) }
        return thresholds.map { BudgetAlert(categoryId, name, it) }
    }

    private fun defaultCategories(): List<CategoryEntity> {
        val expenseNames = listOf(
            "Продукты" to "groceries",
            "Кафе и рестораны" to "restaurant",
            "Транспорт" to "transport",
            "Жильё" to "home",
            "Связь и интернет" to "internet",
            "Здоровье" to "health",
            "Одежда" to "clothes",
            "Шоппинг" to "shopping",
            "Подписки" to "subscriptions",
            "Развлечения" to "entertainment",
            "Спорт" to "sport",
            "Образование" to "education",
            "Путешествия" to "travel",
            "Подарки" to "gift",
            "Дом и быт" to "household",
            "Другое" to "other",
        )
        val incomeNames = listOf(
            "Зарплата" to "salary",
            "Подработка" to "freelance",
            "Подарки" to "gift",
            "Проценты по счёту" to "interest",
            "Другой доход" to "other",
        )
        val colors = listOf(
            0xFFFFC107, 0xFFFF7043, 0xFF42A5F5, 0xFFAB47BC,
            0xFF26C6DA, 0xFFEF5350, 0xFFEC407A, 0xFF7E57C2,
            0xFF66BB6A, 0xFFFFA726, 0xFF29B6F6, 0xFF5C6BC0,
            0xFF26A69A, 0xFFD4E157, 0xFF8D6E63, 0xFF78909C,
        )
        val expenses = expenseNames.mapIndexed { index, (name, icon) ->
            CategoryEntity(
                name = name,
                type = CategoryType.EXPENSE,
                iconKey = icon,
                colorArgb = colors[index % colors.size],
                isPreset = true,
            )
        }
        val incomes = incomeNames.mapIndexed { index, (name, icon) ->
            CategoryEntity(
                name = name,
                type = CategoryType.INCOME,
                iconKey = icon,
                colorArgb = colors[(index + 4) % colors.size],
                isPreset = true,
            )
        }
        return expenses + incomes
    }
}

data class FinanceSnapshot(
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
    val budgets: List<BudgetEntity>,
    val alerts: List<BudgetAlertEntity>,
    val reminders: List<ReminderEntity>,
    val tilePrompted: Boolean = false,
)
