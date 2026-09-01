package com.nsfr.mybalance.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nsfr.mybalance.domain.FinanceMath
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FinanceRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val repository = FinanceRepository(database)

    @After fun close() = database.close()

    @Test
    fun transferAndBalanceCorrectionAreAtomic() = runTest {
        val cashId = repository.createAccount("Наличные", AccountType.CASH, "cash", 10_000, true)
        val cardId = repository.createAccount("Карта", AccountType.CARD, "card", 20_000, false)
        repository.saveTransaction(
            TransactionEntity(
                type = TransactionType.TRANSFER,
                amountMinor = 3_000,
                sourceAccountId = cashId,
                targetAccountId = cardId,
                occurredAt = Instant.now().toEpochMilli(),
            ),
        )
        val first = repository.snapshot()
        val card = first.accounts.first { it.id == cardId }
        repository.updateAccount(card, 25_000)
        val snapshot = repository.snapshot()

        assertEquals(7_000, FinanceMath.balance(snapshot.accounts.first { it.id == cashId }, snapshot.transactions))
        assertEquals(25_000, FinanceMath.balance(snapshot.accounts.first { it.id == cardId }, snapshot.transactions))
        assertEquals(1, snapshot.transactions.count { it.type == TransactionType.ADJUSTMENT })
    }
}
