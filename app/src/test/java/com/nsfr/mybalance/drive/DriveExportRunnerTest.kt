package com.nsfr.mybalance.drive

import android.app.PendingIntent
import android.content.Intent
import com.nsfr.mybalance.data.DriveSettings
import com.nsfr.mybalance.data.FinanceSnapshot
import com.nsfr.mybalance.data.TransactionEntity
import com.nsfr.mybalance.data.TransactionType
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Тесты раннера выгрузки на подменённых Drive, авторизации и настройках. Логика HTTP — в GoogleDriveClientTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DriveExportRunnerTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val store = FakeStore()
    private val drive = FakeDrive()
    private var authOutcome: () -> DriveAuthOutcome = { DriveAuthOutcome.Authorized("token") }
    private var authCalls = 0

    private fun runner(now: String = "2026-12-16T09:00:00"): DriveExportRunner {
        val instant = LocalDateTime.parse(now).atZone(zone).toInstant()
        return DriveExportRunner(
            store = store,
            auth = object : DriveAuthorizer {
                override suspend fun authorize(): DriveAuthOutcome {
                    authCalls++
                    return authOutcome()
                }
            },
            drive = drive,
            loadSnapshot = { snapshot },
            zone = zone,
            clock = Clock.fixed(instant, zone),
        )
    }

    private val snapshot = FinanceSnapshot(
        accounts = emptyList(),
        categories = emptyList(),
        transactions = listOf(
            TransactionEntity(1, TransactionType.EXPENSE, 1_000, 1, occurredAt = at("2026-12-05T12:00:00")),
            TransactionEntity(2, TransactionType.EXPENSE, 2_000, 1, occurredAt = at("2026-12-20T12:00:00")),
        ),
        budgets = emptyList(),
        alerts = emptyList(),
        reminders = emptyList(),
    )

    @Test
    fun `manual run uploads the last completed period and records success`() = runTest {
        val outcome = runner().run(manual = true, attempt = 0)

        assertEquals(DriveRunOutcome.DONE, outcome)
        assertEquals(listOf(DEC_FIRST_HALF.fileName), drive.uploadedNames())
        assertNull(store.settings.lastError)
        assertEquals(DEC_FIRST_HALF, store.settings.lastPeriod)
        assertTrue(store.settings.connected)
        assertNull("ручной запуск не двигает отметку автовыгрузки", store.settings.lastExportedPeriodEnd)
    }

    @Test
    fun `uploads go to the export folder inside the app folder, not to the drive root`() = runTest {
        runner().run(manual = true, attempt = 0)

        assertEquals(listOf(listOf("Мои финансы", "exports")), drive.folderPaths)
        assertEquals(listOf("folder-Мои финансы/exports"), drive.uploadFolderIds)
    }

    @Test
    fun `manual run exports only the transactions of the period`() = runTest {
        runner().run(manual = true, attempt = 0)

        val csv = drive.content(DEC_FIRST_HALF.fileName)
        assertTrue(csv.contains("\"1\",\"expense\""))
        assertFalse(csv.contains("\"2\",\"expense\""))
    }

    @Test
    fun `automatic run catches up every pending period and moves the marker to the last one`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)

        val outcome = runner().run(manual = false, attempt = 0)

        assertEquals(DriveRunOutcome.DONE, outcome)
        assertEquals(
            listOf(
                "my-balance-2026-10-16_2026-10-31.csv",
                "my-balance-2026-11-01_2026-11-15.csv",
                "my-balance-2026-11-16_2026-11-30.csv",
                "my-balance-2026-12-01_2026-12-15.csv",
            ),
            drive.uploadedNames(),
        )
        assertEquals(LocalDate.of(2026, 12, 15), store.settings.lastExportedPeriodEnd)
        assertNull(store.settings.lastError)
    }

    @Test
    fun `automatic run does nothing while auto export is off`() = runTest {
        store.settings = DriveSettings(autoEnabled = false)

        assertEquals(DriveRunOutcome.DONE, runner().run(manual = false, attempt = 0))

        assertEquals(0, authCalls)
        assertTrue(drive.uploadedNames().isEmpty())
    }

    @Test
    fun `automatic run with nothing pending does not touch google at all`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true, lastExportedPeriodEnd = LocalDate.of(2026, 12, 15))

        assertEquals(DriveRunOutcome.DONE, runner().run(manual = false, attempt = 0))

        assertEquals(0, authCalls)
    }

    @Test
    fun `401 asks to sign in again, marks the account disconnected and does not retry`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)
        drive.failWith = { DriveApiException(401, "Invalid Credentials") }

        val outcome = runner().run(manual = false, attempt = 0)

        assertEquals(DriveRunOutcome.DONE, outcome)
        assertFalse(store.settings.connected)
        assertTrue(store.settings.needsSignIn)
        assertTrue(store.settings.lastError!!.contains("войдите снова"))
        assertTrue(drive.uploadedNames().isEmpty())
    }

    @Test
    fun `403 without a rate limit reason asks to sign in again`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)
        drive.failWith = { DriveApiException(403, "Insufficient Permission", reason = "insufficientPermissions") }

        assertEquals(DriveRunOutcome.DONE, runner().run(manual = false, attempt = 0))

        assertFalse(store.settings.connected)
        assertTrue(store.settings.needsSignIn)
    }

    @Test
    fun `403 rate limit is retried later and does not ask to sign in`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)
        drive.failWith = { DriveApiException(403, "User Rate Limit Exceeded", reason = "userRateLimitExceeded") }

        assertEquals(DriveRunOutcome.RETRY, runner().run(manual = false, attempt = 0))

        assertTrue(store.settings.connected)
        assertFalse(store.settings.needsSignIn)
        assertTrue(store.settings.lastError!!.contains("временно недоступен"))
    }

    @Test
    fun `403 about storage quota is reported without asking to sign in`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)
        drive.failWith = { DriveApiException(403, "Storage quota exceeded", reason = "storageQuotaExceeded") }

        assertEquals(DriveRunOutcome.DONE, runner().run(manual = false, attempt = 0))

        assertTrue(store.settings.connected)
        assertFalse(store.settings.needsSignIn)
        assertTrue(store.settings.lastError!!.contains("отклонил запрос"))
    }

    @Test
    fun `429 is retried later and keeps the marker where it was`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)
        drive.failWith = { DriveApiException(429, "Too many requests") }

        assertEquals(DriveRunOutcome.RETRY, runner().run(manual = false, attempt = 0))

        assertNull(store.settings.lastExportedPeriodEnd)
        assertTrue(store.settings.lastError!!.contains("временно недоступен"))
    }

    @Test
    fun `server errors are retried later`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)
        drive.failWith = { DriveApiException(503, "Backend Error") }

        assertEquals(DriveRunOutcome.RETRY, runner().run(manual = false, attempt = 0))
        assertEquals(DriveRunOutcome.RETRY, runner().run(manual = false, attempt = 1))
    }

    @Test
    fun `retries stop after the maximum number of attempts but the error stays in the status`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)
        drive.failWith = { DriveApiException(500, "Internal error") }

        val outcome = runner().run(manual = false, attempt = DriveExportRunner.MAX_ATTEMPTS)

        assertEquals(DriveRunOutcome.DONE, outcome)
        assertTrue(store.settings.lastError!!.contains("временно недоступен"))
    }

    @Test
    fun `network failure is retried later`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)
        drive.failWith = { java.io.IOException("unreachable") }

        assertEquals(DriveRunOutcome.RETRY, runner().run(manual = false, attempt = 0))
        assertTrue(store.settings.lastError!!.contains("Нет связи"))
    }

    @Test
    fun `unexpected exception is written to the status instead of crashing`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)
        drive.failWith = { IllegalStateException("Unexpected JSON") }

        val outcome = runner().run(manual = false, attempt = 0)

        assertEquals(DriveRunOutcome.RETRY, outcome)
        assertTrue(store.settings.lastError!!.contains("IllegalStateException"))
    }

    @Test
    fun `a missing google setup is reported once and not retried`() = runTest {
        store.settings = DriveSettings(autoEnabled = true)
        authOutcome = { DriveAuthOutcome.Failed(DRIVE_NOT_CONFIGURED_MESSAGE, retryable = false) }

        assertEquals(DriveRunOutcome.DONE, runner().run(manual = true, attempt = 0))

        assertEquals(DRIVE_NOT_CONFIGURED_MESSAGE, store.settings.lastError)
        assertFalse(store.settings.connected)
        assertFalse(store.settings.needsSignIn)
        assertTrue(drive.uploadedNames().isEmpty())
    }

    @Test
    fun `auth network failure is retried later`() = runTest {
        store.settings = DriveSettings(autoEnabled = true)
        authOutcome = { DriveAuthOutcome.Failed("Нет связи с Google, повторим позже", retryable = true) }

        assertEquals(DriveRunOutcome.RETRY, runner().run(manual = true, attempt = 0))
    }

    @Test
    fun `consent needed in background asks to sign in and does not upload`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)
        authOutcome = {
            val context = RuntimeEnvironment.getApplication()
            val sender = PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE).intentSender
            DriveAuthOutcome.ConsentRequired(sender)
        }

        assertEquals(DriveRunOutcome.DONE, runner().run(manual = false, attempt = 0))

        assertFalse(store.settings.connected)
        assertTrue(store.settings.needsSignIn)
        assertEquals(DriveExportRunner.NEED_SIGN_IN_MESSAGE, store.settings.lastError)
        assertTrue(drive.uploadedNames().isEmpty())
    }

    @Test
    fun `partial failure keeps the marker at the last uploaded period and the next run finishes the rest`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = true)
        drive.failWith = { name ->
            if (name == DEC_FIRST_HALF.fileName) DriveApiException(500, "Backend Error") else null
        }

        assertEquals(DriveRunOutcome.RETRY, runner().run(manual = false, attempt = 0))

        assertEquals(LocalDate.of(2026, 11, 30), store.settings.lastExportedPeriodEnd)
        assertEquals(DEC_FIRST_HALF, store.settings.lastPeriod)
        assertTrue(store.settings.lastError!!.contains("временно недоступен"))
        assertEquals(3, drive.uploadedNames().size)

        drive.failWith = { null }
        assertEquals(DriveRunOutcome.DONE, runner().run(manual = false, attempt = 1))

        assertEquals(LocalDate.of(2026, 12, 15), store.settings.lastExportedPeriodEnd)
        assertNull(store.settings.lastError)
        // Уже выгруженные периоды не выгружаются повторно: всего по одному разу на каждый период.
        assertEquals(4, drive.uploadedNames().size)
        assertEquals(4, drive.uploadedNames().toSet().size)
    }

    @Test
    fun `repeated run of the same period updates the file instead of adding another one`() = runTest {
        runner().run(manual = true, attempt = 0)
        runner().run(manual = true, attempt = 0)

        assertEquals(setOf(DEC_FIRST_HALF.fileName), drive.files.keys)
        assertEquals(2, drive.uploads)
        assertTrue(drive.content(DEC_FIRST_HALF.fileName).contains("\"1\",\"expense\""))
    }

    @Test
    fun `a successful connection clears the previous sign in problem`() = runTest {
        store.settings = DriveSettings(autoEnabled = true, connected = false, needsSignIn = true, lastError = "старое")

        runner().run(manual = true, attempt = 0)

        assertTrue(store.settings.connected)
        assertFalse(store.settings.needsSignIn)
        assertNull(store.settings.lastError)
    }

    private fun at(localDateTime: String): Long =
        LocalDateTime.parse(localDateTime).atZone(zone).toInstant().toEpochMilli()

    private companion object {
        val DEC_FIRST_HALF = ExportPeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 15))
    }
}

