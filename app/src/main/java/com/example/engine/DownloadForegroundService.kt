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
import android.graphics.drawable.Icon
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

data class ChapterPreloadProgress(
    val chapterTitle: String,
    val completed: Int,
    val total: Int,
    val isNextChapter: Boolean = false,
    val bufferedAhead: Int = 0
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
    private val lastPreloadNotifyAtMs = AtomicLong(0L)
    @Volatile private var lastPreloadTitle: String? = null
    @Volatile private var preloadCancelCallback: (() -> Unit)? = null

    private val _activeTasks = MutableStateFlow<List<BackgroundDownloadTask>>(emptyList())
    val activeTasks: StateFlow<List<BackgroundDownloadTask>> = _activeTasks.asStateFlow()

    private val _preloadProgress = MutableStateFlow<ChapterPreloadProgress?>(null)
    val preloadProgress: StateFlow<ChapterPreloadProgress?> = _preloadProgress.asStateFlow()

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

    fun pauseTask(
        context: Context,
        taskId: String,
        pausedTitle: String? = null,
        pausedDetail: String? = null
    ) {
        val appCtx = context.applicationContext
        tasks.remove(taskId)
        cancelCallbacks.remove(taskId)
        _activeTasks.value = tasks.values.toList()

        if (!pausedTitle.isNullOrBlank()) {
            postCompletionNotification(
                context = appCtx,
                title = pausedTitle,
                detail = pausedDetail.orEmpty(),
                isError = false,
                iconOverride = android.R.drawable.ic_media_pause
            )
        }
        dispatchServiceUpdate(appCtx)
    }

    fun cancelTask(
        context: Context,
        taskId: String?,
        cancelledTitle: String = "Download cancelado",
        cancelledDetail: String = "O download foi cancelado."
    ) {
        val appCtx = context.applicationContext
        if (taskId != null) {
            tasks.remove(taskId)
            cancelCallbacks.remove(taskId)
            _activeTasks.value = tasks.values.toList()
        }
        if (cancelledTitle.isNotBlank()) {
            postCompletionNotification(
                context = appCtx,
                title = cancelledTitle,
                detail = cancelledDetail,
                isError = false,
                iconOverride = android.R.drawable.ic_menu_close_clear_cancel,
                timeoutAfterMs = 8_000L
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

    fun updatePreloadProgress(
        context: Context,
        chapterTitle: String,
        completed: Int,
        total: Int,
        isNextChapter: Boolean = false,
        forceNotify: Boolean = false,
        bufferedAhead: Int = 0,
        onCancel: (() -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        if (onCancel != null) {
            preloadCancelCallback = onCancel
        }
        val safeTotal = total.coerceAtLeast(0)
        val safeCompleted = if (safeTotal > 0) completed.coerceIn(0, safeTotal) else 0
        val safeAhead = bufferedAhead.coerceAtLeast(0)
        val cleanTitle = chapterTitle.trim()
        val prevState = _preloadProgress.value
        val hadPrev = prevState != null
        val titleChanged = lastPreloadTitle != cleanTitle
        val crossedFirstAhead = (prevState?.bufferedAhead ?: 0) == 0 && safeAhead > 0
        _preloadProgress.value = ChapterPreloadProgress(
            chapterTitle = cleanTitle,
            completed = safeCompleted,
            total = safeTotal,
            isNextChapter = isNextChapter,
            bufferedAhead = safeAhead
        )

        val now = SystemClock.elapsedRealtime()
        val prev = lastPreloadNotifyAtMs.get()
        if (!forceNotify && !crossedFirstAhead && hadPrev && !titleChanged && safeCompleted > 0 && safeCompleted < safeTotal && now - prev < 300L) {
            return
        }
        lastPreloadNotifyAtMs.set(now)
        lastPreloadTitle = cleanTitle
        postPreloadProgressNotification(appCtx, cleanTitle, safeCompleted, safeTotal, isNextChapter, safeAhead)
    }

    fun finishPreloadProgress(
        context: Context,
        chapterTitle: String? = null,
        completed: Int = 0,
        total: Int = 0,
        showCompletedNotice: Boolean = false,
        isNextChapter: Boolean = false
    ) {
        val appCtx = context.applicationContext
        _preloadProgress.value = null
        preloadCancelCallback = null
        lastPreloadTitle = null
        lastPreloadNotifyAtMs.set(0L)
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(DownloadForegroundService.PRELOAD_NOTIFICATION_ID)
        }
        if (showCompletedNotice && total > 0 && completed >= 0) {
            postPreloadCompletedNotification(
                context = appCtx,
                chapterTitle = chapterTitle.orEmpty().trim(),
                total = total.coerceAtLeast(completed),
                isNextChapter = isNextChapter
            )
        }
    }

    fun cancelPreload(context: Context) {
        val appCtx = context.applicationContext
        val cb = preloadCancelCallback
        _preloadProgress.value = null
        preloadCancelCallback = null
        lastPreloadTitle = null
        lastPreloadNotifyAtMs.set(0L)
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(DownloadForegroundService.PRELOAD_NOTIFICATION_ID)
        }
        if (cb != null) {
            runCatching { cb() }
        }
    }

    fun refreshPreloadNotificationIfActive(context: Context) {
        val current = _preloadProgress.value ?: return
        postPreloadProgressNotification(
            context = context.applicationContext,
            chapterTitle = current.chapterTitle,
            completed = current.completed,
            total = current.total,
            isNextChapter = current.isNextChapter
        )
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
                val fallbackStarted = runCatching {
                    appCtx.startService(intent)
                    true
                }.getOrDefault(false)
                if (!fallbackStarted && canPostNotifications(appCtx)) {
                    runCatching {
                        ensureChannels(appCtx)
                        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                        nm?.notify(
                            DownloadForegroundService.PROGRESS_NOTIFICATION_ID,
                            buildDownloadProgressNotification(appCtx, currentTasksSnapshot())
                        )
                    }
                }
            }
        } else {
            if (isServiceRunning) {
                val stopIntent = Intent(appCtx, DownloadForegroundService::class.java).apply {
                    action = DownloadForegroundService.ACTION_STOP
                }
                val stopped = runCatching {
                    appCtx.startService(stopIntent)
                    true
                }.getOrDefault(false)
                if (!stopped) {
                    runCatching { appCtx.stopService(Intent(appCtx, DownloadForegroundService::class.java)) }
                }
            }
            runCatching {
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(DownloadForegroundService.PROGRESS_NOTIFICATION_ID)
            }
        }
    }

    private fun postPreloadProgressNotification(
        context: Context,
        chapterTitle: String,
        completed: Int,
        total: Int,
        isNextChapter: Boolean,
        bufferedAhead: Int = 0
    ) {
        if (!canPostNotifications(context)) return
        runCatching {
            ensureChannels(context)
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentPending = PendingIntent.getActivity(
                context,
                210,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val cancelIntent = Intent(context, DownloadForegroundService::class.java).apply {
                action = DownloadForegroundService.ACTION_CANCEL_PRELOAD
            }
            val cancelPending = PendingIntent.getService(
                context,
                211,
                cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val heading = if (isNextChapter) {
                "Pré-carregando próximo capítulo"
            } else {
                "Pré-carregando capítulo"
            }
            val label = chapterTitle.ifBlank { "Capítulo atual" }
            val indeterminate = total <= 0
            val detail = when {
                indeterminate -> "$label • Preparando áudio..."
                isNextChapter -> {
                    val pct = ((completed.toFloat() / total.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
                    "$label • $completed/$total trechos ($pct%)"
                }
                bufferedAhead > 0 -> {
                    val pct = ((completed.toFloat() / total.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
                    "$label • +$bufferedAhead à frente ($completed/$total • $pct%)"
                }
                else -> "$label • Preparando próximo trecho ($completed/$total)"
            }
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, DownloadForegroundService.PRELOAD_CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }
            val cancelAction = Notification.Action.Builder(
                Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel),
                "Cancelar",
                cancelPending
            ).build()
            val notif = builder
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(heading)
                .setContentText(detail)
                .setSubText("GlowReader")
                .setProgress(total.coerceAtLeast(1), completed.coerceIn(0, total.coerceAtLeast(1)), indeterminate)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setContentIntent(contentPending)
                .addAction(cancelAction)
                .build()
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(DownloadForegroundService.PRELOAD_COMPLETE_NOTIFICATION_ID)
            nm?.notify(DownloadForegroundService.PRELOAD_NOTIFICATION_ID, notif)
        }
    }

    private fun postPreloadCompletedNotification(
        context: Context,
        chapterTitle: String,
        total: Int,
        isNextChapter: Boolean
    ) {
        if (!canPostNotifications(context)) return
        runCatching {
            ensureChannels(context)
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentPending = PendingIntent.getActivity(
                context,
                212,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val heading = if (isNextChapter) {
                "Próximo capítulo pré-carregado"
            } else {
                "Capítulo pré-carregado"
            }
            val label = chapterTitle.ifBlank { "Capítulo atual" }
            val unit = if (total == 1) "trecho pronto" else "trechos prontos"
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, DownloadForegroundService.PRELOAD_CHANNEL_ID)
                    .setTimeoutAfter(6000L)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            val notif = builder
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(heading)
                .setContentText("$label • $total $unit")
                .setSubText("GlowReader")
                .setContentIntent(contentPending)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build()
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(DownloadForegroundService.PRELOAD_COMPLETE_NOTIFICATION_ID, notif)
        }
    }

    private fun postCompletionNotification(
        context: Context,
        title: String,
        detail: String,
        isError: Boolean,
        iconOverride: Int? = null,
        timeoutAfterMs: Long? = null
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
        val iconRes = iconOverride ?: if (isError) android.R.drawable.stat_notify_error else android.R.drawable.stat_sys_download_done
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, DownloadForegroundService.CHANNEL_ID).apply {
                if (timeoutAfterMs != null && timeoutAfterMs > 0L) {
                    setTimeoutAfter(timeoutAfterMs)
                }
            }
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
            if (nm.getNotificationChannel(DownloadForegroundService.PRELOAD_CHANNEL_ID) == null) {
                val preloadChannel = NotificationChannel(
                    DownloadForegroundService.PRELOAD_CHANNEL_ID,
                    "Pré-carregamento de Capítulos",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Progresso do pré-carregamento de capítulos para leitura contínua"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(preloadChannel)
            }
        }
    }

    internal fun buildDownloadProgressNotification(
        context: Context,
        tasks: List<BackgroundDownloadTask>
    ): Notification {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            200,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = Intent(context, DownloadForegroundService::class.java).apply {
            action = DownloadForegroundService.ACTION_CANCEL_ALL
        }
        val cancelPending = PendingIntent.getService(
            context,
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
            Notification.Builder(context, DownloadForegroundService.CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        val cancelAction = Notification.Action.Builder(
            Icon.createWithResource(context, android.R.drawable.ic_media_pause),
            "Pausar",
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
            ACTION_CANCEL_PRELOAD -> {
                DownloadNotificationBridge.cancelPreload(this)
                if (!isForeground && DownloadNotificationBridge.currentTasksSnapshot().isEmpty()) {
                    stopSelf()
                }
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

    private fun buildProgressNotification(tasks: List<BackgroundDownloadTask>): Notification =
        DownloadNotificationBridge.buildDownloadProgressNotification(this, tasks)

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
        const val PRELOAD_CHANNEL_ID = "glowreader_preload_channel"
        const val PROGRESS_NOTIFICATION_ID = 4207
        const val COMPLETE_NOTIFICATION_ID = 4208
        const val PRELOAD_NOTIFICATION_ID = 4209
        const val PRELOAD_COMPLETE_NOTIFICATION_ID = 4210

        const val EXTRA_FOREGROUND = "extra_foreground"
        const val ACTION_UPDATE = "com.example.downloads.ACTION_UPDATE"
        const val ACTION_CANCEL_ALL = "com.example.downloads.ACTION_CANCEL_ALL"
        const val ACTION_CANCEL_PRELOAD = "com.example.downloads.ACTION_CANCEL_PRELOAD"
        const val ACTION_STOP = "com.example.downloads.ACTION_STOP"
    }
}
