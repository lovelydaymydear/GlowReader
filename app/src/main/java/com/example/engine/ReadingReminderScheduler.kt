package com.example.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.data.local.ReadingReminderEntity
import com.example.data.local.toHabitSpec

/**
 * Play-policy compliant reminder scheduler using standard AlarmManager
 * (setAndAllowWhileIdle / set) without SCHEDULE_EXACT_ALARM.
 */
object ReadingReminderScheduler {

    const val ACTION_FIRE_REMINDER = "com.example.action.FIRE_READING_REMINDER"
    const val ACTION_SNOOZE_REMINDER = "com.example.action.SNOOZE_READING_REMINDER"
    const val ACTION_DISMISS_REMINDER = "com.example.action.DISMISS_READING_REMINDER"

    const val EXTRA_REMINDER_ID = "extra_reminder_id"
    const val EXTRA_TITLE = "extra_reminder_title"
    const val EXTRA_BOOK_ID = "extra_reminder_book_id"
    const val EXTRA_BOOK_TITLE = "extra_reminder_book_title"
    const val EXTRA_AUTO_START_AUDIO = "extra_reminder_auto_start_audio"
    const val EXTRA_SNOOZE_MINUTES = "extra_reminder_snooze_minutes"
    const val EXTRA_NOTIFICATION_ID = "extra_reminder_notification_id"

    const val DEFAULT_SNOOZE_MINUTES = 30

    private fun requestCodeFor(reminderId: String, suffix: Int = 0): Int {
        return (reminderId.hashCode() * 31 + suffix) and 0x7FFFFFFF
    }

    fun notificationIdFor(reminderId: String): Int {
        return 41000 + (reminderId.hashCode() and 0x0FFF)
    }

    fun scheduleReminder(context: Context, reminder: ReadingReminderEntity) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        if (!reminder.enabled) {
            cancelReminder(appContext, reminder.id)
            return
        }
        val triggerAt = ReadingHabitEngine.computeNextReminderTriggerMillis(
            reminder = reminder.toHabitSpec(),
            nowMillis = System.currentTimeMillis()
        ) ?: run {
            cancelReminder(appContext, reminder.id)
            return
        }

        val intent = Intent(appContext, ReadingReminderReceiver::class.java).apply {
            action = ACTION_FIRE_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminder.id)
            putExtra(EXTRA_TITLE, reminder.title)
            putExtra(EXTRA_BOOK_ID, reminder.bookId)
            putExtra(EXTRA_BOOK_TITLE, reminder.bookTitle)
            putExtra(EXTRA_AUTO_START_AUDIO, reminder.autoStartAudio)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(reminder.id, 1),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent
            )
        }.onFailure {
            runCatching {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
        }
    }

    fun scheduleSnooze(
        context: Context,
        reminderId: String,
        title: String,
        bookId: String?,
        bookTitle: String?,
        autoStartAudio: Boolean,
        snoozeMinutes: Int = DEFAULT_SNOOZE_MINUTES
    ) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAt = System.currentTimeMillis() + snoozeMinutes.coerceIn(5, 180) * 60_000L
        val intent = Intent(appContext, ReadingReminderReceiver::class.java).apply {
            action = ACTION_FIRE_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminderId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_BOOK_ID, bookId)
            putExtra(EXTRA_BOOK_TITLE, bookTitle)
            putExtra(EXTRA_AUTO_START_AUDIO, autoStartAudio)
            putExtra("extra_is_snooze_fire", true)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(reminderId, 2),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pendingIntent
            )
        }.onFailure {
            runCatching {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
        }
    }

    fun cancelReminder(context: Context, reminderId: String) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        listOf(1, 2).forEach { suffix ->
            val intent = Intent(appContext, ReadingReminderReceiver::class.java).apply {
                action = ACTION_FIRE_REMINDER
            }
            val pi = PendingIntent.getBroadcast(
                appContext,
                requestCodeFor(reminderId, suffix),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
    }

    fun rescheduleAll(context: Context, reminders: List<ReadingReminderEntity>) {
        val appContext = context.applicationContext
        reminders.forEach { reminder ->
            if (reminder.enabled) {
                scheduleReminder(appContext, reminder)
            } else {
                cancelReminder(appContext, reminder.id)
            }
        }
    }
}
