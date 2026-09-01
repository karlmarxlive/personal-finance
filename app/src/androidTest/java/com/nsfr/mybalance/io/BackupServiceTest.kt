package com.nsfr.mybalance.io

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nsfr.mybalance.data.AccountEntity
import com.nsfr.mybalance.data.AccountType
import com.nsfr.mybalance.data.FinanceSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupServiceTest {
    @Test
    fun backupRoundTripAndWrongPassword() {
        val snapshot = FinanceSnapshot(
            accounts = listOf(AccountEntity(1, "Карта", AccountType.CARD, "card", 123_45, true)),
            categories = emptyList(),
            transactions = emptyList(),
            budgets = emptyList(),
            alerts = emptyList(),
            reminders = emptyList(),
            tilePrompted = true,
        )
        val encrypted = BackupService.encrypt(snapshot, "длинный-пароль".toCharArray())
        val restored = BackupService.decrypt(encrypted, "длинный-пароль".toCharArray())
        assertEquals(snapshot, restored)
        assertThrows(BackupException::class.java) {
            BackupService.decrypt(encrypted, "неверный-пароль".toCharArray())
        }
    }
}
