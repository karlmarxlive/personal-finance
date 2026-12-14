package com.nsfr.mybalance.domain

import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.BudgetEntity
import com.nsfr.mybalance.data.BudgetStatus
import com.nsfr.mybalance.data.BudgetTotals
import com.nsfr.mybalance.data.CarryoverMode
import com.nsfr.mybalance.data.CategoryEntity
import com.nsfr.mybalance.data.CategoryTotal
import com.nsfr.mybalance.data.CategoryType
import com.nsfr.mybalance.data.MonthTotal
import com.nsfr.mybalance.data.MonthlyTotals
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.TransactionType
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

object FinanceMath {
    fun balance(account: AccountEntity, transactions: List<TransactionEntity>): Long {
        return account.initialBalanceMinor + transactions.sumOf { effectOnAccount(it, account.id) }
    }

    fun effectOnAccount(transaction: TransactionEntity, accountId: Long): Long = when (transaction.type) {
        TransactionType.EXPENSE -> if (transaction.sourceAccountId == accountId) -transaction.amountMinor else 0
        TransactionType.INCOME -> if (transaction.sourceAccountId == accountId) transaction.amountMinor else 0
        TransactionType.ADJUSTMENT -> if (transaction.sourceAccountId == accountId) transaction.amountMinor else 0
        TransactionType.TRANSFER -> when (accountId) {
            transaction.sourceAccountId -> -transaction.amountMinor
            transaction.targetAccountId -> transaction.amountMinor
            else -> 0
        }
    }

    fun monthlyTotals(transactions: List<TransactionEntity>, month: YearMonth): MonthlyTotals {
        val inMonth = transactions.filter { monthOf(it.occurredAt) == month }
        val income = inMonth.sumOf {
            when (it.type) {
                TransactionType.INCOME -> it.amountMinor
                TransactionType.ADJUSTMENT -> it.amountMinor.coerceAtLeast(0)
                else -> 0
            }
        }
        val expense = inMonth.sumOf {
            when (it.type) {
                TransactionType.EXPENSE -> it.amountMinor
                TransactionType.ADJUSTMENT -> (-it.amountMinor).coerceAtLeast(0)
                else -> 0
            }
        }
        return MonthlyTotals(incomeMinor = income, expenseMinor = expense)
    }

    fun categoryExpenses(transactions: List<TransactionEntity>, month: YearMonth): List<CategoryTotal> =
        transactions
            .asSequence()
            .filter { it.type == TransactionType.EXPENSE && it.categoryId != null && monthOf(it.occurredAt) == month }
            .groupBy { requireNotNull(it.categoryId) }
            .map { (categoryId, rows) -> CategoryTotal(categoryId, rows.sumOf { it.amountMinor }) }
            .sortedByDescending { it.amountMinor }

    fun monthlySeries(transactions: List<TransactionEntity>, endMonth: YearMonth, count: Int): List<MonthTotal> =
        (count - 1 downTo 0).map { offset ->
            val month = endMonth.minusMonths(offset.toLong())
            val totals = monthlyTotals(transactions, month)
            MonthTotal(month.toString(), totals.incomeMinor, totals.expenseMinor)
        }

    fun budgetStatus(
        budget: BudgetEntity,
        month: YearMonth,
        transactions: List<TransactionEntity>,
    ): BudgetStatus {
        val created = YearMonth.parse(budget.createdMonth)
        if (month < created) {
            return BudgetStatus(budget, 0, 0, 0, 0f)
        }

        var cursor = created
        var carry = 0L
        var effective = budget.monthlyLimitMinor
        var spent = 0L
        while (cursor <= month) {
            effective = budget.monthlyLimitMinor + if (budget.carryoverMode == CarryoverMode.CARRY) carry else 0L
            spent = categorySpend(transactions, budget.categoryId, cursor)
            carry = effective - spent
            cursor = cursor.plusMonths(1)
        }
        val progress = if (effective <= 0L) {
            if (spent > 0L) 1f else 0f
        } else {
            spent.toFloat() / effective.toFloat()
        }
        return BudgetStatus(budget, effective, spent, effective - spent, progress)
    }

