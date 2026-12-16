package com.example.engine

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

data class BackgroundDownloadTask(
    val id: String,
    val title: String,
    val detail: String,
    val progress: Float = 0f,
    val indeterminate: Boolean = false
)

object DownloadNotificationBridge {
    private val exceptionHandler = CoroutineExceptionHandler { _, t ->
        android.util.Log.e("DownloadBridge", "Uncaught background download exception", t)
    }

    /**
     * Application-wide scope so neural voice downloads, chapter audiobook downloads, and book
     * downloads keep running seamlessly in the background even when leaving the app or switching screens.
     */
    val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    private val tasks = ConcurrentHashMap<String, BackgroundDownloadTask>()
    private val cancelCallbacks = ConcurrentHashMap<String, () -> Unit>()
    private val lastNotifyAtMs = AtomicLong(0L)

    private val _activeTasks = MutableStateFlow<List<BackgroundDownloadTask>>(emptyList())
    val activeTasks: StateFlow<List<BackgroundDownloadTask>> = _activeTasks.asStateFlow()

    @Volatile
    var isServiceRunning: Boolean = false

    fun updateTask(
        context: Context,
        taskId: String,
        title: String,
        detail: String,
        progress: Float,
        indeterminate: Boolean = false,
        forceNotify: Boolean = false,
        onCancel: (() -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        if (onCancel != null) {
            cancelCallbacks[taskId] = onCancel
        }
        val clamped = progress.coerceIn(0f, 1f)
        tasks[taskId] = BackgroundDownloadTask(
            id = taskId,
            title = title,
            detail = detail,
            progress = clamped,
            indeterminate = indeterminate
        )
        _activeTasks.value = tasks.values.toList()

        val now = SystemClock.elapsedRealtime()
        val prev = lastNotifyAtMs.get()
        if (!forceNotify && isServiceRunning && now - prev < 350L) {
            return
        }
        lastNotifyAtMs.set(now)
        dispatchServiceUpdate(appCtx)
    }

    fun completeTask(
        context: Context,
        taskId: String,
        completionTitle: String? = null,
        completionDetail: String? = null
    ) {
        val appCtx = context.applicationContext
        tasks.remove(taskId)
        cancelCallbacks.remove(taskId)
        _activeTasks.value = tasks.values.toList()

        if (!completionTitle.isNullOrBlank()) {
            postCompletionNotification(
                context = appCtx,
                title = completionTitle,
                detail = completionDetail.orEmpty(),
                isError = false
            )
        }
        dispatchServiceUpdate(appCtx)
    }

    fun failTask(
        context: Context,
        taskId: String,
        errorTitle: String? = null,
        errorDetail: String? = null
    ) {
        val appCtx = context.applicationContext
        tasks.remove(taskId)
        cancelCallbacks.remove(taskId)
        _activeTasks.value = tasks.values.toList()

        if (!errorTitle.isNullOrBlank()) {
            postCompletionNotification(
                context = appCtx,
                title = errorTitle,
                detail = errorDetail.orEmpty(),
                isError = true
            )
        }
        dispatchServiceUpdate(appCtx)
    }

    fun cancelAllTasks(context: Context) {
        val callbacks = cancelCallbacks.values.toList()
        tasks.clear()
        cancelCallbacks.clear()
        _activeTasks.value = emptyList()
        callbacks.forEach { cb -> runCatching { cb() } }
        dispatchServiceUpdate(context.applicationContext)
    }

    internal fun currentTasksSnapshot(): List<BackgroundDownloadTask> = tasks.values.toList()

    private fun canPostNotifications(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun dispatchServiceUpdate(appCtx: Context) {
        val hasActive = tasks.isNotEmpty()
        if (hasActive) {
            val intent = Intent(appCtx, DownloadForegroundService::class.java).apply {
                action = DownloadForegroundService.ACTION_UPDATE
                putExtra(DownloadForegroundService.EXTRA_FOREGROUND, true)
            }
            val started = runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
                true
            }.getOrDefault(false)
            if (!started) {
                runCatching { appCtx.startService(intent) }
            }
        } else if (isServiceRunning) {
            val stopIntent = Intent(appCtx, DownloadForegroundService::class.java).apply {
                action = DownloadForegroundService.ACTION_STOP
            }
            runCatching { appCtx.startService(stopIntent) }
        }
    }

    private fun postCompletionNotification(
        context: Context,
        title: String,
        detail: String,
        isError: Boolean
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            101,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val iconRes = if (isError) android.R.drawable.stat_notify_error else android.R.drawable.stat_sys_download_done
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, DownloadForegroundService.CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        val notif = builder
            .setSmallIcon(iconRes)
            .setContentTitle(title)
            .setContentText(detail.ifBlank { if (isError) "Toque para tentar novamente" else "Pronto para uso offline" })
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(DownloadForegroundService.COMPLETE_NOTIFICATION_ID, notif)
    }

    internal fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(DownloadForegroundService.CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    DownloadForegroundService.CHANNEL_ID,
                    "Downloads em Segundo Plano",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Progresso do download de livros, capítulos em áudio e vozes neurais"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }
}

class DownloadForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var isForeground = false

    override fun onCreate() {
        super.onCreate()
        DownloadNotificationBridge.isServiceRunning = true
        runCatching { DownloadNotificationBridge.ensureChannels(this) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        runCatching { DownloadNotificationBridge.ensureChannels(this) }

        when (intent?.action) {
            ACTION_CANCEL_ALL -> {
                DownloadNotificationBridge.cancelAllTasks(this)
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
        }

        val tasks = DownloadNotificationBridge.currentTasksSnapshot()
        if (tasks.isEmpty()) {
            if (!isForeground) {
                // Satisfy startForegroundService() contract if started just as last task finished
                promoteToForeground(buildProgressNotification(emptyList()))
            }
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        val notification = buildProgressNotification(tasks)
        if (!isForeground) {
            promoteToForeground(notification)
        } else {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            runCatching { nm?.notify(PROGRESS_NOTIFICATION_ID, notification) }
        }
        syncWakeLock(true)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        DownloadNotificationBridge.isServiceRunning = false
        isForeground = false
        releaseWakeLock()
        super.onDestroy()
    }

    private fun promoteToForeground(notification: Notification) {
        val ok = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    PROGRESS_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(PROGRESS_NOTIFICATION_ID, notification)
            }
            isForeground = true
            true
        } catch (_: Throwable) {
            isForeground = false
            false
        }
        if (!ok) {
            runCatching {
                @Suppress("DEPRECATION")
                startForeground(PROGRESS_NOTIFICATION_ID, notification)
                isForeground = true
            }
        }
    }

    private fun stopForegroundAndSelf() {
        releaseWakeLock()
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isForeground = false
        }
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(PROGRESS_NOTIFICATION_ID)
        }
        runCatching { stopSelf() }
    }

