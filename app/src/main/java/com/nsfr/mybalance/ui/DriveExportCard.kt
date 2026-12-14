package com.nsfr.mybalance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nsfr.mybalance.R
import com.nsfr.mybalance.data.DriveSettings
import com.nsfr.mybalance.drive.ExportPeriod
import com.nsfr.mybalance.ui.theme.ExpenseRed
import com.nsfr.mybalance.ui.theme.SurfaceRaised
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DriveExportCard(
    drive: DriveSettings,
    onAutoChange: (Boolean) -> Unit,
    onConnect: () -> Unit,
    onSwitchAccount: () -> Unit,
    onDisconnect: () -> Unit,
    onExportNow: () -> Unit,
) {
    val account = driveAccountUi(drive)
    val lastError = drive.lastError
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) }

    Card(colors = CardDefaults.cardColors(containerColor = SurfaceRaised)) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Автовыгрузка в Google Drive", fontWeight = FontWeight.SemiBold)
                    Text(
                        "CSV за прошедшую половину месяца. Выгрузка идёт при первой проверке после 1-го или 16-го числа, а не в точное время.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = drive.autoEnabled, onCheckedChange = onAutoChange)
            }
            Text(
                "При первом включении догоняются пропущенные периоды за 60 дней (до 5 файлов).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                accountText(account),
                style = MaterialTheme.typography.bodySmall,
                color = if (account is DriveAccountUi.NeedsSignIn) ExpenseRed else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                lastExportLine(drive),
                style = MaterialTheme.typography.bodySmall,
                color = if (lastError != null) ExpenseRed else MaterialTheme.colorScheme.onSurface,
            )
            when (account) {
                is DriveAccountUi.NotConnected -> OutlinedButton(onClick = onConnect, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.drive_connect))
                }
                is DriveAccountUi.NeedsSignIn -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onConnect, Modifier.weight(1f)) { Text(stringResource(R.string.drive_sign_in_again)) }
                    OutlinedButton(onClick = { confirmDisconnect = true }, Modifier.weight(1f)) {
                        Text(stringResource(R.string.drive_disconnect))
                    }
                }
                is DriveAccountUi.Connected -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onSwitchAccount, Modifier.weight(1f)) { Text(stringResource(R.string.drive_switch_account)) }
                    OutlinedButton(onClick = { confirmDisconnect = true }, Modifier.weight(1f)) {
                        Text(stringResource(R.string.drive_disconnect))
                    }
                }
            }
            OutlinedButton(onClick = onExportNow, Modifier.fillMaxWidth()) { Text(stringResource(R.string.drive_export_now)) }
        }
    }

    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text(stringResource(R.string.drive_disconnect_title)) },
            text = { Text(stringResource(R.string.drive_disconnect_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDisconnect = false
                    onDisconnect()
                }) { Text(stringResource(R.string.drive_disconnect)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisconnect = false }) { Text(stringResource(R.string.drive_cancel)) }
            },
        )
    }
}

/** Состояние аккаунта на экране. Выбирается только по сохранённым настройкам, без Android-ресурсов. */
internal sealed interface DriveAccountUi {
    object NotConnected : DriveAccountUi

    /** Доступ подтверждён и не отозван. [email] неизвестен, если Drive не ответил при входе. */
    data class Connected(val email: String?) : DriveAccountUi

    /** Доступ был, но Google его отозвал или он истёк. */
    data class NeedsSignIn(val email: String?) : DriveAccountUi
}

internal fun driveAccountUi(drive: DriveSettings): DriveAccountUi = when {
    drive.connected -> DriveAccountUi.Connected(drive.accountEmail)
    drive.needsSignIn -> DriveAccountUi.NeedsSignIn(drive.accountEmail)
    else -> DriveAccountUi.NotConnected
}

@Composable
private fun accountText(account: DriveAccountUi): String = when (account) {
    is DriveAccountUi.NotConnected -> stringResource(R.string.drive_account_not_connected)
    is DriveAccountUi.Connected -> account.email
        ?.let { stringResource(R.string.drive_account_connected_email, it) }
        ?: stringResource(R.string.drive_account_connected)
    is DriveAccountUi.NeedsSignIn -> stringResource(R.string.drive_account_needs_sign_in)
}

private val dateTimeFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.forLanguageTag("ru-RU"))
private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.forLanguageTag("ru-RU"))

internal fun lastExportLine(drive: DriveSettings): String {
    val at = drive.lastAttemptAt ?: return "Последняя выгрузка: ещё не выполнялась"
    val whenText = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(dateTimeFormat)
    val periodText = drive.lastPeriod?.let(::periodLabel) ?: "—"
    val status = drive.lastError?.let { "ошибка: $it" } ?: "успех"
    return "Последняя выгрузка: $whenText, период $periodText, статус: $status"
}

internal fun periodLabel(period: ExportPeriod): String =
    "${period.start.format(dateFormat)}–${period.end.format(dateFormat)}"
