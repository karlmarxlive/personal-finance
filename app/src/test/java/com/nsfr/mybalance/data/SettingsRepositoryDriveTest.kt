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
        // DataStore общий для всех тестов класса: начинаем с чистого состояния аккаунта.
        repository.clearDriveAccount()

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

    @Test
    fun `saving an account keeps its email and clearing it resets the whole account state`() = runBlocking {
        val repository = SettingsRepository(RuntimeEnvironment.getApplication())
        repository.clearDriveAccount()

        repository.setDriveAutoEnabled(true)
        repository.saveDriveAccount("me@example.com")
        repository.advanceDriveMarker(LocalDate.of(2026, 12, 15))

        drive(repository).let { saved ->
            assertEquals("me@example.com", saved.accountEmail)
            assertTrue(saved.connected)
            assertFalse(saved.needsSignIn)
            assertEquals(LocalDate.of(2026, 12, 15), saved.lastExportedPeriodEnd)
        }

        repository.recordDriveAttempt(ExportPeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15)), 1L, "ошибка")
        assertEquals("ошибка", drive(repository).lastError)

        repository.clearDriveAccount()

        drive(repository).let { cleared ->
            assertNull(cleared.accountEmail)
            assertFalse(cleared.connected)
            assertFalse(cleared.needsSignIn)
            assertNull(cleared.lastExportedPeriodEnd)
            assertNull(cleared.lastAttemptAt)
            assertNull(cleared.lastPeriod)
            assertNull(cleared.lastError)
            assertTrue("очистка аккаунта не выключает автовыгрузку", cleared.autoEnabled)
        }
    }

    private suspend fun drive(repository: SettingsRepository) = repository.settings.first().drive
}
