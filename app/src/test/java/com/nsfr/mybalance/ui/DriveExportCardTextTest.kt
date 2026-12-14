package com.nsfr.mybalance.ui

import com.nsfr.mybalance.data.DriveSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveExportCardTextTest {
    @Test
    fun `connected account with a known email shows that email`() {
        val state = driveAccountUi(DriveSettings(connected = true, accountEmail = "me@example.com"))

        assertEquals(DriveAccountUi.Connected("me@example.com"), state)
    }

    @Test
    fun `connected account whose email is unknown is still shown as connected`() {
        assertEquals(DriveAccountUi.Connected(null), driveAccountUi(DriveSettings(connected = true)))
    }

    @Test
    fun `revoked access asks for a new sign in instead of claiming connection`() {
        val state = driveAccountUi(DriveSettings(connected = false, needsSignIn = true, accountEmail = "me@example.com"))

        assertEquals(DriveAccountUi.NeedsSignIn("me@example.com"), state)
    }

    @Test
    fun `never connected account is simply not connected`() {
        assertEquals(DriveAccountUi.NotConnected, driveAccountUi(DriveSettings()))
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
