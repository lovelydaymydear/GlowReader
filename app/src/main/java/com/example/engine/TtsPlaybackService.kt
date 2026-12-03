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
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object TtsNotificationBridge {
    @Volatile var isNotificationEnabled: Boolean = true
    @Volatile var isPlaying: Boolean = false
    @Volatile var bookTitle: String = "GlowReader"
    @Volatile var chapterTitle: String = "Leitura em voz alta"
    @Volatile var subtitle: String = ""
    @Volatile var isServiceRunning: Boolean = false

    @Volatile var onPlayPause: (() -> Unit)? = null
    @Volatile var onPrevious: (() -> Unit)? = null
    @Volatile var onNext: (() -> Unit)? = null
    @Volatile var onStop: (() -> Unit)? = null

    private var hasShownSessionNotification = false

    fun syncPlayback(
        context: Context,
        enabled: Boolean,
        playing: Boolean,
        book: String,
        chapter: String,
        extra: String = ""
    ) {
        val appCtx = context.applicationContext
        isNotificationEnabled = enabled
        isPlaying = playing
        if (book.isNotBlank()) bookTitle = book
        if (chapter.isNotBlank()) chapterTitle = chapter
        subtitle = extra

        if (playing) {
            if (!enabled && !isServiceRunning) return
            val canPostNotifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    appCtx,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            hasShownSessionNotification = true
            if (enabled && canPostNotifications) {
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
            } else {
                // Without POST_NOTIFICATIONS granted yet (Android 13+), use a regular bound-style
                // service start while in-app so MediaSession/WakeLock work without FGS crashes.
                val regularIntent = Intent(appCtx, TtsPlaybackService::class.java).apply {
                    action = TtsPlaybackService.ACTION_UPDATE
                    putExtra(TtsPlaybackService.EXTRA_STARTED_FOREGROUND, false)
                }
                runCatching { appCtx.startService(regularIntent) }
            }
        } else if (!enabled) {
            dismiss(appCtx)
        } else if (hasShownSessionNotification && isServiceRunning) {
            val intent = Intent(appCtx, TtsPlaybackService::class.java).apply {
                action = TtsPlaybackService.ACTION_UPDATE
                putExtra(TtsPlaybackService.EXTRA_STARTED_FOREGROUND, false)
            }
            runCatching {
                appCtx.startService(intent)
            }
        }
    }

    fun dismiss(context: Context) {
        val appCtx = context.applicationContext
        hasShownSessionNotification = false
        isPlaying = false
        if (isServiceRunning) {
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

    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isInForeground = false

    override fun onCreate() {
        super.onCreate()
        TtsNotificationBridge.isServiceRunning = true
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
        // Android 12+ throws ForegroundServiceDidNotStartInTimeException if startForegroundService()
        // is not immediately followed by startForeground() inside onStartCommand().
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
                runCatching { TtsNotificationBridge.onStop?.invoke() }
                stopForegroundAndSelf()
            }
            ACTION_STOP_SERVICE -> {
                stopForegroundAndSelf()
            }
            else -> {
                if (!TtsNotificationBridge.isNotificationEnabled && !TtsNotificationBridge.isPlaying) {
                    stopForegroundAndSelf()
                } else if (!TtsNotificationBridge.isPlaying && startedAsForeground) {
                    stopForegroundAndSelf()
                } else {
                    runCatching { updateMediaSessionAndNotification() }
                }
            }
        }
        return if (TtsNotificationBridge.isPlaying) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        TtsNotificationBridge.isServiceRunning = false
        isInForeground = false
        releaseWakeLock()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private fun initMediaSession() {
        val session = MediaSession(this, "GlowReaderMediaSession")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                if (!TtsNotificationBridge.isPlaying) {
                    runCatching { TtsNotificationBridge.onPlayPause?.invoke() }
                }
                runCatching { updateMediaSessionAndNotification() }
            }

            override fun onPause() {
                if (TtsNotificationBridge.isPlaying) {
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
                runCatching { TtsNotificationBridge.onStop?.invoke() }
                stopForegroundAndSelf()
            }
        })
        session.isActive = true
        mediaSession = session
    }

    private fun updateMediaSessionAndNotification() {
        val isPlaying = TtsNotificationBridge.isPlaying
        syncWakeLock(isPlaying)

        runCatching {
            mediaSession?.let { session ->
                val metadata = MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, TtsNotificationBridge.chapterTitle)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, TtsNotificationBridge.bookTitle)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, "GlowReader")
                    .build()
                session.setMetadata(metadata)

                val actions = PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_STOP
                val stateCode = if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
                val pbState = PlaybackState.Builder()
                    .setActions(actions)
                    .setState(stateCode, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1.0f)
                    .build()
                session.setPlaybackState(pbState)
                session.isActive = true
            }
        }

        val notification = buildNotificationSafely()
        if (isPlaying) {
            if (!promoteToForeground(notification)) {
                runCatching {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, notification)
                }
            }
        } else {
            runCatching {
                if (isInForeground) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                    isInForeground = false
                }
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIFICATION_ID, notification)
            }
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

        // Last-resort plain startForeground without typed flag on devices with restricted mediaPlayback FGS state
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

    private fun stopForegroundAndSelf() {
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
            runCatching {
                if (wakeLock?.isHeld == false) {
                    wakeLock?.acquire(90 * 60 * 1000L)
                }
            }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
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
        return runCatching { buildNotification() }.getOrElse { buildMinimalNotification() }
    }

    private fun buildMinimalNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(TtsNotificationBridge.bookTitle.ifBlank { "GlowReader" })
            .setContentText(TtsNotificationBridge.chapterTitle.ifBlank { "Leitura em voz alta" })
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

        val prevPending = actionPendingIntent(ACTION_PREV, 1)
        val playPausePending = actionPendingIntent(ACTION_PLAY_PAUSE, 2)
        val nextPending = actionPendingIntent(ACTION_NEXT, 3)
        val stopPending = actionPendingIntent(ACTION_STOP, 4)

        val isPlaying = TtsNotificationBridge.isPlaying
        val playPauseLabel = if (isPlaying) "Pausar" else "Ouvir"
        val playPauseIcon = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play

        val sub = buildString {
            append(TtsNotificationBridge.chapterTitle)
            if (TtsNotificationBridge.subtitle.isNotBlank()) {
                append(" • ")
                append(TtsNotificationBridge.subtitle)
            }
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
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
            .setContentTitle(TtsNotificationBridge.bookTitle)
            .setContentText(sub)
            .setSubText("GlowReader Áudio")
            .setContentIntent(contentPending)
            .setOngoing(isPlaying)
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

    private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TtsPlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_ID = "glowreader_tts_channel"
        const val NOTIFICATION_ID = 4107

        const val EXTRA_STARTED_FOREGROUND = "extra_started_foreground"
        const val ACTION_UPDATE = "com.example.tts.ACTION_UPDATE"
        const val ACTION_PLAY_PAUSE = "com.example.tts.ACTION_PLAY_PAUSE"
        const val ACTION_PREV = "com.example.tts.ACTION_PREV"
        const val ACTION_NEXT = "com.example.tts.ACTION_NEXT"
        const val ACTION_STOP = "com.example.tts.ACTION_STOP"
        const val ACTION_STOP_SERVICE = "com.example.tts.ACTION_STOP_SERVICE"
    }
}
