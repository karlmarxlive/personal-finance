package com.nsfr.mybalance.domain

import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.AccountType
import com.nsfr.mybalance.data.BudgetEntity
import com.nsfr.mybalance.data.CarryoverMode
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
