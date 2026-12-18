package com.example.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.lang.ref.WeakReference

object TtsNotificationBridge {
    @Volatile var isNotificationEnabled: Boolean = true
    @Volatile var isPlaying: Boolean = false
    @Volatile var isBuffering: Boolean = false
    @Volatile var keepForeground: Boolean = false
    @Volatile var bookTitle: String = "GlowReader"
    @Volatile var chapterTitle: String = "Leitura em voz alta"
    @Volatile var subtitle: String = ""
    @Volatile var elapsedMs: Long = 0L
    @Volatile var totalMs: Long = 0L
    @Volatile var playbackSpeed: Float = 1.0f
    @Volatile var isServiceRunning: Boolean = false

    @Volatile var onPlayPause: (() -> Unit)? = null
    @Volatile var onPrevious: (() -> Unit)? = null
    @Volatile var onNext: (() -> Unit)? = null
    @Volatile var onStop: (() -> Unit)? = null

    private val syncLock = Any()
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var activeServiceRef: WeakReference<TtsPlaybackService>? = null

    @Volatile internal var hasShownSessionNotification = false
    private var lastSyncDispatchMs: Long = 0L
    private var lastSyncPlaying: Boolean? = null
    private var lastSyncBuffering: Boolean? = null
    private var lastSyncKeepForeground: Boolean? = null
    private var lastSyncEnabled: Boolean? = null
    private var lastSyncChapter: String? = null
    private var lastSyncBook: String? = null
    private var lastSyncExtra: String? = null
    private var lastSyncTotalMs: Long = -1L
    private var lastSyncSpeed: Float = -1f

    internal fun shouldDispatchSync(
        playing: Boolean,
        buffering: Boolean,
        keepForeground: Boolean,
        enabled: Boolean,
        book: String,
        chapter: String,
        extra: String,
        totalMs: Long,
        speed: Float
    ): Boolean =
        lastSyncPlaying != playing ||
            lastSyncBuffering != buffering ||
            lastSyncKeepForeground != keepForeground ||
            lastSyncEnabled != enabled ||
            (book.isNotBlank() && lastSyncBook != book) ||
            (chapter.isNotBlank() && lastSyncChapter != chapter) ||
            lastSyncExtra != extra ||
            kotlin.math.abs(lastSyncTotalMs - totalMs) >= 1000L ||
            kotlin.math.abs(lastSyncSpeed - speed) >= 0.01f

    internal fun computeMediaPlaybackState(
        isPlaying: Boolean,
        isBuffering: Boolean,
        keepForeground: Boolean,
        speed: Float
    ): Pair<Int, Float> = when {
        isBuffering || (keepForeground && !isPlaying) ->
            PlaybackState.STATE_BUFFERING to 0f
        isPlaying ->
            PlaybackState.STATE_PLAYING to speed.coerceIn(0.25f, 4.0f)
        else ->
            PlaybackState.STATE_PAUSED to 0f
    }

    internal fun attachService(service: TtsPlaybackService) {
        activeServiceRef = WeakReference(service)
        isServiceRunning = true
    }

    internal fun detachService(service: TtsPlaybackService) {
        if (activeServiceRef?.get() === service) {
            activeServiceRef = null
        }
        isServiceRunning = false
    }

