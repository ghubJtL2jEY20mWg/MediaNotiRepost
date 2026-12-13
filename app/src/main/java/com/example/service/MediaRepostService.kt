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
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.example.MainActivity
import com.example.R

class MediaRepostService : Service() {

    private var mediaSession: MediaSessionCompat? = null
    private var appIconBitmap: Bitmap? = null
    private var lastTitle: String? = null
    private var lastArtist: String? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        appIconBitmap = decodeCompactAppIcon()

        mediaSession = MediaSessionCompat(this, "MediaNotiRepostSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onStop() {
                    stopBroadcasting()
                }

                override fun onPause() {
                    stopBroadcasting()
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

            ACTION_UPDATE_MEDIA, null -> {
                val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().trim()
                val artist = intent?.getStringExtra(EXTRA_ARTIST).orEmpty().trim()
                val sourceApp = intent?.getStringExtra(EXTRA_SOURCE_APP).orEmpty().trim()

                if (title.isBlank() && artist.isBlank()) {
                    stopBroadcasting()
                    return START_NOT_STICKY
                }

                val safeTitle = title.ifBlank { getString(R.string.notification_default_station) }
                val safeArtist = artist.ifBlank { sourceApp.ifBlank { getString(R.string.app_name) } }

                if (
                    MediaRepostStateHolder.state.value.isActive &&
                    safeTitle == lastTitle &&
                    safeArtist == lastArtist
                ) {
                    return START_STICKY
                }

                lastTitle = safeTitle
                lastArtist = safeArtist

                val icon = appIconBitmap ?: decodeCompactAppIcon().also { appIconBitmap = it }
                updateMediaSession(safeTitle, safeArtist, icon)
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
        icon: Bitmap?
    ) {
        val session = mediaSession ?: return
        val metadataBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, artist)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, -1L)

        icon?.let { art ->
            metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
        }

        session.setMetadata(metadataBuilder.build())
        session.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or
                        PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_STOP
                )
                .setState(PlaybackStateCompat.STATE_PLAYING, 0L, 1.0f)
                .build()
        )
        session.isActive = true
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
        lastTitle = null
        lastArtist = null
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
        lastTitle = null
        lastArtist = null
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

        const val ACTION_UPDATE_MEDIA = "com.medianotirepost.app.action.UPDATE_MEDIA"
        const val ACTION_STOP = "com.medianotirepost.app.action.STOP"

        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_ARTIST = "extra_artist"
        const val EXTRA_SOURCE_APP = "extra_source_app"

        fun startOrUpdate(
            context: Context,
            title: String,
            artist: String,
            sourceApp: String
        ) {
            val intent = Intent(context, MediaRepostService::class.java).apply {
                action = ACTION_UPDATE_MEDIA
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_SOURCE_APP, sourceApp)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MediaRepostService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
