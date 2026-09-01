package com.nsfr.mybalance.io

import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.AccountType
import com.nsfr.mybalance.data.BudgetAlertEntity
import com.nsfr.mybalance.data.BudgetEntity
import com.nsfr.mybalance.data.CarryoverMode
import com.nsfr.mybalance.data.CategoryEntity
import com.nsfr.mybalance.data.CategoryType
import com.nsfr.mybalance.data.FinanceSnapshot
import com.nsfr.mybalance.data.ReminderEntity
import com.nsfr.mybalance.data.ReminderFrequency
import com.nsfr.mybalance.data.ReminderType
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupServiceRobolectricTest {
    private val snapshot = FinanceSnapshot(
        accounts = listOf(AccountEntity(1, "Карта", AccountType.CARD, "card", 123_45, true)),
        categories = listOf(CategoryEntity(2, "Продукты", CategoryType.EXPENSE, "groceries", 0xFFFFC107)),
        transactions = listOf(
            TransactionEntity(
                id = 3,
                type = TransactionType.EXPENSE,
                amountMinor = 1_234,
                sourceAccountId = 1,
                categoryId = 2,
                occurredAt = 1_700_000_000_000,
                note = "Кафе, \"обед\"\nс коллегой",
            ),
        ),
        budgets = listOf(BudgetEntity(2, 30_000, CarryoverMode.CARRY, "2026-08")),
        alerts = listOf(BudgetAlertEntity(2, "2026-08", 80, 1_700_000_001_000)),
        reminders = listOf(
            ReminderEntity(
                id = 4,
                title = "Купить продукты",
                type = ReminderType.EXPENSE,
                amountMinor = 2_000,
                accountId = 1,
                categoryId = 2,
                frequency = ReminderFrequency.WEEKLY,
                hour = 19,
                minute = 30,
                dayOfWeek = 5,
            ),
        ),
        tilePrompted = true,
    )

    @Test
    fun completeBackupRoundTripPreservesEveryDataset() {
        val encrypted = BackupService.encrypt(snapshot, "длинный-пароль".toCharArray())
        val restored = BackupService.decrypt(encrypted, "длинный-пароль".toCharArray())

        assertEquals(snapshot, restored)
        assertTrue(encrypted.take(10).toByteArray().contentEquals("MYBALANCE1".toByteArray()))
    }

    @Test
    fun wrongPasswordAndDamagedFileAreRejected() {
        val encrypted = BackupService.encrypt(snapshot, "правильный-пароль".toCharArray())
        val damaged = encrypted.copyOf().also { it[it.lastIndex] = (it.last() + 1).toByte() }

        assertThrows(BackupException::class.java) {
            BackupService.decrypt(encrypted, "неверный-пароль".toCharArray())
        }
        assertThrows(BackupException::class.java) {
            BackupService.decrypt(damaged, "правильный-пароль".toCharArray())
        }
        assertThrows(BackupException::class.java) {
            BackupService.decrypt("UNKNOWN".toByteArray(), "пароль".toCharArray())
        }
    }
}
