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
            // Active background media playback on Android 8+ requires an active Foreground Service.
            hasShownSessionNotification = true
            val intent = Intent(appCtx, TtsPlaybackService::class.java).apply {
                action = TtsPlaybackService.ACTION_UPDATE
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }
        } else if (!enabled) {
            dismiss(appCtx)
        } else if (hasShownSessionNotification && isServiceRunning) {
            val intent = Intent(appCtx, TtsPlaybackService::class.java).apply {
                action = TtsPlaybackService.ACTION_UPDATE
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
        ensureNotificationChannel()
        initMediaSession()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        if (mediaSession == null) initMediaSession()

        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                TtsNotificationBridge.onPlayPause?.invoke()
                updateMediaSessionAndNotification()
            }
            ACTION_PREV -> {
                TtsNotificationBridge.onPrevious?.invoke()
                updateMediaSessionAndNotification()
            }
            ACTION_NEXT -> {
                TtsNotificationBridge.onNext?.invoke()
                updateMediaSessionAndNotification()
            }
            ACTION_STOP -> {
                TtsNotificationBridge.onStop?.invoke()
                stopForegroundAndSelf()
            }
            ACTION_STOP_SERVICE -> {
                stopForegroundAndSelf()
            }
            else -> {
                if (!TtsNotificationBridge.isNotificationEnabled && !TtsNotificationBridge.isPlaying) {
                    if (!isInForeground) {
                        // Satisfy startForeground contract safely before stopping if launched via startForegroundService
                        promoteToForeground(buildNotification())
                    }
                    stopForegroundAndSelf()
                } else {
                    updateMediaSessionAndNotification()
                }
            }
        }
        return START_STICKY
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
                    TtsNotificationBridge.onPlayPause?.invoke()
                }
                updateMediaSessionAndNotification()
            }

            override fun onPause() {
                if (TtsNotificationBridge.isPlaying) {
                    TtsNotificationBridge.onPlayPause?.invoke()
                }
                updateMediaSessionAndNotification()
            }

            override fun onSkipToNext() {
                TtsNotificationBridge.onNext?.invoke()
                updateMediaSessionAndNotification()
            }

            override fun onSkipToPrevious() {
                TtsNotificationBridge.onPrevious?.invoke()
                updateMediaSessionAndNotification()
            }

            override fun onStop() {
                TtsNotificationBridge.onStop?.invoke()
                stopForegroundAndSelf()
            }
        })
        session.isActive = true
        mediaSession = session
    }

    private fun updateMediaSessionAndNotification() {
        val isPlaying = TtsNotificationBridge.isPlaying
        syncWakeLock(isPlaying)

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

        val notification = buildNotification()
        if (isPlaying) {
            promoteToForeground(notification)
        } else {
            runCatching {
                if (isInForeground) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                    isInForeground = false
                }
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun promoteToForeground(notification: Notification) {
        try {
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
        } catch (_: Exception) {
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun stopForegroundAndSelf() {
        releaseWakeLock()
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isInForeground = false
        }
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIFICATION_ID)
        }
        stopSelf()
    }

    private fun syncWakeLock(acquire: Boolean) {
        if (acquire) {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GlowReader:TtsPlaybackLock")?.apply {
                    setReferenceCounted(false)
                }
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
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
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

        const val ACTION_UPDATE = "com.example.tts.ACTION_UPDATE"
        const val ACTION_PLAY_PAUSE = "com.example.tts.ACTION_PLAY_PAUSE"
        const val ACTION_PREV = "com.example.tts.ACTION_PREV"
        const val ACTION_NEXT = "com.example.tts.ACTION_NEXT"
        const val ACTION_STOP = "com.example.tts.ACTION_STOP"
        const val ACTION_STOP_SERVICE = "com.example.tts.ACTION_STOP_SERVICE"
    }
}