    /** Категории, которые показывает вкладка «Бюджеты»: не архивные расходные. По ним считаются и итоги. */
    fun budgetCategories(categories: List<CategoryEntity>): List<CategoryEntity> =
        categories.filter { !it.isArchived && it.type == CategoryType.EXPENSE }

    /**
     * Итоги вкладки «Бюджеты» за месяц, только по видимым категориям (см. [budgetCategories]):
     * - бюджет — сумма эффективных лимитов с учётом переноса остатка;
     * - траты — расходы месяца по всем видимым категориям, в том числе без лимита;
     * - траты по категориям с лимитом — от них считается остаток.
     */
    fun budgetTotals(
        categories: List<CategoryEntity>,
        budgets: List<BudgetEntity>,
        transactions: List<TransactionEntity>,
        month: YearMonth,
    ): BudgetTotals {
        val visibleIds = budgetCategories(categories).mapTo(hashSetOf()) { it.id }
        val statuses = budgets
            .filter { it.categoryId in visibleIds }
            .map { budgetStatus(it, month, transactions) }
        val spentMinor = categoryExpenses(transactions, month)
            .filter { it.categoryId in visibleIds }
            .sumOf { it.amountMinor }
        return BudgetTotals(
            budgetMinor = statuses.sumOf { it.effectiveLimitMinor },
            spentMinor = spentMinor,
            budgetedSpentMinor = statuses.sumOf { it.spentMinor },
        )
    }

    fun categorySpend(transactions: List<TransactionEntity>, categoryId: Long, month: YearMonth): Long =
        transactions.sumOf {
            if (it.type == TransactionType.EXPENSE && it.categoryId == categoryId && monthOf(it.occurredAt) == month) {
                it.amountMinor
            } else {
                0L
            }
        }

    /**
     * Траты категории за месяц — ровно те операции, что входят в [categorySpend] и в «Потрачено» карточки бюджета.
     * Порядок входного списка сохраняется, поэтому лента совпадает с лентой вкладки «Лента».
     */
    fun categoryTransactions(
        transactions: List<TransactionEntity>,
        categoryId: Long,
        month: YearMonth,
    ): List<TransactionEntity> = transactions.filter {
        it.type == TransactionType.EXPENSE && it.categoryId == categoryId && monthOf(it.occurredAt) == month
    }

    fun validateTransaction(transaction: TransactionEntity) {
        require(transaction.sourceAccountId > 0) { "Не выбран счёт" }
        when (transaction.type) {
            TransactionType.EXPENSE, TransactionType.INCOME -> {
                require(transaction.amountMinor > 0) { "Сумма должна быть больше нуля" }
                require(transaction.categoryId != null) { "Не выбрана категория" }
                require(transaction.targetAccountId == null) { "Для операции указан лишний целевой счёт" }
            }
            TransactionType.TRANSFER -> {
                require(transaction.amountMinor > 0) { "Сумма должна быть больше нуля" }
                require(transaction.targetAccountId != null) { "Не выбран целевой счёт" }
                require(transaction.targetAccountId != transaction.sourceAccountId) { "Нельзя перевести деньги на тот же счёт" }
                require(transaction.categoryId == null) { "У перевода не должно быть категории" }
            }
            TransactionType.ADJUSTMENT -> {
                require(transaction.amountMinor != 0L) { "Корректировка не может быть нулевой" }
                require(transaction.targetAccountId == null && transaction.categoryId == null) {
                    "У корректировки не должно быть категории или целевого счёта"
                }
            }
        }
    }

    fun monthOf(epochMillis: Long): YearMonth = YearMonth.from(
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()),
    )
}
