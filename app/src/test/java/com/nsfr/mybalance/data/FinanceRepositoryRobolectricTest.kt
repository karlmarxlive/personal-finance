package com.nsfr.mybalance.data

import androidx.room.Room
import com.nsfr.mybalance.domain.FinanceMath
import java.time.Instant
import java.time.YearMonth
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FinanceRepositoryRobolectricTest {
    private lateinit var database: AppDatabase
    private lateinit var repository: FinanceRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = FinanceRepository(database)
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun transferEditDeleteAndBalanceCorrectionRecalculateBothAccounts() = runTest {
        val cashId = repository.createAccount("Наличные", AccountType.CASH, "cash", 10_000, true)
        val cardId = repository.createAccount("Карта", AccountType.CARD, "card", 20_000, false)
        val transfer = TransactionEntity(
            type = TransactionType.TRANSFER,
            amountMinor = 3_000,
            sourceAccountId = cashId,
            targetAccountId = cardId,
            occurredAt = Instant.now().toEpochMilli(),
        )
        repository.saveTransaction(transfer)
        var snapshot = repository.snapshot()
        assertEquals(7_000, balance(snapshot, cashId))
        assertEquals(23_000, balance(snapshot, cardId))

        val savedTransfer = snapshot.transactions.single()
        repository.saveTransaction(savedTransfer.copy(amountMinor = 1_000))
        snapshot = repository.snapshot()
        assertEquals(9_000, balance(snapshot, cashId))
        assertEquals(21_000, balance(snapshot, cardId))

        repository.deleteTransaction(snapshot.transactions.single())
        snapshot = repository.snapshot()
        assertEquals(10_000, balance(snapshot, cashId))
        assertEquals(20_000, balance(snapshot, cardId))

        val card = snapshot.accounts.first { it.id == cardId }
        repository.updateAccount(card, 25_000)
        snapshot = repository.snapshot()
        assertEquals(25_000, balance(snapshot, cardId))
        assertEquals(1, snapshot.transactions.count { it.type == TransactionType.ADJUSTMENT })
    }

    @Test
    fun primaryAccountStaysUniqueAndArchivedPrimaryIsReplaced() = runTest {
        val cashId = repository.createAccount("Наличные", AccountType.CASH, "cash", 0, false)
        val cardId = repository.createAccount("Карта", AccountType.CARD, "card", 0, true)
        var snapshot = repository.snapshot()
        assertEquals(cardId, snapshot.accounts.single { it.isPrimary }.id)

        val card = snapshot.accounts.first { it.id == cardId }
        repository.updateAccount(card.copy(isArchived = true), null)
        snapshot = repository.snapshot()

        assertTrue(snapshot.accounts.first { it.id == cardId }.isArchived)
        assertFalse(snapshot.accounts.first { it.id == cardId }.isPrimary)
        assertEquals(cashId, snapshot.accounts.single { it.isPrimary }.id)
    }

    @Test
    fun transferToSameAccountIsRejectedBeforeDatabaseWrite() = runTest {
        val accountId = repository.createAccount("Карта", AccountType.CARD, "card", 0, true)
        val invalid = TransactionEntity(
            type = TransactionType.TRANSFER,
            amountMinor = 100,
            sourceAccountId = accountId,
            targetAccountId = accountId,
            occurredAt = System.currentTimeMillis(),
        )

        val error = runCatching { repository.saveTransaction(invalid) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(repository.snapshot().transactions.isEmpty())
    }

    @Test
    fun budgetThresholdsAreEmittedOnlyOnce() = runTest {
        val accountId = repository.createAccount("Карта", AccountType.CARD, "card", 0, true)
        val categoryId = repository.saveCategory(
            CategoryEntity(
                name = "Продукты",
                type = CategoryType.EXPENSE,
                iconKey = "groceries",
                colorArgb = 0xFFFFC107,
            ),
        )
        repository.saveBudget(categoryId, 10_000, CarryoverMode.RESET)
        fun expense(amount: Long) = TransactionEntity(
            type = TransactionType.EXPENSE,
            amountMinor = amount,
            sourceAccountId = accountId,
            categoryId = categoryId,
            occurredAt = System.currentTimeMillis(),
        )

        assertEquals(listOf(80), repository.saveTransaction(expense(8_000)).map { it.threshold })
        assertTrue(repository.saveTransaction(expense(500)).isEmpty())
        assertEquals(listOf(100), repository.saveTransaction(expense(1_500)).map { it.threshold })
        assertTrue(repository.saveTransaction(expense(100)).isEmpty())
        assertEquals(
            setOf(80, 100),
            repository.snapshot().alerts.filter { it.month == YearMonth.now().toString() }.map { it.threshold }.toSet(),
        )
    }

    @Test
    fun restoringSnapshotReplacesAllFinancialData() = runTest {
        repository.createAccount("Старый счёт", AccountType.CASH, "cash", 10, true)
        val replacement = FinanceSnapshot(
            accounts = listOf(AccountEntity(11, "Новый счёт", AccountType.SAVINGS, "savings", 99_999, true)),
            categories = listOf(CategoryEntity(12, "Проценты", CategoryType.INCOME, "interest", 0xFF66BB6A)),
            transactions = emptyList(),
            budgets = emptyList(),
            alerts = emptyList(),
            reminders = emptyList(),
        )

        repository.restore(replacement)

        assertEquals(replacement, repository.snapshot())
    }

    private fun balance(snapshot: FinanceSnapshot, accountId: Long): Long = FinanceMath.balance(
        snapshot.accounts.first { it.id == accountId },
        snapshot.transactions,
    )
}