    fun syncPlayback(
        context: Context,
        enabled: Boolean,
        playing: Boolean,
        book: String,
        chapter: String,
        extra: String = "",
        elapsedMs: Long = 0L,
        totalMs: Long = 0L,
        speed: Float = 1.0f,
        keepForeground: Boolean = false,
        isBuffering: Boolean = false,
        forceNotify: Boolean = false
    ) {
        val appCtx = context.applicationContext
        val needsForeground = playing || isBuffering || keepForeground
        val shouldStartNewService: Boolean
        val runningService: TtsPlaybackService?
        val shouldDismiss: Boolean

        synchronized(syncLock) {
            val clampedElapsed = elapsedMs.coerceAtLeast(0L)
            val clampedTotal = totalMs.coerceAtLeast(0L)
            val clampedSpeed = speed.coerceIn(0.25f, 4.0f)
            val stateChanged = shouldDispatchSync(
                playing = playing,
                buffering = isBuffering,
                keepForeground = keepForeground,
                enabled = enabled,
                book = book,
                chapter = chapter,
                extra = extra,
                totalMs = clampedTotal,
                speed = clampedSpeed
            )
            val now = SystemClock.elapsedRealtime()

            if (!forceNotify && !stateChanged && isServiceRunning && needsForeground && (now - lastSyncDispatchMs) < 950L) {
                this.elapsedMs = clampedElapsed
                this.totalMs = clampedTotal
                this.playbackSpeed = clampedSpeed
                return
            }
            lastSyncDispatchMs = now
            lastSyncPlaying = playing
            lastSyncBuffering = isBuffering
            lastSyncKeepForeground = keepForeground
            lastSyncEnabled = enabled
            if (book.isNotBlank()) lastSyncBook = book
            if (chapter.isNotBlank()) lastSyncChapter = chapter
            lastSyncExtra = extra
            lastSyncTotalMs = clampedTotal
            lastSyncSpeed = clampedSpeed

            isNotificationEnabled = enabled
            isPlaying = playing
            this.isBuffering = isBuffering
            this.keepForeground = keepForeground
            if (book.isNotBlank()) bookTitle = book
            if (chapter.isNotBlank()) chapterTitle = chapter
            subtitle = extra
            this.elapsedMs = clampedElapsed
            this.totalMs = clampedTotal
            this.playbackSpeed = clampedSpeed

            if (needsForeground) {
                hasShownSessionNotification = true
            }

            runningService = activeServiceRef?.get()
            shouldStartNewService = needsForeground && runningService == null
            shouldDismiss = !needsForeground && !enabled && runningService == null && !hasShownSessionNotification
        }

        when {
            runningService != null -> {
                val postRefresh = Runnable {
                    runCatching { runningService.refreshFromBridge() }
                }
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    postRefresh.run()
                } else {
                    mainHandler.post(postRefresh)
                }
            }
            shouldStartNewService -> {
                // Always start as a mediaPlayback foreground service when playing/buffering so Android
                // keeps narration alive when leaving the app (even if POST_NOTIFICATIONS is denied;
                // Android suppresses visual display while still granting FGS process priority).
                val fgsIntent = Intent(appCtx, TtsPlaybackService::class.java).apply {
                    action = TtsPlaybackService.ACTION_UPDATE
                    putExtra(TtsPlaybackService.EXTRA_STARTED_FOREGROUND, true)
                }
                val startedFgs = runCatching {
                    ContextCompat.startForegroundService(appCtx, fgsIntent)
                    true
                }.getOrDefault(false)
                if (!startedFgs) {
                    val fallbackIntent = Intent(appCtx, TtsPlaybackService::class.java).apply {
                        action = TtsPlaybackService.ACTION_UPDATE
                        putExtra(TtsPlaybackService.EXTRA_STARTED_FOREGROUND, false)
                    }
                    runCatching { appCtx.startService(fallbackIntent) }
                }
            }
            shouldDismiss -> {
                dismiss(appCtx)
            }
        }
    }

    fun dismiss(context: Context) {
        val appCtx = context.applicationContext
        val runningService: TtsPlaybackService?
        synchronized(syncLock) {
            hasShownSessionNotification = false
            isPlaying = false
            isBuffering = false
            keepForeground = false
            lastSyncPlaying = false
            lastSyncBuffering = false
            lastSyncKeepForeground = false
            runningService = activeServiceRef?.get()
        }
        if (runningService != null) {
            val stopRunnable = Runnable { runCatching { runningService.stopForegroundAndSelf() } }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                stopRunnable.run()
            } else {
                mainHandler.post(stopRunnable)
            }
        } else if (isServiceRunning) {
            runCatching {
                appCtx.stopService(Intent(appCtx, TtsPlaybackService::class.java))
            }
        }
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(TtsPlaybackService.NOTIFICATION_ID)
        }
    }
}

