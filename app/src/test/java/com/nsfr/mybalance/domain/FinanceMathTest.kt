package com.nsfr.mybalance.domain

import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.AccountType
import com.nsfr.mybalance.data.BudgetEntity
import com.nsfr.mybalance.data.CarryoverMode
import com.nsfr.mybalance.data.CategoryEntity
import com.nsfr.mybalance.data.CategoryType
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.TransactionType
import java.time.LocalDate
import java.time.ZoneId
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FinanceMathTest {
    private val cash = AccountEntity(1, "Наличные", AccountType.CASH, "cash", 10_000)
    private val card = AccountEntity(2, "Карта", AccountType.CARD, "card", 20_000)

    @Test
    fun `balances include income expense transfer and adjustment`() {
        val transactions = listOf(
            transaction(1, TransactionType.INCOME, 5_000, cash.id),
            transaction(2, TransactionType.EXPENSE, 2_000, cash.id, categoryId = 10),
            transaction(3, TransactionType.TRANSFER, 3_000, cash.id, targetId = card.id),
            transaction(4, TransactionType.ADJUSTMENT, -500, card.id),
        )

        assertEquals(10_000 + 5_000 - 2_000 - 3_000, FinanceMath.balance(cash, transactions))
        assertEquals(20_000 + 3_000 - 500, FinanceMath.balance(card, transactions))
    }

    @Test
    fun `transfer to the same account is rejected`() {
        val invalid = transaction(1, TransactionType.TRANSFER, 1_000, cash.id, targetId = cash.id)
        assertThrows(IllegalArgumentException::class.java) { FinanceMath.validateTransaction(invalid) }
    }

    @Test
    fun `carryover propagates positive and negative remainder`() {
        val budget = BudgetEntity(10, 10_000, CarryoverMode.CARRY, "2026-01")
        val transactions = listOf(
            transaction(1, TransactionType.EXPENSE, 8_000, cash.id, categoryId = 10, date = LocalDate.of(2026, 1, 10)),
            transaction(2, TransactionType.EXPENSE, 13_000, cash.id, categoryId = 10, date = LocalDate.of(2026, 2, 10)),
        )

        val february = FinanceMath.budgetStatus(budget, YearMonth.of(2026, 2), transactions)
        val march = FinanceMath.budgetStatus(budget, YearMonth.of(2026, 3), transactions)

        assertEquals(12_000, february.effectiveLimitMinor)
        assertEquals(-1_000, february.remainingMinor)
        assertEquals(9_000, march.effectiveLimitMinor)
        assertEquals(9_000, march.remainingMinor)
    }

    @Test
    fun `budget totals sum effective limits with carryover and expenses of every visible category`() {
        val categories = listOf(
            category(10, CategoryType.EXPENSE),
            category(11, CategoryType.EXPENSE),
            category(12, CategoryType.EXPENSE),
            category(13, CategoryType.INCOME),
        )
        val budgets = listOf(
            BudgetEntity(10, 10_000, CarryoverMode.CARRY, "2026-01"),
            BudgetEntity(11, 5_000, CarryoverMode.RESET, "2026-02"),
        )
        val transactions = listOf(
            transaction(1, TransactionType.EXPENSE, 8_000, cash.id, categoryId = 10, date = LocalDate.of(2026, 1, 10)),
            transaction(2, TransactionType.EXPENSE, 13_000, cash.id, categoryId = 10, date = LocalDate.of(2026, 2, 10)),
            transaction(3, TransactionType.EXPENSE, 2_000, cash.id, categoryId = 11, date = LocalDate.of(2026, 2, 11)),
            transaction(4, TransactionType.EXPENSE, 1_000, cash.id, categoryId = 12, date = LocalDate.of(2026, 2, 12)),
            transaction(5, TransactionType.INCOME, 50_000, cash.id, categoryId = 13, date = LocalDate.of(2026, 2, 1)),
            transaction(6, TransactionType.EXPENSE, 9_000, cash.id, categoryId = 10, date = LocalDate.of(2026, 3, 1)),
        )

        val february = FinanceMath.budgetTotals(categories, budgets, transactions, YearMonth.of(2026, 2))
        // Лимит категории 10 в феврале: 10 000 + перенос 2 000 = 12 000; категории 11: 5 000.
        assertEquals(17_000, february.budgetMinor)
        // Траты февраля по всем видимым категориям, включая 12 без лимита: 13 000 + 2 000 + 1 000. Доходы не учитываются.
        assertEquals(16_000, february.spentMinor)
        // Остаток только по категориям с лимитом: 17 000 - (13 000 + 2 000).
        assertEquals(15_000, february.budgetedSpentMinor)
        assertEquals(2_000, february.remainingMinor)

        val january = FinanceMath.budgetTotals(categories, budgets, transactions, YearMonth.of(2026, 1))
        // В январе бюджет категории 11 ещё не начался и в итоги не попадает.
        assertEquals(10_000, january.budgetMinor)
        assertEquals(8_000, january.spentMinor)
        assertEquals(8_000, january.budgetedSpentMinor)
        assertEquals(2_000, january.remainingMinor)
    }

    @Test
    fun `budget totals of an empty month are zero`() {
        val totals = FinanceMath.budgetTotals(emptyList(), emptyList(), emptyList(), YearMonth.of(2026, 5))
        assertEquals(0, totals.budgetMinor)
        assertEquals(0, totals.spentMinor)
        assertEquals(0, totals.budgetedSpentMinor)
        assertEquals(0, totals.remainingMinor)
    }

    @Test
    fun `budget totals with no budgets count spending but leave the remainder at zero`() {
        val categories = listOf(category(10, CategoryType.EXPENSE), category(12, CategoryType.EXPENSE))
        val transactions = listOf(
            transaction(1, TransactionType.EXPENSE, 3_000, cash.id, categoryId = 10, date = LocalDate.of(2026, 5, 2)),
            transaction(2, TransactionType.EXPENSE, 4_000, cash.id, categoryId = 12, date = LocalDate.of(2026, 5, 3)),
        )

        val totals = FinanceMath.budgetTotals(categories, emptyList(), transactions, YearMonth.of(2026, 5))
        assertEquals(0, totals.budgetMinor)
        assertEquals(7_000, totals.spentMinor)
        assertEquals(0, totals.budgetedSpentMinor)
        assertEquals(0, totals.remainingMinor)
    }

    @Test
    fun `spending of categories without a limit raises total spending but not the remainder`() {
        val categories = listOf(category(10, CategoryType.EXPENSE), category(12, CategoryType.EXPENSE))
        val budgets = listOf(BudgetEntity(10, 10_000, CarryoverMode.RESET, "2026-05"))
        val transactions = listOf(
            transaction(1, TransactionType.EXPENSE, 3_000, cash.id, categoryId = 10, date = LocalDate.of(2026, 5, 2)),
            transaction(2, TransactionType.EXPENSE, 4_000, cash.id, categoryId = 12, date = LocalDate.of(2026, 5, 3)),
        )

        val totals = FinanceMath.budgetTotals(categories, budgets, transactions, YearMonth.of(2026, 5))
        assertEquals(10_000, totals.budgetMinor)
        assertEquals(7_000, totals.spentMinor)
        assertEquals(3_000, totals.budgetedSpentMinor)
        assertEquals(7_000, totals.remainingMinor)
    }

    @Test
    fun `archived categories and categories that are not expenses stay out of budget totals`() {
        val categories = listOf(
            category(10, CategoryType.EXPENSE),
            category(20, CategoryType.EXPENSE, archived = true),
            category(30, CategoryType.INCOME),
        )
        val budgets = listOf(
            BudgetEntity(10, 10_000, CarryoverMode.RESET, "2026-05"),
            BudgetEntity(20, 7_000, CarryoverMode.RESET, "2026-05"),
            BudgetEntity(30, 3_000, CarryoverMode.RESET, "2026-05"),
        )
        val transactions = listOf(
            transaction(1, TransactionType.EXPENSE, 4_000, cash.id, categoryId = 10, date = LocalDate.of(2026, 5, 2)),
            transaction(2, TransactionType.EXPENSE, 2_000, cash.id, categoryId = 20, date = LocalDate.of(2026, 5, 3)),
            transaction(3, TransactionType.EXPENSE, 500, cash.id, categoryId = 30, date = LocalDate.of(2026, 5, 4)),
        )

        val totals = FinanceMath.budgetTotals(categories, budgets, transactions, YearMonth.of(2026, 5))
        assertEquals(10_000, totals.budgetMinor)
        assertEquals(4_000, totals.spentMinor)
        assertEquals(4_000, totals.budgetedSpentMinor)
        assertEquals(6_000, totals.remainingMinor)
    }

    @Test
    fun `overspending makes the remainder negative`() {
        val categories = listOf(category(10, CategoryType.EXPENSE))
        val budgets = listOf(BudgetEntity(10, 10_000, CarryoverMode.RESET, "2026-05"))
        val transactions = listOf(
            transaction(1, TransactionType.EXPENSE, 13_000, cash.id, categoryId = 10, date = LocalDate.of(2026, 5, 2)),
        )

        val totals = FinanceMath.budgetTotals(categories, budgets, transactions, YearMonth.of(2026, 5))
        assertEquals(10_000, totals.budgetMinor)
        assertEquals(13_000, totals.spentMinor)
        assertEquals(13_000, totals.budgetedSpentMinor)
        assertEquals(-3_000, totals.remainingMinor)
    }

    @Test
    fun `budget totals are summed exactly in minor units`() {
        val categories = listOf(category(10, CategoryType.EXPENSE), category(11, CategoryType.EXPENSE))
        val budgets = listOf(
            BudgetEntity(10, 1_234, CarryoverMode.RESET, "2026-05"),
            BudgetEntity(11, 5_601, CarryoverMode.RESET, "2026-05"),
        )
        val transactions = listOf(
            transaction(1, TransactionType.EXPENSE, 99, cash.id, categoryId = 10, date = LocalDate.of(2026, 5, 2)),
            transaction(2, TransactionType.EXPENSE, 1, cash.id, categoryId = 11, date = LocalDate.of(2026, 5, 3)),
        )

        val totals = FinanceMath.budgetTotals(categories, budgets, transactions, YearMonth.of(2026, 5))
        assertEquals(6_835, totals.budgetMinor)
        assertEquals(100, totals.spentMinor)
        assertEquals(100, totals.budgetedSpentMinor)
        assertEquals(6_735, totals.remainingMinor)
    }

    @Test
    fun `adjustments participate in monthly income and expense`() {
        val month = YearMonth.of(2026, 4)
        val transactions = listOf(
            transaction(1, TransactionType.ADJUSTMENT, 1_500, cash.id, date = LocalDate.of(2026, 4, 1)),
            transaction(2, TransactionType.ADJUSTMENT, -700, cash.id, date = LocalDate.of(2026, 4, 2)),
        )
        val totals = FinanceMath.monthlyTotals(transactions, month)
        assertEquals(1_500, totals.incomeMinor)
        assertEquals(700, totals.expenseMinor)
    }

    private fun category(
        id: Long,
        type: CategoryType,
        archived: Boolean = false,
    ) = CategoryEntity(
        id = id,
        name = "Категория $id",
        type = type,
        iconKey = "tag",
        colorArgb = 0xFF000000,
        isArchived = archived,
    )

    private fun transaction(
        id: Long,
        type: TransactionType,
        amount: Long,
        sourceId: Long,
        targetId: Long? = null,
        categoryId: Long? = null,
        date: LocalDate = LocalDate.now(),
    ) = TransactionEntity(
        id = id,
        type = type,
        amountMinor = amount,
        sourceAccountId = sourceId,
        targetAccountId = targetId,
        categoryId = categoryId,
        occurredAt = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
    )
}