    private fun buildProgressNotification(tasks: List<BackgroundDownloadTask>): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            200,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = Intent(this, DownloadForegroundService::class.java).apply {
            action = ACTION_CANCEL_ALL
        }
        val cancelPending = PendingIntent.getService(
            this,
            201,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val avgProgress = if (tasks.isEmpty()) 100 else (tasks.map { it.progress }.average().toFloat() * 100f).roundToInt().coerceIn(0, 100)
        val anyIndeterminate = tasks.isNotEmpty() && tasks.all { it.indeterminate }
        val title = when (tasks.size) {
            0 -> "Finalizando download..."
            1 -> tasks.first().title
            else -> "${tasks.size} downloads em andamento • $avgProgress%"
        }
        val detail = when (tasks.size) {
            0 -> "Preparando arquivos..."
            1 -> tasks.first().detail
            else -> tasks.joinToString(" • ") { t -> "${t.title} (${(t.progress * 100f).roundToInt()}%)" }
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val cancelAction = Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Cancelar",
            cancelPending
        ).build()

        return builder
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(detail.ifBlank { "Baixando em segundo plano..." })
            .setSubText("GlowReader Downloads")
            .setProgress(100, avgProgress, anyIndeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setContentIntent(contentPending)
            .addAction(cancelAction)
            .build()
    }

    private fun syncWakeLock(acquire: Boolean) {
        if (acquire) {
            if (wakeLock == null) {
                val pm = runCatching { getSystemService(Context.POWER_SERVICE) as? PowerManager }.getOrNull()
                wakeLock = runCatching {
                    pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GlowReader:DownloadLock")?.apply {
                        setReferenceCounted(false)
                    }
                }.getOrNull()
            }
            runCatching {
                if (wakeLock?.isHeld == false) {
                    wakeLock?.acquire(45 * 60 * 1000L)
                }
            }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
    }

    companion object {
        const val CHANNEL_ID = "glowreader_downloads_channel"
        const val PROGRESS_NOTIFICATION_ID = 4207
        const val COMPLETE_NOTIFICATION_ID = 4208

        const val EXTRA_FOREGROUND = "extra_foreground"
        const val ACTION_UPDATE = "com.example.downloads.ACTION_UPDATE"
        const val ACTION_CANCEL_ALL = "com.example.downloads.ACTION_CANCEL_ALL"
        const val ACTION_STOP = "com.example.downloads.ACTION_STOP"
    }
}