class TtsPlaybackService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastWakeLockAcquireMs: Long = 0L
    @Volatile internal var isInForeground: Boolean = false
        private set

    private val pendingDetachRunnable = Runnable {
        if (!TtsNotificationBridge.isPlaying && !TtsNotificationBridge.isBuffering && !TtsNotificationBridge.keepForeground) {
            if (!TtsNotificationBridge.isNotificationEnabled || !TtsNotificationBridge.hasShownSessionNotification) {
                stopForegroundAndSelf()
            } else {
                releaseWakeLock()
                runCatching {
                    if (isInForeground) {
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                        isInForeground = false
                    }
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, buildNotificationSafely())
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        TtsNotificationBridge.attachService(this)
        runCatching { ensureNotificationChannel() }
        runCatching { initMediaSession() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        runCatching { ensureNotificationChannel() }
        if (mediaSession == null) {
            runCatching { initMediaSession() }
        }

        val startedAsForeground = intent?.getBooleanExtra(EXTRA_STARTED_FOREGROUND, false) == true
        if (startedAsForeground && !isInForeground) {
            val initialNotification = buildNotificationSafely()
            if (!promoteToForeground(initialNotification)) {
                val bareNotification = buildMinimalNotification()
                if (!promoteToForeground(bareNotification)) {
                    runCatching { stopSelf() }
                    return START_NOT_STICKY
                }
            }
        }

        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                val nextPlaying = !TtsNotificationBridge.isPlaying
                TtsNotificationBridge.isPlaying = nextPlaying
                if (nextPlaying) TtsNotificationBridge.hasShownSessionNotification = true
                runCatching { TtsNotificationBridge.onPlayPause?.invoke() }
                runCatching { updateMediaSessionAndNotification() }
            }
            ACTION_PREV -> {
                runCatching { TtsNotificationBridge.onPrevious?.invoke() }
                runCatching { updateMediaSessionAndNotification() }
            }
            ACTION_NEXT -> {
                runCatching { TtsNotificationBridge.onNext?.invoke() }
                runCatching { updateMediaSessionAndNotification() }
            }
            ACTION_STOP -> {
                TtsNotificationBridge.isPlaying = false
                TtsNotificationBridge.isBuffering = false
                TtsNotificationBridge.keepForeground = false
                TtsNotificationBridge.hasShownSessionNotification = false
                runCatching { TtsNotificationBridge.onStop?.invoke() }
                stopForegroundAndSelf()
            }
            ACTION_STOP_SERVICE -> {
                TtsNotificationBridge.isPlaying = false
                TtsNotificationBridge.isBuffering = false
                TtsNotificationBridge.keepForeground = false
                TtsNotificationBridge.hasShownSessionNotification = false
                stopForegroundAndSelf()
            }
            else -> {
                if (!TtsNotificationBridge.isPlaying &&
                    !TtsNotificationBridge.isBuffering &&
                    !TtsNotificationBridge.keepForeground &&
                    !TtsNotificationBridge.hasShownSessionNotification
                ) {
                    stopForegroundAndSelf()
                } else {
                    runCatching { updateMediaSessionAndNotification() }
                }
            }
        }
        return if (TtsNotificationBridge.isPlaying || TtsNotificationBridge.isBuffering || TtsNotificationBridge.keepForeground) {
            START_STICKY
        } else {
            START_NOT_STICKY
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep narration alive if the user switches away or clears the task while actively playing.
        if (!TtsNotificationBridge.isPlaying && !TtsNotificationBridge.isBuffering && !TtsNotificationBridge.keepForeground) {
            stopForegroundAndSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(pendingDetachRunnable)
        TtsNotificationBridge.detachService(this)
        isInForeground = false
        releaseWakeLock()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        super.onDestroy()
    }

    internal fun refreshFromBridge() {
        if (mediaSession == null) {
            runCatching { initMediaSession() }
        }
        runCatching { updateMediaSessionAndNotification() }
    }

    private fun initMediaSession() {
        val session = MediaSession(this, "GlowReaderMediaSession")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                if (!TtsNotificationBridge.isPlaying) {
                    TtsNotificationBridge.isPlaying = true
                    TtsNotificationBridge.hasShownSessionNotification = true
                    runCatching { TtsNotificationBridge.onPlayPause?.invoke() }
                }
                runCatching { updateMediaSessionAndNotification() }
            }

            override fun onPause() {
                if (TtsNotificationBridge.isPlaying) {
                    TtsNotificationBridge.isPlaying = false
                    runCatching { TtsNotificationBridge.onPlayPause?.invoke() }
                }
                runCatching { updateMediaSessionAndNotification() }
            }

            override fun onSkipToNext() {
                runCatching { TtsNotificationBridge.onNext?.invoke() }
                runCatching { updateMediaSessionAndNotification() }
            }

            override fun onSkipToPrevious() {
                runCatching { TtsNotificationBridge.onPrevious?.invoke() }
                runCatching { updateMediaSessionAndNotification() }
            }

            override fun onStop() {
                TtsNotificationBridge.isPlaying = false
                TtsNotificationBridge.isBuffering = false
                TtsNotificationBridge.keepForeground = false
                TtsNotificationBridge.hasShownSessionNotification = false
                runCatching { TtsNotificationBridge.onStop?.invoke() }
                stopForegroundAndSelf()
            }
        })
        session.isActive = true
        mediaSession = session
    }

    private fun updateMediaSessionAndNotification() {
        val isPlaying = TtsNotificationBridge.isPlaying
        val isBuffering = TtsNotificationBridge.isBuffering
        val keepForeground = TtsNotificationBridge.keepForeground
        val isActiveSession = isPlaying || isBuffering || keepForeground
        syncWakeLock(isActiveSession)

        runCatching {
            mediaSession?.let { session ->
                val metaBuilder = MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, TtsNotificationBridge.chapterTitle)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, TtsNotificationBridge.bookTitle)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, "GlowReader")
                if (TtsNotificationBridge.totalMs > 0L) {
                    metaBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, TtsNotificationBridge.totalMs)
                }
                session.setMetadata(metaBuilder.build())

                val actions = PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_STOP
                val (stateCode, speed) = TtsNotificationBridge.computeMediaPlaybackState(
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    keepForeground = keepForeground,
                    speed = TtsNotificationBridge.playbackSpeed
                )
                val posMs = if (TtsNotificationBridge.totalMs > 0L) {
                    TtsNotificationBridge.elapsedMs.coerceIn(0L, TtsNotificationBridge.totalMs)
                } else {
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN
                }
                val pbState = PlaybackState.Builder()
                    .setActions(actions)
                    .setState(stateCode, posMs, speed, SystemClock.elapsedRealtime())
                    .build()
                session.setPlaybackState(pbState)
                session.isActive = true
            }
        }

        val notification = buildNotificationSafely()
        if (isActiveSession) {
            mainHandler.removeCallbacks(pendingDetachRunnable)
            if (isInForeground) {
                runCatching {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, notification)
                }
            } else if (!promoteToForeground(notification)) {
                runCatching {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, notification)
                }
            }
        } else {
            if (TtsNotificationBridge.isNotificationEnabled && TtsNotificationBridge.hasShownSessionNotification) {
                runCatching {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, notification)
                }
            }
            // Defer detaching foreground briefly so chapter/page transitions in the background
            // never drop FGS priority and trigger ForegroundServiceStartNotAllowedException.
            mainHandler.removeCallbacks(pendingDetachRunnable)
            mainHandler.postDelayed(pendingDetachRunnable, PAUSE_DETACH_DELAY_MS)
        }
    }

    private fun promoteToForeground(notification: Notification): Boolean {
        val primaryAttempt = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isInForeground = true
            true
        } catch (_: Throwable) {
            isInForeground = false
            false
        }
        if (primaryAttempt) return true

        return try {
            @Suppress("DEPRECATION")
            startForeground(NOTIFICATION_ID, notification)
            isInForeground = true
            true
        } catch (_: Throwable) {
            isInForeground = false
            false
        }
    }

    internal fun stopForegroundAndSelf() {
        mainHandler.removeCallbacks(pendingDetachRunnable)
        releaseWakeLock()
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isInForeground = false
        }
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(NOTIFICATION_ID)
        }
        runCatching { stopSelf() }
    }

    private fun syncWakeLock(acquire: Boolean) {
        if (acquire) {
            if (wakeLock == null) {
                val pm = runCatching { getSystemService(Context.POWER_SERVICE) as? PowerManager }.getOrNull()
                wakeLock = runCatching {
                    pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GlowReader:TtsPlaybackLock")?.apply {
                        setReferenceCounted(false)
                    }
                }.getOrNull()
            }
            val now = SystemClock.elapsedRealtime()
            val needsRenew = wakeLock?.isHeld == false || (now - lastWakeLockAcquireMs) >= WAKELOCK_RENEW_INTERVAL_MS
            if (needsRenew) {
                runCatching {
                    wakeLock?.acquire(WAKELOCK_TIMEOUT_MS)
                    lastWakeLockAcquireMs = now
                }
            }
        } else {
            // Keep WakeLock during the brief pause grace window only while active; release on pause.
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        lastWakeLockAcquireMs = 0L
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Leitura em Voz Alta",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Controles do reprodutor de áudio e audiolivro do GlowReader"
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotificationSafely(): Notification {
        if (!TtsNotificationBridge.isNotificationEnabled) {
            return buildMinimalNotification()
        }
        return runCatching { buildNotification() }.getOrElse { buildMinimalNotification() }
    }

    private fun buildMinimalNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        val active = TtsNotificationBridge.isPlaying || TtsNotificationBridge.isBuffering || TtsNotificationBridge.keepForeground
        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(TtsNotificationBridge.bookTitle.ifBlank { "GlowReader" })
            .setContentText(TtsNotificationBridge.chapterTitle.ifBlank { "Leitura em voz alta" })
            .setOngoing(active)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevPending = actionPendingIntent(ACTION_PREV, 1, foreground = true)
        val playPausePending = actionPendingIntent(ACTION_PLAY_PAUSE, 2, foreground = true)
        val nextPending = actionPendingIntent(ACTION_NEXT, 3, foreground = true)
        val stopPending = actionPendingIntent(ACTION_STOP, 4, foreground = false)

        val isPlaying = TtsNotificationBridge.isPlaying
        val isBuffering = TtsNotificationBridge.isBuffering
        val keepForeground = TtsNotificationBridge.keepForeground
        val isActiveSession = isPlaying || isBuffering || keepForeground
        val playPauseLabel = if (isActiveSession) "Pausar" else "Ouvir"
        val playPauseIcon = if (isActiveSession) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play

        val sub = buildString {
            append(TtsNotificationBridge.chapterTitle.ifBlank { "Leitura em voz alta" })
            val extraText = when {
                isBuffering && TtsNotificationBridge.subtitle.isNotBlank() ->
                    "Preparando... • ${TtsNotificationBridge.subtitle}"
                isBuffering -> "Preparando áudio..."
                TtsNotificationBridge.subtitle.isNotBlank() -> TtsNotificationBridge.subtitle
                keepForeground && !isPlaying -> "Preparando próximo capítulo..."
                else -> ""
            }
            if (extraText.isNotBlank()) {
                append(" • ")
                append(extraText)
            }
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            "Anterior",
            prevPending
        ).build()
        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(this, playPauseIcon),
            playPauseLabel,
            playPausePending
        ).build()
        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Próximo",
            nextPending
        ).build()
        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            "Parar",
            stopPending
        ).build()

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        mediaSession?.sessionToken?.let { token ->
            mediaStyle.setMediaSession(token)
        }

        return builder
            .setSmallIcon(R.drawable.ic_notification_audio)
            .setContentTitle(TtsNotificationBridge.bookTitle.ifBlank { "GlowReader" })
            .setContentText(sub)
            .setSubText("GlowReader Áudio")
            .setContentIntent(contentPending)
            .setOngoing(isActiveSession)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setDeleteIntent(stopPending)
            .setStyle(mediaStyle)
            .build()
    }

    private fun actionPendingIntent(action: String, requestCode: Int, foreground: Boolean): PendingIntent {
        val intent = Intent(this, TtsPlaybackService::class.java).apply {
            this.action = action
            putExtra(EXTRA_STARTED_FOREGROUND, foreground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (foreground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(this, requestCode, intent, flags)
        } else {
            PendingIntent.getService(this, requestCode, intent, flags)
        }
    }

    companion object {
        const val CHANNEL_ID = "glowreader_tts_channel"
        const val NOTIFICATION_ID = 4107
        internal const val PAUSE_DETACH_DELAY_MS = 4_000L
        private const val WAKELOCK_TIMEOUT_MS = 90L * 60L * 1000L
        private const val WAKELOCK_RENEW_INTERVAL_MS = 30L * 60L * 1000L

        const val EXTRA_STARTED_FOREGROUND = "extra_started_foreground"
        const val ACTION_UPDATE = "com.example.tts.ACTION_UPDATE"
        const val ACTION_PLAY_PAUSE = "com.example.tts.ACTION_PLAY_PAUSE"
        const val ACTION_PREV = "com.example.tts.ACTION_PREV"
        const val ACTION_NEXT = "com.example.tts.ACTION_NEXT"
        const val ACTION_STOP = "com.example.tts.ACTION_STOP"
        const val ACTION_STOP_SERVICE = "com.example.tts.ACTION_STOP_SERVICE"
    }
}
