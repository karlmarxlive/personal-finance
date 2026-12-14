package com.nsfr.mybalance.drive

import com.nsfr.mybalance.data.DriveSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Аккаунт Drive и сбрасываемое состояние выгрузки. Реализация — [com.nsfr.mybalance.data.SettingsRepository]. */
interface DriveAccountStore {
    suspend fun readDriveSettings(): DriveSettings

    /** Вход подтверждён: сохраняет e-mail (null, если узнать не удалось), снимает «нужен вход» и прошлую ошибку. */
    suspend fun saveDriveAccount(email: String?)

    /** Очищает всё, что относилось к аккаунту: e-mail, подключение, отметку автовыгрузки и статус последней попытки. */
    suspend fun clearDriveAccount()

    suspend fun setDriveAutoEnabled(value: Boolean)
}

/** Очистка и отзыв доступа в Play services. Реализация — [PlayServicesDriveGrants]. */
interface DriveGrants {
    /** Токен без показа экрана выбора аккаунта; null, если тихо получить нельзя. */
    suspend fun silentToken(): String?

    /** Удаляет токен из кэша Play services. */
    suspend fun clearToken(token: String)

    /** Отзывает доступ приложения к Drive для аккаунта. */
    suspend fun revokeAccess(accountEmail: String)
}

/** Узнать e-mail владельца Drive по токену. Реализация — [GoogleDriveClient]. */
interface DriveAccountLookup {
    fun fetchAccountEmail(accessToken: String): String?
}

/** Управление фоновой автовыгрузкой. Реализация — [DriveExportScheduler]. */
interface DriveAutoExportScheduler {
    fun setAutoEnabled(enabled: Boolean)
    fun cancelAll()
    fun runCatchUp()
}

/**
 * Подключение, смена и отключение аккаунта Drive. Не знает про Activity и Play services напрямую:
 * все внешние вызовы идут через интерфейсы выше, поэтому правила очистки проверяются юнит-тестами.
 */
class DriveAccountManager(
    private val store: DriveAccountStore,
    private val grants: DriveGrants,
    private val lookup: DriveAccountLookup,
    private val scheduler: DriveAutoExportScheduler,
) {
    /**
     * Вход подтверждён: сохраняем аккаунт. Если автовыгрузка включена, ставим её в очередь заново
     * (для старого аккаунта её сняли при смене или отключении) и догоняем периоды для нового.
     */
    suspend fun onAuthorized(accessToken: String) = withContext(Dispatchers.IO) {
        store.saveDriveAccount(emailOf(accessToken))
        if (store.readDriveSettings().autoEnabled) {
            scheduler.setAutoEnabled(true)
            scheduler.runCatchUp()
        }
    }

    /**
     * Смена аккаунта: отзываем доступ старого и очищаем состояние. Автовыгрузка остаётся включённой,
     * её поставят заново, когда войдёт новый аккаунт.
     */
    suspend fun switchAccount() = release(turnAutoExportOff = false)

    /** Отключение: как смена, но автовыгрузку выключаем, потому что выгружать больше некуда. */
    suspend fun disconnect() = release(turnAutoExportOff = true)

    private suspend fun release(turnAutoExportOff: Boolean) = withContext(Dispatchers.IO) {
        // Сначала останавливаем фоновую работу, чтобы она не успела загрузить в аккаунт, который отключаем.
        scheduler.cancelAll()

        val settings = store.readDriveSettings()
        val token = bestEffort { grants.silentToken() }
        val email = settings.accountEmail ?: token?.let { emailOf(it) }
        // Ошибки Play services не должны мешать очистке: даже без отзыва следующий вход показывает выбор аккаунта.
        token?.let { bestEffort { grants.clearToken(it) } }
        email?.let { bestEffort { grants.revokeAccess(it) } }

        store.clearDriveAccount()
        if (turnAutoExportOff) store.setDriveAutoEnabled(false)
    }

    private suspend fun emailOf(accessToken: String): String? = bestEffort { lookup.fetchAccountEmail(accessToken) }

    private suspend fun <T> bestEffort(block: suspend () -> T?): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        null
    }
}
