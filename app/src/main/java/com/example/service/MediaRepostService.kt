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
    private var defaultArtwork: Bitmap? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        defaultArtwork = runCatching {
            BitmapFactory.decodeResource(resources, R.drawable.ic_app_foreground_1797123262203)
        }.getOrNull()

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
                val album = intent?.getStringExtra(EXTRA_ALBUM).orEmpty().trim()
                val sourceApp = intent?.getStringExtra(EXTRA_SOURCE_APP).orEmpty().trim()
                val artworkKey = intent?.getStringExtra(EXTRA_ARTWORK_KEY)

                if (title.isBlank() && artist.isBlank()) {
                    stopBroadcasting()
                    return START_NOT_STICKY
                }

                val safeTitle = title.ifBlank { getString(R.string.notification_default_station) }
                val safeArtist = artist.ifBlank { sourceApp.ifBlank { getString(R.string.app_name) } }
                val artworkBitmap = ArtworkCache.get(artworkKey) ?: defaultArtwork

                updateMediaSession(safeTitle, safeArtist, album, artworkBitmap)
                val notification = buildMediaNotification(safeTitle, safeArtist, album, artworkBitmap)

                val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }

                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
                MediaRepostStateHolder.setActive(
                    title = safeTitle,
                    artist = safeArtist,
                    album = album,
                    sourceApp = sourceApp,
                    artworkKey = artworkKey
                )
            }
        }
        return START_STICKY
    }

    private fun updateMediaSession(
        title: String,
        artist: String,
        album: String,
        artwork: Bitmap?
    ) {
        val session = mediaSession ?: return
        val metadataBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, artist)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, -1L)

        if (album.isNotBlank()) {
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_ALBUM, album)
        }
        artwork?.let { art ->
            metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
            metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, art)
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
        album: String,
        artwork: Bitmap?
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
            .setSubText(album.ifBlank { null })
            .setLargeIcon(artwork)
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
        mediaSession?.let { session ->
            session.isActive = false
            session.release()
        }
        mediaSession = null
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
        const val EXTRA_ALBUM = "extra_album"
        const val EXTRA_SOURCE_APP = "extra_source_app"
        const val EXTRA_ARTWORK_KEY = "extra_artwork_key"

        fun startOrUpdate(
            context: Context,
            title: String,
            artist: String,
            album: String,
            sourceApp: String,
            artworkKey: String? = null
        ) {
            val intent = Intent(context, MediaRepostService::class.java).apply {
                action = ACTION_UPDATE_MEDIA
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_ALBUM, album)
                putExtra(EXTRA_SOURCE_APP, sourceApp)
                if (!artworkKey.isNullOrBlank()) {
                    putExtra(EXTRA_ARTWORK_KEY, artworkKey)
                }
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