private class FakeStore : DriveExportStore {
    var settings = DriveSettings()

    override suspend fun readDriveSettings(): DriveSettings = settings

    override suspend fun markDriveConnected() {
        settings = settings.copy(connected = true, needsSignIn = false, lastError = null)
    }

    override suspend fun markDriveSignInRequired() {
        settings = settings.copy(connected = false, needsSignIn = settings.connected || settings.needsSignIn)
    }

    override suspend fun recordDriveAttempt(period: ExportPeriod?, at: Long, error: String?) {
        settings = settings.copy(lastAttemptAt = at, lastPeriod = period, lastError = error)
    }

    override suspend fun advanceDriveMarker(end: LocalDate) {
        val current = settings.lastExportedPeriodEnd
        if (current == null || end > current) settings = settings.copy(lastExportedPeriodEnd = end)
    }
}

/** Имитация Drive: файлы по имени в одной папке, как при upsert в [GoogleDriveClient]. */
private class FakeDrive : DriveFiles {
    val files = linkedMapOf<String, String>()
    var uploads = 0
    private val uploadedNames = mutableListOf<String>()

    /** Что бросить при загрузке файла с данным именем; null — загрузка проходит. */
    var failWith: (String) -> Throwable? = { null }

    fun uploadedNames(): List<String> = uploadedNames.toList()

    fun content(name: String): String = files.getValue(name)

    /** Пути папок, которые раннер запросил, и папка, в которую ушла каждая загрузка. */
    val folderPaths = mutableListOf<List<String>>()
    val uploadFolderIds = mutableListOf<String>()

    override fun ensureFolderPath(accessToken: String, names: List<String>): String {
        folderPaths += names
        return "folder-" + names.joinToString("/")
    }

    override fun upsertFile(accessToken: String, folderId: String, name: String, content: ByteArray): String {
        failWith(name)?.let { throw it }
        uploads++
        uploadedNames += name
        uploadFolderIds += folderId
        files[name] = String(content, Charsets.UTF_8)
        return name
    }
}
