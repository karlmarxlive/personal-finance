package com.nsfr.mybalance.system

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nsfr.mybalance.MainActivity
import com.nsfr.mybalance.R
import com.nsfr.mybalance.data.AppDatabase
import com.nsfr.mybalance.data.FinanceRepository
import com.nsfr.mybalance.data.ReminderEntity
import com.nsfr.mybalance.data.ReminderFrequency
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

class ReminderScheduler(private val context: Context) {
    fun schedule(reminder: ReminderEntity) {
        if (!reminder.enabled || reminder.id == 0L) {
            cancel(reminder.id)
            return
        }
        val delay = Duration.between(ZonedDateTime.now(), nextOccurrence(reminder)).toMillis().coerceAtLeast(1_000)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(Data.Builder().putLong(ReminderWorker.reminderIdKey, reminder.id).build())
            .addTag(workName(reminder.id))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(reminder.id),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancel(reminderId: Long) {
        if (reminderId != 0L) WorkManager.getInstance(context).cancelUniqueWork(workName(reminderId))
    }

    private fun nextOccurrence(reminder: ReminderEntity): ZonedDateTime {
        val now = ZonedDateTime.now()
        val timeToday = now.withHour(reminder.hour).withMinute(reminder.minute).withSecond(0).withNano(0)
        return when (reminder.frequency) {
            ReminderFrequency.DAILY -> if (timeToday > now) timeToday else timeToday.plusDays(1)
            ReminderFrequency.WEEKLY -> {
                val targetDay = DayOfWeek.of(reminder.dayOfWeek ?: now.dayOfWeek.value)
                var candidate = timeToday.with(TemporalAdjusters.nextOrSame(targetDay))
                if (candidate <= now) candidate = candidate.plusWeeks(1)
                candidate
            }
            ReminderFrequency.MONTHLY -> {
                val day = (reminder.dayOfMonth ?: 1).coerceIn(1, 28)
                var candidate = timeToday.withDayOfMonth(day)
                if (candidate <= now) candidate = candidate.plusMonths(1).withDayOfMonth(day)
                candidate
            }
        }
    }

    private fun workName(id: Long) = "finance-reminder-$id"
}

class ReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val reminderId = inputData.getLong(reminderIdKey, 0L)
        if (reminderId == 0L) return Result.failure()
        val repository = FinanceRepository(AppDatabase.get(applicationContext))
        val reminder = repository.reminder(reminderId) ?: return Result.success()
        if (!reminder.enabled) return Result.success()
        showNotification(reminder)
        ReminderScheduler(applicationContext).schedule(reminder)
        return Result.success()
    }

    private fun showNotification(reminder: ReminderEntity) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                channelId,
                applicationContext.getString(R.string.reminder_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = applicationContext.getString(R.string.reminder_channel_description)
            },
        )
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            putExtra(MainActivity.extraQuickAdd, true)
            putExtra(MainActivity.extraReminderId, reminder.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            reminder.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_tile_add_expense)
            .setContentTitle(reminder.title)
            .setContentText("Нажмите, чтобы подтвердить операцию")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(applicationContext).notify(reminder.id.toInt(), notification)
    }

    companion object {
        const val reminderIdKey = "reminder_id"
        private const val channelId = "finance_reminders"
    }
}
