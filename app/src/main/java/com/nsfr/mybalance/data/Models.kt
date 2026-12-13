package com.nsfr.mybalance.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class AccountType { CASH, CARD, SAVINGS }
enum class TransactionType { EXPENSE, INCOME, TRANSFER, ADJUSTMENT }
enum class CategoryType { EXPENSE, INCOME }
enum class CarryoverMode { RESET, CARRY }
enum class ReminderType { EXPENSE, INCOME }
enum class ReminderFrequency { DAILY, WEEKLY, MONTHLY }

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: AccountType,
    val iconKey: String,
    val initialBalanceMinor: Long,
    val isPrimary: Boolean = false,
    val isArchived: Boolean = false,
)

@Entity(tableName = "categories", indices = [Index(value = ["name", "type"], unique = true)])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: CategoryType,
    val iconKey: String,
    val colorArgb: Long,
    val isPreset: Boolean = false,
    val isArchived: Boolean = false,
)

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceAccountId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["targetAccountId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("sourceAccountId"), Index("targetAccountId"), Index("categoryId"), Index("occurredAt")],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: TransactionType,
    val amountMinor: Long,
    val sourceAccountId: Long,
    val targetAccountId: Long? = null,
    val categoryId: Long? = null,
    val occurredAt: Long,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "budgets",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("categoryId", unique = true)],
)
data class BudgetEntity(
    @PrimaryKey val categoryId: Long,
    val monthlyLimitMinor: Long,
    val carryoverMode: CarryoverMode,
    val createdMonth: String,
)

@Entity(tableName = "budget_alerts", primaryKeys = ["categoryId", "month", "threshold"])
data class BudgetAlertEntity(
    val categoryId: Long,
    val month: String,
    val threshold: Int,
    val triggeredAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "reminders",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("accountId"), Index("categoryId")],
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val type: ReminderType,
    val amountMinor: Long,
    val accountId: Long,
    val categoryId: Long,
    val frequency: ReminderFrequency,
    val hour: Int,
    val minute: Int,
    val dayOfWeek: Int? = null,
    val dayOfMonth: Int? = null,
    val enabled: Boolean = true,
)

data class BudgetStatus(
    val budget: BudgetEntity,
    val effectiveLimitMinor: Long,
    val spentMinor: Long,
    val remainingMinor: Long,
    val progress: Float,
)

/**
 * Итоги вкладки «Бюджеты» за месяц. [spentMinor] — расходы по всем видимым категориям (включая без лимита),
 * [budgetedSpentMinor] — расходы только по категориям с лимитом; остаток считается от них.
 */
data class BudgetTotals(
    val budgetMinor: Long,
    val spentMinor: Long,
    val budgetedSpentMinor: Long,
) {
    val remainingMinor: Long get() = budgetMinor - budgetedSpentMinor
}

data class MonthlyTotals(
    val incomeMinor: Long,
    val expenseMinor: Long,
)

data class CategoryTotal(
    val categoryId: Long,
    val amountMinor: Long,
)

data class MonthTotal(
    val month: String,
    val incomeMinor: Long,
    val expenseMinor: Long,
)

data class BudgetAlert(
    val categoryId: Long,
    val categoryName: String,
    val threshold: Int,
)
