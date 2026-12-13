package com.nsfr.mybalance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    onExportNow: () -> Unit,
) {
    val lastError = drive.lastError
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
                driveAccountLine(drive),
                style = MaterialTheme.typography.bodySmall,
                color = if (drive.needsSignIn) ExpenseRed else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                lastExportLine(drive),
                style = MaterialTheme.typography.bodySmall,
                color = if (lastError != null) ExpenseRed else MaterialTheme.colorScheme.onSurface,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onConnect, Modifier.weight(1f)) { Text("Подключить Google Drive / войти") }
                OutlinedButton(onClick = onExportNow, Modifier.weight(1f)) { Text("Выгрузить сейчас") }
            }
        }
    }
}

private val dateTimeFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.forLanguageTag("ru-RU"))
private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.forLanguageTag("ru-RU"))

/** Состояние аккаунта. «Подключён» только если доступ подтверждён и не отозван. */
internal fun driveAccountLine(drive: DriveSettings): String = when {
    drive.connected -> "Аккаунт Google подключён"
    drive.needsSignIn -> "Нужен повторный вход в Google: доступ отозван или истёк"
    else -> "Аккаунт Google не подключён"
}

internal fun lastExportLine(drive: DriveSettings): String {
    val at = drive.lastAttemptAt ?: return "Последняя выгрузка: ещё не выполнялась"
    val whenText = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(dateTimeFormat)
    val periodText = drive.lastPeriod?.let(::periodLabel) ?: "—"
    val status = drive.lastError?.let { "ошибка: $it" } ?: "успех"
    return "Последняя выгрузка: $whenText, период $periodText, статус: $status"
}

internal fun periodLabel(period: ExportPeriod): String =
    "${period.start.format(dateFormat)}–${period.end.format(dateFormat)}"
