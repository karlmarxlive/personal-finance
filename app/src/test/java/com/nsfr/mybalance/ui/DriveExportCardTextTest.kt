package com.nsfr.mybalance.ui

import com.nsfr.mybalance.data.DriveSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveExportCardTextTest {
    @Test
    fun `account is shown as connected only when access is confirmed`() {
        assertEquals("Аккаунт Google подключён", driveAccountLine(DriveSettings(connected = true)))
    }

    @Test
    fun `revoked access asks for a new sign in instead of claiming connection`() {
        val line = driveAccountLine(DriveSettings(connected = false, needsSignIn = true))

        assertEquals("Нужен повторный вход в Google: доступ отозван или истёк", line)
    }

    @Test
    fun `never connected account is simply not connected`() {
        assertEquals("Аккаунт Google не подключён", driveAccountLine(DriveSettings()))
    }

    @Test
    fun `status line shows the error text when the last attempt failed`() {
        val line = lastExportLine(
            DriveSettings(lastAttemptAt = 0L, lastError = "Нет связи с Google Drive, повторим позже"),
        )

        assertTrue(line.startsWith("Последняя выгрузка: "))
        assertTrue(line.endsWith("статус: ошибка: Нет связи с Google Drive, повторим позже"))
    }

    @Test
    fun `status line says that nothing was exported yet`() {
        assertEquals("Последняя выгрузка: ещё не выполнялась", lastExportLine(DriveSettings()))
    }
}
