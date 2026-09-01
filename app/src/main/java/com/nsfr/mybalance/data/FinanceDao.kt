package com.nsfr.mybalance.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FinanceDao {
    @Query("SELECT * FROM accounts ORDER BY isArchived, isPrimary DESC, name")
    fun observeAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM categories ORDER BY isArchived, type, isPreset DESC, name")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM transactions ORDER BY occurredAt DESC, id DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM budgets ORDER BY categoryId")
    fun observeBudgets(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM reminders ORDER BY enabled DESC, title")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM accounts") suspend fun accounts(): List<AccountEntity>
    @Query("SELECT * FROM categories") suspend fun categories(): List<CategoryEntity>
    @Query("SELECT * FROM transactions") suspend fun transactions(): List<TransactionEntity>
    @Query("SELECT * FROM budgets") suspend fun budgets(): List<BudgetEntity>
    @Query("SELECT * FROM budget_alerts") suspend fun budgetAlerts(): List<BudgetAlertEntity>
    @Query("SELECT * FROM reminders") suspend fun reminders(): List<ReminderEntity>
    @Query("SELECT * FROM reminders WHERE id = :id") suspend fun reminder(id: Long): ReminderEntity?
    @Query("SELECT COUNT(*) FROM categories") suspend fun categoryCount(): Int
    @Query("SELECT * FROM budget_alerts WHERE categoryId = :categoryId AND month = :month")
    suspend fun alertsFor(categoryId: Long, month: String): List<BudgetAlertEntity>

    @Insert suspend fun insertAccount(account: AccountEntity): Long
    @Insert suspend fun insertCategory(category: CategoryEntity): Long
    @Insert suspend fun insertCategories(categories: List<CategoryEntity>)
    @Insert suspend fun insertTransaction(transaction: TransactionEntity): Long
    @Insert suspend fun insertAlert(alert: BudgetAlertEntity)
    @Insert suspend fun insertReminder(reminder: ReminderEntity): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAccounts(accounts: List<AccountEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTransactions(transactions: List<TransactionEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertBudgets(budgets: List<BudgetEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAlerts(alerts: List<BudgetAlertEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertReminders(reminders: List<ReminderEntity>)

    @Update suspend fun updateAccount(account: AccountEntity)
    @Update suspend fun updateCategory(category: CategoryEntity)
    @Update suspend fun updateTransaction(transaction: TransactionEntity)
    @Update suspend fun updateReminder(reminder: ReminderEntity)
    @Upsert suspend fun upsertBudget(budget: BudgetEntity)
    @Delete suspend fun deleteTransaction(transaction: TransactionEntity)
    @Delete suspend fun deleteReminder(reminder: ReminderEntity)
    @Query("DELETE FROM budgets WHERE categoryId = :categoryId") suspend fun deleteBudget(categoryId: Long)

    @Query("UPDATE accounts SET isPrimary = 0") suspend fun clearPrimaryAccount()
    @Query("UPDATE accounts SET isPrimary = 1 WHERE id = :accountId") suspend fun setPrimaryAccount(accountId: Long)
    @Query("DELETE FROM budget_alerts") suspend fun clearAlerts()
    @Query("DELETE FROM reminders") suspend fun clearReminders()
    @Query("DELETE FROM budgets") suspend fun clearBudgets()
    @Query("DELETE FROM transactions") suspend fun clearTransactions()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Query("DELETE FROM accounts") suspend fun clearAccounts()
}
