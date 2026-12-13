package com.nsfr.mybalance.data

import com.nsfr.mybalance.drive.ExportPeriod
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Переходы статуса Drive в настоящем DataStore. Все шаги в одном тесте: DataStore — процессный синглтон,
 * поэтому состояние не сбрасывается между тестами.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsRepositoryDriveTest {
    @Test
    fun `connection state follows sign in, revocation and reconnection`() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        assertFalse(drive(repository).connected)
        assertFalse(drive(repository).needsSignIn)

        repository.markDriveConnected()
        assertTrue(drive(repository).connected)
        assertFalse(drive(repository).needsSignIn)

        repository.recordDriveAttempt(ExportPeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15)), 1L, "старая ошибка")
        repository.markDriveSignInRequired()
        assertFalse("флаг подключения не должен врать после отзыва", drive(repository).connected)
        assertTrue(drive(repository).needsSignIn)

        // Повторная попытка без входа не снимает «нужен вход».
        repository.markDriveSignInRequired()
        assertTrue(drive(repository).needsSignIn)

        repository.markDriveConnected()
        assertTrue(drive(repository).connected)
        assertFalse(drive(repository).needsSignIn)
        assertNull("успешное подключение снимает прошлую ошибку", drive(repository).lastError)
    }

    @Test
    fun `marker only moves forward`() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())

        repository.advanceDriveMarker(LocalDate.of(2026, 12, 15))
        repository.advanceDriveMarker(LocalDate.of(2026, 11, 30))

        assertEquals(LocalDate.of(2026, 12, 15), drive(repository).lastExportedPeriodEnd)
    }

    private suspend fun drive(repository: SettingsRepository) = repository.settings.first().drive
}
