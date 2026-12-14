package com.nsfr.mybalance.drive

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.nsfr.mybalance.data.AppDatabase
import com.nsfr.mybalance.data.FinanceRepository
import com.nsfr.mybalance.data.SettingsRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/** Папки в Drive: «Мои финансы/exports». Создаются приложением, поэтому видны при scope drive.file. */
const val DRIVE_ROOT_FOLDER = "Мои финансы"
const val DRIVE_EXPORT_FOLDER = "exports"

class DriveExportWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val manual = inputData.getBoolean(manualKey, false)
        val outcome = try {
            productionRunner(applicationContext).run(manual = manual, attempt = runAttemptCount)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // Даже запись статуса не удалась (например, DataStore): повторим позже, а не падаем молча.
            DriveRunOutcome.RETRY
        }
        return if (outcome == DriveRunOutcome.RETRY) Result.retry() else Result.success()
    }

    companion object {
        const val manualKey = "manual"

        fun productionRunner(context: Context): DriveExportRunner = DriveExportRunner(
            store = SettingsRepository(context),
            auth = object : DriveAuthorizer {
                override suspend fun authorize(): DriveAuthOutcome = GoogleDriveAuth.authorize(context)
            },
            drive = GoogleDriveClient(),
            loadSnapshot = { FinanceRepository(AppDatabase.get(context)).snapshot() },
        )
    }
}

/**
 * Ставит выгрузки в очередь WorkManager.
 * - Ежедневная периодическая проверка с условием «сеть подключена» (отменяется при выключении автовыгрузки).
 *   Периоды выгружаются при первой проверке после наступления 1-го или 16-го числа, точное время не гарантируется.
 * - Разовые запуски (догонка и «Выгрузить сейчас») стоят в одной цепочке с APPEND, чтобы не выгружать параллельно.
 */
class DriveExportScheduler(private val context: Context) : DriveAutoExportScheduler {
    private val networkConstraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    /** Снимает обе очереди: ежедневную проверку и разовые выгрузки. Нужно при смене или отключении аккаунта. */
    override fun cancelAll() {
        val manager = WorkManager.getInstance(context)
        manager.cancelUniqueWork(dailyWorkName)
        manager.cancelUniqueWork(onceWorkName)
    }

    override fun setAutoEnabled(enabled: Boolean) {
        val manager = WorkManager.getInstance(context)
        if (enabled) {
            val request = PeriodicWorkRequestBuilder<DriveExportWorker>(1, TimeUnit.DAYS)
                .setConstraints(networkConstraints)
                .build()
            manager.enqueueUniquePeriodicWork(dailyWorkName, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            manager.cancelUniqueWork(dailyWorkName)
        }
    }

    /** Догонка: выгрузить все невыгруженные периоды. */
    override fun runCatchUp() = enqueueOnce(manual = false)

    /** Ручной запуск: выгрузить последний завершившийся период. */
    fun runNow() = enqueueOnce(manual = true)

    private fun enqueueOnce(manual: Boolean) {
        val request = OneTimeWorkRequestBuilder<DriveExportWorker>()
            .setConstraints(networkConstraints)
            .setInputData(workDataOf(DriveExportWorker.manualKey to manual))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(onceWorkName, ExistingWorkPolicy.APPEND, request)
    }

    private companion object {
        const val dailyWorkName = "drive-export-daily"
        const val onceWorkName = "drive-export-once"
    }
}
