package com.nsfr.mybalance.drive

import com.nsfr.mybalance.data.DriveSettings
import com.nsfr.mybalance.data.FinanceSnapshot
import com.nsfr.mybalance.io.CsvExporter
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Авторизация для выгрузки: в приложении это [GoogleDriveAuth], в тестах — заглушка. */
interface DriveAuthorizer {
    suspend fun authorize(): DriveAuthOutcome
}

/** Операции с файлами Drive, нужные выгрузке. Реализация — [GoogleDriveClient]. */
interface DriveFiles {
    /** Id вложенной папки по цепочке имён от корня, недостающие папки создаются. */
    fun ensureFolderPath(accessToken: String, names: List<String>): String

    /** Создаёт файл или перезаписывает содержимое файла с тем же именем в папке. */
    fun upsertFile(accessToken: String, folderId: String, name: String, content: ByteArray): String
}

/** Настройки и статус выгрузки, которые меняет раннер. Реализация — [com.nsfr.mybalance.data.SettingsRepository]. */
interface DriveExportStore {
    suspend fun readDriveSettings(): DriveSettings
    suspend fun markDriveConnected()
    suspend fun markDriveSignInRequired()
    suspend fun recordDriveAttempt(period: ExportPeriod?, at: Long, error: String?)
    suspend fun advanceDriveMarker(end: LocalDate)
}

/** Что воркеру делать после попытки: закончить или поставить повтор в WorkManager. */
enum class DriveRunOutcome { DONE, RETRY }

/**
 * Одна попытка выгрузки. Вынесена из воркера, чтобы логику можно было тестировать без WorkManager.
 *
 * Ошибки не пробрасываются наружу: каждая попытка заканчивается записью статуса в [DriveExportStore]
 * (успех или понятный текст ошибки), а решение о повторе возвращается воркеру.
 */
class DriveExportRunner(
    private val store: DriveExportStore,
    private val auth: DriveAuthorizer,
    private val drive: DriveFiles,
    private val loadSnapshot: suspend () -> FinanceSnapshot,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    suspend fun run(manual: Boolean, attempt: Int): DriveRunOutcome = withContext(Dispatchers.IO) {
        // Автоматическая догонка и «Выгрузить сейчас» не должны работать параллельно: иначе возможны дубли папок.
        lock.withLock { runLocked(manual, attempt) }
    }

    private suspend fun runLocked(manual: Boolean, attempt: Int): DriveRunOutcome {
        val settings = store.readDriveSettings()
        if (!manual && !settings.autoEnabled) return DriveRunOutcome.DONE

        val today = LocalDate.now(clock.withZone(zone))
        val periods = if (manual) {
            listOf(ExportPeriods.lastCompleted(today))
        } else {
            ExportPeriods.pending(today, settings.lastExportedPeriodEnd)
        }
        if (periods.isEmpty()) return DriveRunOutcome.DONE

        var current: ExportPeriod? = null
        try {
            val token = when (val outcome = auth.authorize()) {
                is DriveAuthOutcome.Authorized -> outcome.accessToken
                is DriveAuthOutcome.ConsentRequired -> {
                    store.markDriveSignInRequired()
                    fail(null, NEED_SIGN_IN_MESSAGE)
                    return DriveRunOutcome.DONE
                }
                is DriveAuthOutcome.Failed -> {
                    fail(null, outcome.message)
                    return if (outcome.retryable) retryOrGiveUp(attempt) else DriveRunOutcome.DONE
                }
            }

            val folderId = drive.ensureFolderPath(token, listOf(DRIVE_ROOT_FOLDER, DRIVE_EXPORT_FOLDER))
            val snapshot = loadSnapshot()
            for (period in periods) {
                current = period
                val csv = CsvExporter.export(
                    transactions = snapshot.transactions,
                    accounts = snapshot.accounts,
                    categories = snapshot.categories,
                    filter = period.toCsvFilter(zone),
                )
                drive.upsertFile(token, folderId, period.fileName, csv)
                store.markDriveConnected()
                store.recordDriveAttempt(period, clock.millis(), error = null)
                // Отметка двигается только после успешной загрузки, поэтому при сбое следующий запуск повторит период.
                if (!manual) store.advanceDriveMarker(period.end)
            }
            return DriveRunOutcome.DONE
        } catch (error: CancellationException) {
            throw error
        } catch (error: DriveApiException) {
            return handleApiError(error, current, attempt)
        } catch (error: IOException) {
            fail(current, "Нет связи с Google Drive, повторим позже")
            return retryOrGiveUp(attempt)
        } catch (error: Exception) {
            // Например, неожиданный ответ Drive, который не разобрался. Считаем временным сбоем и записываем в статус.
            fail(current, "Непредвиденная ошибка выгрузки (${error.javaClass.simpleName}), повторим позже")
            return retryOrGiveUp(attempt)
        }
    }

    private suspend fun handleApiError(error: DriveApiException, current: ExportPeriod?, attempt: Int): DriveRunOutcome {
        val rateLimited = error.code == 403 && error.reason in RATE_LIMIT_REASONS
        return when {
            rateLimited || error.code == 429 || error.code in 500..599 -> {
                fail(current, "Google Drive временно недоступен: ${error.message}")
                retryOrGiveUp(attempt)
            }
            error.code == 401 || (error.code == 403 && error.reason !in QUOTA_REASONS) -> {
                store.markDriveSignInRequired()
                fail(current, "$ACCESS_REVOKED_MESSAGE (${error.message})")
                DriveRunOutcome.DONE
            }
            else -> {
                fail(current, "Google Drive отклонил запрос: ${error.message}")
                DriveRunOutcome.DONE
            }
        }
    }

    private suspend fun fail(period: ExportPeriod?, message: String) {
        store.recordDriveAttempt(period, clock.millis(), error = message)
    }

    private fun retryOrGiveUp(attempt: Int): DriveRunOutcome =
        if (attempt < MAX_ATTEMPTS) DriveRunOutcome.RETRY else DriveRunOutcome.DONE

    companion object {
        const val MAX_ATTEMPTS = 5
        const val NEED_SIGN_IN_MESSAGE =
            "Нужен вход в Google Drive: нажмите «Подключить Google Drive / войти»"
        const val ACCESS_REVOKED_MESSAGE =
            "доступ к Google Drive отозван или истёк, войдите снова"

        /** Причины 403, которые означают лимит запросов: это временно, поэтому повторяем, а не просим войти. */
        val RATE_LIMIT_REASONS = setOf("userRateLimitExceeded", "rateLimitExceeded", "dailyLimitExceeded")

        /** Причины 403 про место в Drive: входом не исправить, поэтому не просим войти заново. */
        val QUOTA_REASONS = setOf("storageQuotaExceeded", "quotaExceeded")

        private val lock = Mutex()
    }
}
