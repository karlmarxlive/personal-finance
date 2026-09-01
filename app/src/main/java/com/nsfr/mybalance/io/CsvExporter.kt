package com.nsfr.mybalance.io

import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.CategoryEntity
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.TransactionType
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class CsvFilter(
    val fromInclusive: Long? = null,
    val toExclusive: Long? = null,
    val accountId: Long? = null,
    val categoryId: Long? = null,
    val type: TransactionType? = null,
)

object CsvExporter {
    const val SCHEMA_VERSION = 1
    private val formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
    private val header = listOf(
        "id",
        "type",
        "date_time",
        "amount",
        "currency",
        "account",
        "transfer_account",
        "category",
        "note",
    )

    fun export(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        categories: List<CategoryEntity>,
        filter: CsvFilter = CsvFilter(),
    ): ByteArray {
        val accountNames = accounts.associate { it.id to it.name }
        val categoryNames = categories.associate { it.id to it.name }
        val body = buildString {
            appendLine(header.joinToString(",") { escape(it) })
            transactions
                .asSequence()
                .filter { filter.matches(it) }
                .sortedWith(compareBy<TransactionEntity> { it.occurredAt }.thenBy { it.id })
                .forEach { transaction ->
                    val type = when {
                        transaction.type == TransactionType.ADJUSTMENT && transaction.amountMinor >= 0 -> "adjustment_income"
                        transaction.type == TransactionType.ADJUSTMENT -> "adjustment_expense"
                        else -> transaction.type.name.lowercase()
                    }
                    val fields = listOf(
                        transaction.id.toString(),
                        type,
                        formatter.format(
                            Instant.ofEpochMilli(transaction.occurredAt)
                                .atZone(ZoneId.systemDefault()),
                        ),
                        minorToDecimal(kotlin.math.abs(transaction.amountMinor)),
                        "RUB",
                        accountNames[transaction.sourceAccountId].orEmpty(),
                        transaction.targetAccountId?.let(accountNames::get).orEmpty(),
                        transaction.categoryId?.let(categoryNames::get).orEmpty(),
                        transaction.note,
                    )
                    appendLine(fields.joinToString(",") { escape(it) })
                }
        }
        return byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            body.toByteArray(StandardCharsets.UTF_8)
    }

    private fun CsvFilter.matches(transaction: TransactionEntity): Boolean {
        if (fromInclusive != null && transaction.occurredAt < fromInclusive) return false
        if (toExclusive != null && transaction.occurredAt >= toExclusive) return false
        if (accountId != null && transaction.sourceAccountId != accountId && transaction.targetAccountId != accountId) return false
        if (categoryId != null && transaction.categoryId != categoryId) return false
        if (type != null && transaction.type != type) return false
        return true
    }

    private fun minorToDecimal(minor: Long): String =
        BigDecimal.valueOf(minor, 2).toPlainString()

    private fun escape(value: String): String = "\"${value.replace("\"", "\"\"")}\""
}
