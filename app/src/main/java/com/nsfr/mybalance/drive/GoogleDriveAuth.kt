package com.nsfr.mybalance.drive

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

const val DRIVE_NOT_CONFIGURED_MESSAGE =
    "Google Drive не настроен: нет OAuth-клиента Android для этого пакета и отпечатка SHA-1 (см. docs/google-drive-setup.md)"

/** Тип аккаунтов Google в AccountManager; нужен, чтобы собрать [Account] для отзыва доступа. */
private const val GOOGLE_ACCOUNT_TYPE = "com.google"

sealed interface DriveAuthOutcome {
    /** Есть действующий доступ, [accessToken] годен для вызовов Drive API. */
    data class Authorized(val accessToken: String) : DriveAuthOutcome

    /** Нужно согласие пользователя: запустите [intentSender] через ActivityResult и разберите ответ. */
    data class ConsentRequired(val intentSender: IntentSender) : DriveAuthOutcome

    /** Доступ получить не удалось. [retryable] — стоит ли повторить позже (например, нет сети). */
    data class Failed(val message: String, val retryable: Boolean) : DriveAuthOutcome
}

/**
 * Авторизация через Identity Authorization API (Google Play services) со scope drive.file.
 * Приложению не нужны ни client ID, ни refresh-токен в коде: Google сопоставляет OAuth-клиент типа Android
 * по имени пакета и SHA-1 подписи. Токен короткоживущий, поэтому его запрашивают перед каждой выгрузкой.
 */
object GoogleDriveAuth {
    /**
     * [selectAccount] = true: Play services всегда показывает список аккаунтов, даже если в кэше уже есть выбранный.
     * Так работает явный «Подключить» и «Сменить аккаунт». Фоновая выгрузка вызывает без этого флага и не показывает экран.
     */
    private fun request(selectAccount: Boolean): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
        .apply { if (selectAccount) setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT) }
        .build()

    /** Тихая проверка доступа (фон) или явный вход с выбором аккаунта (кнопки в «Ещё»). */
    suspend fun authorize(context: Context, selectAccount: Boolean = false): DriveAuthOutcome = try {
        toOutcome(Identity.getAuthorizationClient(context).authorize(request(selectAccount)).await())
    } catch (error: ApiException) {
        error.toFailure()
    } catch (error: Exception) {
        DriveAuthOutcome.Failed("Не удалось подключиться к Google Drive: ${error.message}", retryable = true)
    }

    /** Разбор ответа экрана согласия, который запускали по [DriveAuthOutcome.ConsentRequired]. */
    fun fromConsentResult(context: Context, resultCode: Int, data: Intent?): DriveAuthOutcome {
        if (resultCode != Activity.RESULT_OK) {
            return DriveAuthOutcome.Failed("Вход в Google Drive отменён", retryable = false)
        }
        return try {
            toOutcome(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
        } catch (error: ApiException) {
            error.toFailure()
        }
    }

    private fun toOutcome(result: AuthorizationResult): DriveAuthOutcome {
        if (result.hasResolution()) {
            val intentSender = result.pendingIntent?.intentSender
                ?: return DriveAuthOutcome.Failed("Google не вернул экран согласия", retryable = true)
            return DriveAuthOutcome.ConsentRequired(intentSender)
        }
        val token = result.accessToken
            ?: return DriveAuthOutcome.Failed("Google не вернул токен доступа", retryable = true)
        return DriveAuthOutcome.Authorized(token)
    }

    private fun ApiException.toFailure(): DriveAuthOutcome = when (statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR ->
            DriveAuthOutcome.Failed(DRIVE_NOT_CONFIGURED_MESSAGE, retryable = false)
        CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT, CommonStatusCodes.INTERNAL_ERROR ->
            DriveAuthOutcome.Failed("Нет связи с Google, повторим позже", retryable = true)
        else -> DriveAuthOutcome.Failed("Не удалось подключиться к Google Drive (код $statusCode)", retryable = false)
    }
}

/**
 * Очистка и отзыв доступа через Identity Authorization API. Тонкая обёртка: логику вокруг неё тестирует [DriveAccountManager].
 */
class PlayServicesDriveGrants(private val context: Context) : DriveGrants {
    override suspend fun silentToken(): String? =
        (GoogleDriveAuth.authorize(context) as? DriveAuthOutcome.Authorized)?.accessToken

    override suspend fun clearToken(token: String) {
        Identity.getAuthorizationClient(context)
            .clearToken(ClearTokenRequest.builder().setToken(token).build())
            .await()
    }

    override suspend fun revokeAccess(accountEmail: String) {
        val request = RevokeAccessRequest.builder()
            .setScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .setAccount(Account(accountEmail, GOOGLE_ACCOUNT_TYPE))
            .build()
        Identity.getAuthorizationClient(context).revokeAccess(request).await()
    }
}

internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { value -> if (continuation.isActive) continuation.resume(value) }
    addOnFailureListener { error -> if (continuation.isActive) continuation.resumeWith(Result.failure(error)) }
}
