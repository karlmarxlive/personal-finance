package com.nsfr.mybalance.drive

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

const val DRIVE_NOT_CONFIGURED_MESSAGE =
    "Google Drive не настроен: нет OAuth-клиента Android для этого пакета и отпечатка SHA-1 (см. docs/google-drive-setup.md)"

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
    private fun request(): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
        .build()

    /** Тихая проверка доступа. Для уже выданного согласия UI не понадобится. */
    suspend fun authorize(context: Context): DriveAuthOutcome = try {
        toOutcome(Identity.getAuthorizationClient(context).authorize(request()).await())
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

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { value -> if (continuation.isActive) continuation.resume(value) }
        addOnFailureListener { error -> if (continuation.isActive) continuation.resumeWith(Result.failure(error)) }
    }
}
