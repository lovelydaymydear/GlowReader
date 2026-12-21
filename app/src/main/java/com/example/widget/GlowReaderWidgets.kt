package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.engine.ReadingReminderReceiver

data class WidgetSnapshot(
    val lastBookId: String = "",
    val lastBookTitle: String = "GlowReader",
    val lastBookSubtitle: String = "Abra um livro para continuar",
    val lastBookProgressPct: Int = 0,
    val streakDays: Int = 0,
    val goalValueText: String = "0 / 20 min",
    val goalStatusText: String = "Toque para abrir sua agenda",
    val goalProgressPct: Int = 0
)

object WidgetSnapshotStore {
    private const val PREFS_NAME = "glowreader_widget_snapshot"

    fun saveAndRefresh(context: Context, snapshot: WidgetSnapshot) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString("last_book_id", snapshot.lastBookId)
            .putString("last_book_title", snapshot.lastBookTitle)
            .putString("last_book_subtitle", snapshot.lastBookSubtitle)
            .putInt("last_book_pct", snapshot.lastBookProgressPct.coerceIn(0, 100))
            .putInt("streak_days", snapshot.streakDays.coerceAtLeast(0))
            .putString("goal_value", snapshot.goalValueText)
            .putString("goal_status", snapshot.goalStatusText)
            .putInt("goal_pct", snapshot.goalProgressPct.coerceIn(0, 100))
            .apply()
        refreshAll(appContext)
    }

    fun load(context: Context): WidgetSnapshot {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return WidgetSnapshot(
            lastBookId = prefs.getString("last_book_id", "").orEmpty(),
            lastBookTitle = prefs.getString("last_book_title", "GlowReader").orEmpty().ifBlank { "GlowReader" },
            lastBookSubtitle = prefs.getString("last_book_subtitle", "Abra um livro para continuar").orEmpty(),
            lastBookProgressPct = prefs.getInt("last_book_pct", 0).coerceIn(0, 100),
            streakDays = prefs.getInt("streak_days", 0).coerceAtLeast(0),
            goalValueText = prefs.getString("goal_value", "0 / 20 min").orEmpty().ifBlank { "0 / 20 min" },
            goalStatusText = prefs.getString("goal_status", "Toque para abrir sua agenda").orEmpty(),
            goalProgressPct = prefs.getInt("goal_pct", 0).coerceIn(0, 100)
        )
    }

    fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext) ?: return
        val continueIds = manager.getAppWidgetIds(ComponentName(appContext, ContinueReadingWidgetProvider::class.java))
        if (continueIds.isNotEmpty()) {
            ContinueReadingWidgetProvider.updateAll(appContext, manager, continueIds)
        }
        val goalIds = manager.getAppWidgetIds(ComponentName(appContext, DailyGoalWidgetProvider::class.java))
        if (goalIds.isNotEmpty()) {
            DailyGoalWidgetProvider.updateAll(appContext, manager, goalIds)
        }
    }
}

class ContinueReadingWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context, appWidgetManager, appWidgetIds)
    }

    companion object {
        fun updateAll(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val snap = WidgetSnapshotStore.load(context)
            ids.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_continue_reading)
                views.setTextViewText(R.id.widget_continue_title, snap.lastBookTitle)
                views.setTextViewText(R.id.widget_continue_subtitle, snap.lastBookSubtitle)
                views.setTextViewText(R.id.widget_continue_pct, "${snap.lastBookProgressPct}%")
                views.setProgressBar(R.id.widget_continue_progress, 100, snap.lastBookProgressPct, false)

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    if (snap.lastBookId.isNotBlank()) {
                        putExtra(ReadingReminderReceiver.EXTRA_FROM_REMINDER_BOOK_ID, snap.lastBookId)
                        putExtra(ReadingReminderReceiver.EXTRA_FROM_REMINDER_AUTO_AUDIO, false)
                    }
                }
                val openPending = PendingIntent.getActivity(
                    context,
                    91001,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_continue_root, openPending)

                val listenIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    if (snap.lastBookId.isNotBlank()) {
                        putExtra(ReadingReminderReceiver.EXTRA_FROM_REMINDER_BOOK_ID, snap.lastBookId)
                    }
                    putExtra(ReadingReminderReceiver.EXTRA_FROM_REMINDER_AUTO_AUDIO, true)
                }
                val listenPending = PendingIntent.getActivity(
                    context,
                    91002,
                    listenIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_continue_listen_btn, listenPending)
                manager.updateAppWidget(widgetId, views)
            }
        }
    }
}

class DailyGoalWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context, appWidgetManager, appWidgetIds)
    }

    companion object {
        fun updateAll(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val snap = WidgetSnapshotStore.load(context)
            ids.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_daily_goal)
                views.setTextViewText(R.id.widget_goal_streak, "🔥 ${snap.streakDays}d")
                views.setTextViewText(R.id.widget_goal_value, snap.goalValueText)
                views.setTextViewText(R.id.widget_goal_status, snap.goalStatusText)
                views.setProgressBar(R.id.widget_goal_progress, 100, snap.goalProgressPct, false)

                val openAgendaIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(ReadingReminderReceiver.EXTRA_FROM_REMINDER_OPEN_AGENDA, true)
                }
                val pending = PendingIntent.getActivity(
                    context,
                    91003,
                    openAgendaIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_goal_root, pending)
                manager.updateAppWidget(widgetId, views)
            }
        }
    }
}
