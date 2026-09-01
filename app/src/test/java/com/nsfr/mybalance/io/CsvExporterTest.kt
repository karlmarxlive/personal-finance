package com.nsfr.mybalance.io

import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.AccountType
import com.nsfr.mybalance.data.CategoryEntity
import com.nsfr.mybalance.data.CategoryType
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.TransactionType
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExporterTest {
    private val account = AccountEntity(1, "Карта, основная", AccountType.CARD, "card", 0)
    private val category = CategoryEntity(2, "Кафе", CategoryType.EXPENSE, "restaurant", 0xFFFFC107)

    @Test
    fun `csv contains bom escaped text and cyrillic`() {
        val row = TransactionEntity(
            id = 7,
            type = TransactionType.EXPENSE,
            amountMinor = 12_345,
            sourceAccountId = account.id,
            categoryId = category.id,
            occurredAt = 1_700_000_000_000,
            note = "Кофе, \"большой\"\nи десерт",
        )
        val bytes = CsvExporter.export(listOf(row), listOf(account), listOf(category))
        assertTrue(bytes.take(3).toByteArray().contentEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())))
        val text = String(bytes.drop(3).toByteArray(), StandardCharsets.UTF_8)
        assertTrue(text.contains("\"123.45\""))
        assertTrue(text.contains("\"Карта, основная\""))
        assertTrue(text.contains("\"Кофе, \"\"большой\"\"\nи десерт\""))
    }

    @Test
    fun `filters select account category and type`() {
        val expense = TransactionEntity(1, TransactionType.EXPENSE, 100, 1, categoryId = 2, occurredAt = 1000)
        val income = TransactionEntity(2, TransactionType.INCOME, 200, 1, categoryId = 3, occurredAt = 2000)
        val bytes = CsvExporter.export(
            listOf(expense, income),
            listOf(account),
            listOf(category),
            CsvFilter(accountId = 1, categoryId = 2, type = TransactionType.EXPENSE),
        )
        val text = String(bytes, StandardCharsets.UTF_8)
        assertTrue(text.contains("\"1\",\"expense\""))
        assertFalse(text.contains("\"2\",\"income\""))
    }
}
