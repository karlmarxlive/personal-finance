package com.nsfr.mybalance

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.nsfr.mybalance.drive.DriveAccountManager
import com.nsfr.mybalance.drive.DriveAuthOutcome
import com.nsfr.mybalance.drive.DriveExportScheduler
import com.nsfr.mybalance.drive.GoogleDriveAuth
import com.nsfr.mybalance.drive.GoogleDriveClient
import com.nsfr.mybalance.drive.PlayServicesDriveGrants
import com.nsfr.mybalance.io.CsvFilter
import com.nsfr.mybalance.system.QuickAddTileService
import com.nsfr.mybalance.system.ReminderScheduler
import com.nsfr.mybalance.ui.FinanceViewModel
import com.nsfr.mybalance.ui.MyBalanceApp
import com.nsfr.mybalance.ui.QuickAddRequest
import com.nsfr.mybalance.ui.theme.MyBalanceTheme
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val applicationContainer get() = application as MyBalanceApplication
    private val viewModel: FinanceViewModel by viewModels {
        val driveScheduler = DriveExportScheduler(this)
        FinanceViewModel.Factory(
            applicationContainer.financeRepository,
            applicationContainer.settingsRepository,
            ReminderScheduler(this),
            driveScheduler,
            DriveAccountManager(
                store = applicationContainer.settingsRepository,
                grants = PlayServicesDriveGrants(this),
                lookup = GoogleDriveClient(),
                scheduler = driveScheduler,
            ),
        )
    }

    private var pendingWrite by mutableStateOf<PendingWrite?>(null)
    private var restoreBytes by mutableStateOf<ByteArray?>(null)
    private var quickAddRequest by mutableStateOf<QuickAddRequest?>(null)

    private val saveCsvDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val pending = pendingWrite
        if (uri != null && pending != null) {
            contentResolver.openOutputStream(uri)?.use { it.write(pending.bytes) }
        }
        pendingWrite = null
    }

    private val saveBackupDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pending = pendingWrite
        if (uri != null && pending != null) {
            contentResolver.openOutputStream(uri)?.use { it.write(pending.bytes) }
        }
        pendingWrite = null
    }

    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        restoreBytes = uri?.let { selected -> contentResolver.openInputStream(selected)?.use { it.readBytes() } }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val driveConsent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        lifecycleScope.launch {
            when (val outcome = GoogleDriveAuth.fromConsentResult(this@MainActivity, result.resultCode, result.data)) {
                is DriveAuthOutcome.Authorized -> viewModel.onDriveAuthorized(outcome.accessToken)
                is DriveAuthOutcome.Failed -> viewModel.onDriveError(outcome.message)
                is DriveAuthOutcome.ConsentRequired -> viewModel.onDriveError("Не удалось завершить вход в Google Drive")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            MyBalanceTheme {
                MyBalanceApp(
                    state = state,
                    viewModel = viewModel,
                    quickAddRequest = quickAddRequest,
                    onQuickAddConsumed = { quickAddRequest = null },
                    onSaveCsv = { filter -> saveCsv(filter) },
                    onShareCsv = { filter -> shareCsv(filter) },
                    onCreateBackup = { password -> createBackup(password) },
                    onChooseBackup = { openBackup.launch(arrayOf("application/octet-stream", "application/*")) },
                    restoreBytes = restoreBytes,
                    onRestore = { password, done -> restore(password, done) },
                    onRestoreDismiss = { restoreBytes = null },
                    onRequestTile = { requestQuickSettingsTile() },
                    onRequestNotificationPermission = { requestNotificationPermission() },
                    onConnectDrive = { connectDrive() },
                    onSwitchDriveAccount = { switchDriveAccount() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(extraQuickAdd, false) == true) {
            quickAddRequest = QuickAddRequest(intent.getLongExtra(extraReminderId, 0L).takeIf { it != 0L })
            intent.removeExtra(extraQuickAdd)
            intent.removeExtra(extraReminderId)
        }
    }

    private fun saveCsv(filter: CsvFilter) {
        val bytes = viewModel.createCsv(filter)
        val name = "my-balance-${timestamp()}.csv"
        pendingWrite = PendingWrite(bytes, name)
        saveCsvDocument.launch(name)
    }

    private fun shareCsv(filter: CsvFilter) {
        val directory = File(cacheDir, "exports").apply { mkdirs() }
        val file = File(directory, "my-balance-${timestamp()}.csv")
        file.writeBytes(viewModel.createCsv(filter))
        val uri: Uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Отправить CSV"))
    }

    private fun createBackup(password: CharArray) {
        viewModel.createBackup(password) { result ->
            result.onSuccess { bytes ->
                val name = "my-balance-backup-${timestamp()}.mbak"
                pendingWrite = PendingWrite(bytes, name)
                saveBackupDocument.launch(name)
            }
        }
    }

    private fun restore(password: CharArray, done: (Result<Unit>) -> Unit) {
        val bytes = restoreBytes ?: return
        viewModel.restoreBackup(bytes, password) { result ->
            if (result.isSuccess) restoreBytes = null
            done(result)
        }
    }

    private fun requestQuickSettingsTile() {
        val manager = getSystemService(StatusBarManager::class.java)
        manager.requestAddTileService(
            ComponentName(this, QuickAddTileService::class.java),
            getString(R.string.tile_label),
            Icon.createWithResource(this, R.drawable.ic_tile_add_expense),
            mainExecutor,
        ) { }
        viewModel.setTilePrompted()
    }

    /** Смена аккаунта: сначала отзываем и очищаем старый доступ, и только потом показываем выбор аккаунта. */
    private fun switchDriveAccount() {
        viewModel.switchDriveAccount { connectDrive() }
    }

    /** Явный вход: всегда показываем выбор аккаунта, иначе Play services может тихо взять прошлый. */
    private fun connectDrive() {
        lifecycleScope.launch {
            when (val outcome = GoogleDriveAuth.authorize(this@MainActivity, selectAccount = true)) {
                is DriveAuthOutcome.Authorized -> viewModel.onDriveAuthorized(outcome.accessToken)
                is DriveAuthOutcome.ConsentRequired -> driveConsent.launch(
                    IntentSenderRequest.Builder(outcome.intentSender).build(),
                )
                is DriveAuthOutcome.Failed -> viewModel.onDriveError(outcome.message)
            }
        }
    }

    private fun requestNotificationPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun timestamp(): String = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))

    data class PendingWrite(val bytes: ByteArray, val name: String)

    companion object {
        const val extraQuickAdd = "quick_add"
        const val extraReminderId = "reminder_id"
    }
}
