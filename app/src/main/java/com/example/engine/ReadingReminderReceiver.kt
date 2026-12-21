package com.example.engine

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.LuminaDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReadingReminderReceiver : BroadcastReceiver() {

    companion object {
        const val CHANNEL_ID = "reading_reminders"
        const val EXTRA_FROM_REMINDER_BOOK_ID = "extra_from_reminder_book_id"
        const val EXTRA_FROM_REMINDER_AUTO_AUDIO = "extra_from_reminder_auto_audio"
        const val EXTRA_FROM_REMINDER_OPEN_AGENDA = "extra_from_reminder_open_agenda"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Lembretes de Leitura",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Notificações programadas para retomar sua leitura ou audiolivro."
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val enabled = LuminaDatabase.getInstance(appContext)
                            .readerDao()
                            .getAllEnabledReadingReminders()
                        ReadingReminderScheduler.rescheduleAll(appContext, enabled)
                    } finally {
                        pending.finish()
                    }
                }
            }

            ReadingReminderScheduler.ACTION_SNOOZE_REMINDER -> {
                val reminderId = intent.getStringExtra(ReadingReminderScheduler.EXTRA_REMINDER_ID) ?: return
                val title = intent.getStringExtra(ReadingReminderScheduler.EXTRA_TITLE) ?: "Hora de ler"
                val bookId = intent.getStringExtra(ReadingReminderScheduler.EXTRA_BOOK_ID)
                val bookTitle = intent.getStringExtra(ReadingReminderScheduler.EXTRA_BOOK_TITLE)
                val autoStartAudio = intent.getBooleanExtra(ReadingReminderScheduler.EXTRA_AUTO_START_AUDIO, true)
                val snoozeMin = intent.getIntExtra(
                    ReadingReminderScheduler.EXTRA_SNOOZE_MINUTES,
                    ReadingReminderScheduler.DEFAULT_SNOOZE_MINUTES
                )
                val notifId = intent.getIntExtra(
                    ReadingReminderScheduler.EXTRA_NOTIFICATION_ID,
                    ReadingReminderScheduler.notificationIdFor(reminderId)
                )
                NotificationManagerCompat.from(appContext).cancel(notifId)
                ReadingReminderScheduler.scheduleSnooze(
                    context = appContext,
                    reminderId = reminderId,
                    title = title,
                    bookId = bookId,
                    bookTitle = bookTitle,
                    autoStartAudio = autoStartAudio,
                    snoozeMinutes = snoozeMin
                )
            }

            ReadingReminderScheduler.ACTION_DISMISS_REMINDER -> {
                val notifId = intent.getIntExtra(ReadingReminderScheduler.EXTRA_NOTIFICATION_ID, -1)
                if (notifId >= 0) {
                    NotificationManagerCompat.from(appContext).cancel(notifId)
                }
            }

            ReadingReminderScheduler.ACTION_FIRE_REMINDER -> {
                val reminderId = intent.getStringExtra(ReadingReminderScheduler.EXTRA_REMINDER_ID) ?: return
                val title = intent.getStringExtra(ReadingReminderScheduler.EXTRA_TITLE)?.ifBlank { "Hora de ler" }
                    ?: "Hora de ler"
                val bookId = intent.getStringExtra(ReadingReminderScheduler.EXTRA_BOOK_ID)
                val bookTitle = intent.getStringExtra(ReadingReminderScheduler.EXTRA_BOOK_TITLE)
                val autoStartAudio = intent.getBooleanExtra(ReadingReminderScheduler.EXTRA_AUTO_START_AUDIO, true)
                val isSnoozeFire = intent.getBooleanExtra("extra_is_snooze_fire", false)

                showReminderNotification(
                    context = appContext,
                    reminderId = reminderId,
                    title = title,
                    bookId = bookId,
                    bookTitle = bookTitle,
                    autoStartAudio = autoStartAudio
                )

                if (!isSnoozeFire) {
                    val pending = goAsync()
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            val dao = LuminaDatabase.getInstance(appContext).readerDao()
                            val entity = dao.getReadingReminderById(reminderId)
                            if (entity != null) {
                                if (entity.daysMask == 0) {
                                    dao.setReadingReminderEnabled(
                                        reminderId = entity.id,
                                        enabled = false,
                                        updatedAtMillis = System.currentTimeMillis()
                                    )
                                } else if (entity.enabled) {
                                    ReadingReminderScheduler.scheduleReminder(appContext, entity)
                                }
                            }
                        } finally {
                            pending.finish()
                        }
                    }
                }
            }
        }
    }

    private fun showReminderNotification(
        context: Context,
        reminderId: String,
        title: String,
        bookId: String?,
        bookTitle: String?,
        autoStartAudio: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        ensureChannel(context)
        val notifId = ReadingReminderScheduler.notificationIdFor(reminderId)
        val body = if (!bookTitle.isNullOrBlank()) {
            "Continuar \"$bookTitle\""
        } else {
            "Reserve alguns minutos para sua meta de leitura hoje."
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (!bookId.isNullOrBlank()) {
                putExtra(EXTRA_FROM_REMINDER_BOOK_ID, bookId)
                putExtra(EXTRA_FROM_REMINDER_AUTO_AUDIO, false)
            } else {
                putExtra(EXTRA_FROM_REMINDER_OPEN_AGENDA, true)
            }
        }
        val openPending = PendingIntent.getActivity(
            context,
            (reminderId.hashCode() * 31 + 11) and 0x7FFFFFFF,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val listenIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (!bookId.isNullOrBlank()) {
                putExtra(EXTRA_FROM_REMINDER_BOOK_ID, bookId)
            }
            putExtra(EXTRA_FROM_REMINDER_AUTO_AUDIO, true)
        }
        val listenPending = PendingIntent.getActivity(
            context,
            (reminderId.hashCode() * 31 + 12) and 0x7FFFFFFF,
            listenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, ReadingReminderReceiver::class.java).apply {
            action = ReadingReminderScheduler.ACTION_SNOOZE_REMINDER
            putExtra(ReadingReminderScheduler.EXTRA_REMINDER_ID, reminderId)
            putExtra(ReadingReminderScheduler.EXTRA_TITLE, title)
            putExtra(ReadingReminderScheduler.EXTRA_BOOK_ID, bookId)
            putExtra(ReadingReminderScheduler.EXTRA_BOOK_TITLE, bookTitle)
            putExtra(ReadingReminderScheduler.EXTRA_AUTO_START_AUDIO, autoStartAudio)
            putExtra(ReadingReminderScheduler.EXTRA_SNOOZE_MINUTES, ReadingReminderScheduler.DEFAULT_SNOOZE_MINUTES)
            putExtra(ReadingReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
        }
        val snoozePending = PendingIntent.getBroadcast(
            context,
            (reminderId.hashCode() * 31 + 13) and 0x7FFFFFFF,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_audio)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(0, "Ouvir agora", listenPending)
            .addAction(0, "Adiar 30 min", snoozePending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }
}
