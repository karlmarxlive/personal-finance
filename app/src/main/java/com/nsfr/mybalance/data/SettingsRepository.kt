package com.nsfr.mybalance.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nsfr.mybalance.drive.DriveAccountStore
import com.nsfr.mybalance.drive.DriveExportStore
import com.nsfr.mybalance.drive.ExportPeriod
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

data class UserSettings(
    val tilePrompted: Boolean = false,
    val drive: DriveSettings = DriveSettings(),
)

/** Состояние автовыгрузки CSV в Google Drive. Хранится только на устройстве, в резервную копию не входит. */
data class DriveSettings(
    val autoEnabled: Boolean = false,
    /** E-mail подключённого аккаунта Google; null, если аккаунта нет или узнать его не удалось. */
    val accountEmail: String? = null,
    /** Последний известный результат авторизации: true, если доступ был выдан и не отозван. */
    val connected: Boolean = false,
    /** Доступ был, но Google его отозвал или он истёк (ошибка 401/403 или отказ при тихом входе). */
    val needsSignIn: Boolean = false,
    /** Конец последнего периода, выгруженного автоматически; всё до него включительно уже в Drive. */
    val lastExportedPeriodEnd: LocalDate? = null,
    /** Когда была последняя попытка выгрузки (успешная или нет). */
    val lastAttemptAt: Long? = null,
    /** Период последней попытки; null, если попытка не относилась к периоду (например, вход). */
    val lastPeriod: ExportPeriod? = null,
    /** Текст ошибки последней попытки; null означает успех. */
    val lastError: String? = null,
)

class SettingsRepository(private val context: Context) : DriveExportStore, DriveAccountStore {
    private object Keys {
        val tilePrompted = booleanPreferencesKey("tile_prompted")
        val driveAutoEnabled = booleanPreferencesKey("drive_auto_enabled")
        val driveAccountEmail = stringPreferencesKey("drive_account_email")
        val driveConnected = booleanPreferencesKey("drive_connected")
        val driveNeedsSignIn = booleanPreferencesKey("drive_needs_sign_in")
        val driveLastExportedEnd = stringPreferencesKey("drive_last_exported_end")
        val driveAttemptAt = longPreferencesKey("drive_last_attempt_at")
        val drivePeriodStart = stringPreferencesKey("drive_last_period_start")
        val drivePeriodEnd = stringPreferencesKey("drive_last_period_end")
        val driveError = stringPreferencesKey("drive_last_error")
    }

    val settings: Flow<UserSettings> = context.settingsDataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            UserSettings(
                tilePrompted = preferences[Keys.tilePrompted] ?: false,
                drive = DriveSettings(
                    autoEnabled = preferences[Keys.driveAutoEnabled] ?: false,
                    accountEmail = preferences[Keys.driveAccountEmail],
                    connected = preferences[Keys.driveConnected] ?: false,
                    needsSignIn = preferences[Keys.driveNeedsSignIn] ?: false,
                    lastExportedPeriodEnd = preferences[Keys.driveLastExportedEnd]?.let(::parseDate),
                    lastAttemptAt = preferences[Keys.driveAttemptAt],
                    lastPeriod = preferences[Keys.drivePeriodStart]?.let(::parseDate)?.let { start ->
                        preferences[Keys.drivePeriodEnd]?.let(::parseDate)?.let { end -> ExportPeriod(start, end) }
                    },
                    lastError = preferences[Keys.driveError],
                ),
            )
        }

    suspend fun setTilePrompted(value: Boolean) {
        context.settingsDataStore.edit { it[Keys.tilePrompted] = value }
    }

    override suspend fun setDriveAutoEnabled(value: Boolean) {
        context.settingsDataStore.edit { it[Keys.driveAutoEnabled] = value }
    }

    override suspend fun readDriveSettings(): DriveSettings = settings.first().drive

    override suspend fun saveDriveAccount(email: String?) {
        context.settingsDataStore.edit {
            it[Keys.driveConnected] = true
            it[Keys.driveNeedsSignIn] = false
            it.remove(Keys.driveError)
            if (email != null) it[Keys.driveAccountEmail] = email else it.remove(Keys.driveAccountEmail)
        }
    }

    /**
     * Сброс состояния аккаунта: e-mail, подключение и отметка догонки. Отметку сбрасываем, потому что файлы
     * прошлого аккаунта в Drive нового аккаунта не лежат: новый аккаунт догоняет периоды заново.
     */
    override suspend fun clearDriveAccount() {
        context.settingsDataStore.edit {
            it.remove(Keys.driveAccountEmail)
            it[Keys.driveConnected] = false
            it[Keys.driveNeedsSignIn] = false
            it.remove(Keys.driveLastExportedEnd)
            it.remove(Keys.driveAttemptAt)
            it.remove(Keys.drivePeriodStart)
            it.remove(Keys.drivePeriodEnd)
            it.remove(Keys.driveError)
        }
    }

    /** Доступ подтверждён (вход или успешная загрузка): снимаем «нужен вход» и прошлую ошибку. */
    override suspend fun markDriveConnected() {
        context.settingsDataStore.edit {
            it[Keys.driveConnected] = true
            it[Keys.driveNeedsSignIn] = false
            it.remove(Keys.driveError)
        }
    }

    /**
     * Доступ потерян: подключение снимаем сразу, чтобы флаг не врал. «Нужен повторный вход» ставим только если
     * аккаунт раньше был подключён; если входа никогда не было, это просто «не подключён».
     */
    override suspend fun markDriveSignInRequired() {
        context.settingsDataStore.edit { preferences ->
            val wasConnected = preferences[Keys.driveConnected] ?: false
            val alreadyNeeds = preferences[Keys.driveNeedsSignIn] ?: false
            preferences[Keys.driveConnected] = false
            preferences[Keys.driveNeedsSignIn] = wasConnected || alreadyNeeds
        }
    }

    /** Записывает результат попытки. [period] = null очищает период, [error] = null означает успех. */
    override suspend fun recordDriveAttempt(period: ExportPeriod?, at: Long, error: String?) {
        context.settingsDataStore.edit { preferences ->
            preferences[Keys.driveAttemptAt] = at
            if (period != null) {
                preferences[Keys.drivePeriodStart] = period.start.toString()
                preferences[Keys.drivePeriodEnd] = period.end.toString()
            } else {
                preferences.remove(Keys.drivePeriodStart)
                preferences.remove(Keys.drivePeriodEnd)
            }
            if (error != null) preferences[Keys.driveError] = error else preferences.remove(Keys.driveError)
        }
    }

    /** Двигает отметку автовыгрузки вперёд; назад не двигает. */
    override suspend fun advanceDriveMarker(end: LocalDate) {
        context.settingsDataStore.edit { preferences ->
            val current = preferences[Keys.driveLastExportedEnd]?.let(::parseDate)
            if (current == null || end > current) preferences[Keys.driveLastExportedEnd] = end.toString()
        }
    }

    private fun parseDate(value: String): LocalDate? = runCatching { LocalDate.parse(value) }.getOrNull()
}
