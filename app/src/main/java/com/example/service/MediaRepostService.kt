package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.example.MainActivity
import com.example.R
import com.example.model.PlaybackTiming

class MediaRepostService : Service() {

    private var mediaSession: MediaSessionCompat? = null
    private var appIconBitmap: Bitmap? = null
    private var lastTitle: String? = null
    private var lastArtist: String? = null
    private var lastTiming: PlaybackTiming = PlaybackTiming()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        appIconBitmap = decodeCompactAppIcon()

        mediaSession = MediaSessionCompat(this, "UnCuteMediaNotiRepostSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onStop() {
                    stopBroadcasting()
                }

                override fun onPause() {
                    stopBroadcasting()
                }

                override fun onSeekTo(pos: Long) {
                    if (lastTiming.hasFiniteDuration) {
                        NotificationListenerBridge.seekActiveSource(pos)
                    }
                }
            })
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopBroadcasting()
                return START_NOT_STICKY
            }

            ACTION_UPDATE_TIMING -> {
                val activeTitle = lastTitle
                val activeArtist = lastArtist
                if (!MediaRepostStateHolder.state.value.isActive || activeTitle == null || activeArtist == null) {
                    return START_NOT_STICKY
                }
                val timing = extractTimingFromIntent(intent)
                val durationChanged = timing.durationMs != lastTiming.durationMs
                lastTiming = timing
                val icon = appIconBitmap ?: decodeCompactAppIcon().also { appIconBitmap = it }
                if (durationChanged) {
                    updateSessionMetadata(activeTitle, activeArtist, icon, timing)
                }
                updateSessionPlaybackState(timing)
                return START_STICKY
            }

            ACTION_UPDATE_MEDIA, null -> {
                val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().trim()
                val artist = intent?.getStringExtra(EXTRA_ARTIST).orEmpty().trim()
                val sourceApp = intent?.getStringExtra(EXTRA_SOURCE_APP).orEmpty().trim()
                val sourcePackage = intent?.getStringExtra(EXTRA_SOURCE_PACKAGE).orEmpty().trim()
                val timing = extractTimingFromIntent(intent)

                if (title.isBlank() && artist.isBlank()) {
                    stopBroadcasting()
                    return START_NOT_STICKY
                }

                val safeTitle = title.ifBlank { getString(R.string.notification_default_station) }
                val safeArtist = artist.ifBlank { sourceApp.ifBlank { getString(R.string.app_name) } }
                val icon = appIconBitmap ?: decodeCompactAppIcon().also { appIconBitmap = it }

                if (sourcePackage.isNotBlank()) {
                    NotificationListenerBridge.trackSourcePlayback(sourcePackage)
                } else {
                    NotificationListenerBridge.stopTrackingSourcePlayback()
                }

                if (
                    MediaRepostStateHolder.state.value.isActive &&
                    safeTitle == lastTitle &&
                    safeArtist == lastArtist
                ) {
                    if (timing != lastTiming) {
                        val durationChanged = timing.durationMs != lastTiming.durationMs
                        lastTiming = timing
                        if (durationChanged) {
                            updateSessionMetadata(safeTitle, safeArtist, icon, timing)
                        }
                        updateSessionPlaybackState(timing)
                    }
                    return START_STICKY
                }

                lastTitle = safeTitle
                lastArtist = safeArtist
                lastTiming = timing

                updateMediaSession(safeTitle, safeArtist, icon, timing)
                val notification = buildMediaNotification(safeTitle, safeArtist, icon)

                val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }

                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
                MediaRepostStateHolder.setActive(
                    title = safeTitle,
                    artist = safeArtist,
                    sourceApp = sourceApp
                )
            }
        }
        return START_STICKY
    }

    private fun extractTimingFromIntent(intent: Intent?): PlaybackTiming {
        if (intent == null) return PlaybackTiming()
        return PlaybackTiming(
            durationMs = intent.getLongExtra(EXTRA_DURATION_MS, -1L),
            positionMs = intent.getLongExtra(EXTRA_POSITION_MS, -1L),
            playbackSpeed = intent.getFloatExtra(EXTRA_PLAYBACK_SPEED, 1.0f),
            isPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, true),
            positionUpdateTimeMs = intent.getLongExtra(EXTRA_POSITION_UPDATE_TIME_MS, 0L)
        )
    }

    private fun decodeCompactAppIcon(): Bitmap? = runCatching {
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inSampleSize = 8 // 1024px -> 128x128px (~64 KB instead of multi-MB upscaled bitmap)
        }
        BitmapFactory.decodeResource(resources, R.drawable.ic_app_foreground_1797123262203, options)
    }.getOrNull()

    private fun updateMediaSession(
        title: String,
        artist: String,
        icon: Bitmap?,
        timing: PlaybackTiming
    ) {
        updateSessionMetadata(title, artist, icon, timing)
        updateSessionPlaybackState(timing)
        mediaSession?.isActive = true
    }

    private fun updateSessionMetadata(
        title: String,
        artist: String,
        icon: Bitmap?,
        timing: PlaybackTiming
    ) {
        val session = mediaSession ?: return
        val metadataBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, artist)

        // Only attach METADATA_KEY_DURATION for finite-length tracks (e.g. local files).
        // Omitting it for live radio streams keeps Android's MediaStyle clock/seekbar hidden.
        if (timing.hasFiniteDuration) {
            metadataBuilder.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, timing.durationMs)
        }

        icon?.let { art ->
            metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
        }

        session.setMetadata(metadataBuilder.build())
    }

    private fun updateSessionPlaybackState(timing: PlaybackTiming) {
        val session = mediaSession ?: return
        val baseActions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_STOP

        val playbackState = if (timing.hasFiniteDuration) {
            val state = if (timing.isPlaying) {
                PlaybackStateCompat.STATE_PLAYING
            } else {
                PlaybackStateCompat.STATE_PAUSED
            }
            val position = timing.positionMs.coerceAtLeast(0L)
            val speed = if (timing.isPlaying) {
                timing.playbackSpeed.takeIf { it > 0f } ?: 1.0f
            } else {
                0f
            }
            val updateTime = timing.positionUpdateTimeMs.takeIf { it > 0L }
                ?: SystemClock.elapsedRealtime()

            PlaybackStateCompat.Builder()
                .setActions(baseActions or PlaybackStateCompat.ACTION_SEEK_TO)
                .setState(state, position, speed, updateTime)
                .build()
        } else {
            PlaybackStateCompat.Builder()
                .setActions(baseActions)
                .setState(
                    PlaybackStateCompat.STATE_PLAYING,
                    PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN,
                    1.0f
                )
                .build()
        }

        session.setPlaybackState(playbackState)
    }

    private fun buildMediaNotification(
        title: String,
        artist: String,
        icon: Bitmap?
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, MediaRepostService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val mediaStyle = MediaStyle()
            .setShowActionsInCompactView(0)
        mediaSession?.sessionToken?.let { token ->
            mediaStyle.setMediaSession(token)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_radio_broadcast)
            .setContentTitle(title)
            .setContentText(artist)
            .setLargeIcon(icon)
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                NotificationCompat.Action(
                    android.R.drawable.ic_media_pause,
                    getString(R.string.notification_action_stop),
                    stopPendingIntent
                )
            )
            .setStyle(mediaStyle)
            .build()
    }

    private fun stopBroadcasting() {
        NotificationListenerBridge.stopTrackingSourcePlayback()
        lastTitle = null
        lastArtist = null
        lastTiming = PlaybackTiming()
        mediaSession?.let { session ->
            session.setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setState(PlaybackStateCompat.STATE_STOPPED, 0L, 0f)
                    .build()
            )
            session.isActive = false
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        MediaRepostStateHolder.setStopped()
        stopSelf()
    }

    override fun onDestroy() {
        NotificationListenerBridge.stopTrackingSourcePlayback()
        lastTitle = null
        lastArtist = null
        lastTiming = PlaybackTiming()
        mediaSession?.let { session ->
            session.isActive = false
            session.release()
        }
        mediaSession = null
        appIconBitmap?.recycle()
        appIconBitmap = null
        MediaRepostStateHolder.setStopped()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "media_repost_channel"
        const val NOTIFICATION_ID = 4201

        const val ACTION_UPDATE_MEDIA = "com.uncute.medianotirepost.action.UPDATE_MEDIA"
        const val ACTION_UPDATE_TIMING = "com.uncute.medianotirepost.action.UPDATE_TIMING"
        const val ACTION_STOP = "com.uncute.medianotirepost.action.STOP"

        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_ARTIST = "extra_artist"
        const val EXTRA_SOURCE_APP = "extra_source_app"
        const val EXTRA_SOURCE_PACKAGE = "extra_source_package"
        const val EXTRA_DURATION_MS = "extra_duration_ms"
        const val EXTRA_POSITION_MS = "extra_position_ms"
        const val EXTRA_PLAYBACK_SPEED = "extra_playback_speed"
        const val EXTRA_IS_PLAYING = "extra_is_playing"
        const val EXTRA_POSITION_UPDATE_TIME_MS = "extra_position_update_time_ms"

        fun startOrUpdate(
            context: Context,
            title: String,
            artist: String,
            sourceApp: String,
            sourcePackage: String = "",
            timing: PlaybackTiming = PlaybackTiming()
        ) {
            val intent = Intent(context, MediaRepostService::class.java).apply {
                action = ACTION_UPDATE_MEDIA
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_SOURCE_APP, sourceApp)
                putExtra(EXTRA_SOURCE_PACKAGE, sourcePackage)
                putExtra(EXTRA_DURATION_MS, timing.durationMs)
                putExtra(EXTRA_POSITION_MS, timing.positionMs)
                putExtra(EXTRA_PLAYBACK_SPEED, timing.playbackSpeed)
                putExtra(EXTRA_IS_PLAYING, timing.isPlaying)
                putExtra(EXTRA_POSITION_UPDATE_TIME_MS, timing.positionUpdateTimeMs)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun updateTiming(
            context: Context,
            timing: PlaybackTiming
        ) {
            if (!MediaRepostStateHolder.state.value.isActive) return
            val intent = Intent(context, MediaRepostService::class.java).apply {
                action = ACTION_UPDATE_TIMING
                putExtra(EXTRA_DURATION_MS, timing.durationMs)
                putExtra(EXTRA_POSITION_MS, timing.positionMs)
                putExtra(EXTRA_PLAYBACK_SPEED, timing.playbackSpeed)
                putExtra(EXTRA_IS_PLAYING, timing.isPlaying)
                putExtra(EXTRA_POSITION_UPDATE_TIME_MS, timing.positionUpdateTimeMs)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, MediaRepostService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
