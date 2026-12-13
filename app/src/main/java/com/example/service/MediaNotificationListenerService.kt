package com.example.service

import android.app.Notification
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.data.AppPreferencesRepository
import com.example.engine.TrackExtractionEngine
import com.example.model.CapturedTrackInput
import com.example.model.ExtractionConfig
import com.example.model.InputSourceKind
import com.example.model.RawMetadataBundle
import com.example.model.RepostHistoryEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

class MediaNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var repository: AppPreferencesRepository

    @Volatile
    private var lastAutoRepostSignature: String? = null

    override fun onCreate() {
        super.onCreate()
        repository = AppPreferencesRepository(applicationContext)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationListenerBridge.attachService(this)
        scanActiveNotifications(triggerAutoRepost = true)
    }

    override fun onListenerDisconnected() {
        NotificationListenerBridge.detachService(this)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        // CRITICAL: Strictly ignore our own packageName to prevent infinite repost loops
        if (sbn.packageName == packageName) return

        val captured = extractMediaNotification(sbn) ?: return
        NotificationListenerBridge.onMediaNotificationCaptured(captured)
        maybeAutoRepost(captured)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        // Leave existing repost active until user stops or a new track arrives
    }

    fun scanActiveNotifications(triggerAutoRepost: Boolean): Int {
        val activeList = runCatching { activeNotifications }.getOrNull() ?: return 0
        var count = 0
        var latestCaptured: CapturedTrackInput? = null

        for (sbn in activeList) {
            if (sbn == null || sbn.packageName == packageName) continue
            val captured = extractMediaNotification(sbn) ?: continue
            NotificationListenerBridge.onMediaNotificationCaptured(captured)
            latestCaptured = captured
            count++
        }

        if (triggerAutoRepost && latestCaptured != null) {
            maybeAutoRepost(latestCaptured)
        }
        return count
    }

    private fun isMediaNotification(notification: Notification): Boolean {
        val extras = notification.extras ?: return false
        val hasMediaSession = extras.containsKey(Notification.EXTRA_MEDIA_SESSION) &&
            @Suppress("DEPRECATION")
            extras.get(Notification.EXTRA_MEDIA_SESSION) != null
        val isTransportCategory = notification.category == Notification.CATEGORY_TRANSPORT
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isMediaStyleTemplate = template.contains("MediaStyle", ignoreCase = true)
        return hasMediaSession || isTransportCategory || isMediaStyleTemplate
    }

    private fun extractMediaNotification(sbn: StatusBarNotification): CapturedTrackInput? {
        val notification = sbn.notification ?: return null
        if (!isMediaNotification(notification)) return null

        val extras = notification.extras ?: return null
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val rawText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        val rawSubText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty().trim()
        val rawInfoText = extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString().orEmpty().trim()
        val rawBigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty().trim()

        if (rawTitle.isBlank() && rawText.isBlank() && rawSubText.isBlank() && rawBigText.isBlank()) {
            return null
        }

        val appLabel = resolveAppLabel(sbn.packageName)
        val inputId = "noti_${UUID.randomUUID()}"
        val artwork = extractArtwork(notification)
        val artworkKey = if (artwork != null) {
            val key = "art_${sbn.packageName}_${System.currentTimeMillis()}"
            ArtworkCache.put(key, artwork)
            key
        } else {
            null
        }

        val bundle = RawMetadataBundle(
            sourceLabel = appLabel,
            sourcePackage = sbn.packageName,
            rawTitle = rawTitle,
            rawText = rawText,
            rawSubText = rawSubText,
            rawInfoText = rawInfoText,
            rawBigText = rawBigText
        )

        return CapturedTrackInput(
            id = inputId,
            metadata = bundle,
            timestampMs = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
            sourceKind = InputSourceKind.NOTIFICATION,
            artworkKey = artworkKey
        )
    }

    private fun maybeAutoRepost(captured: CapturedTrackInput) {
        serviceScope.launch {
            val autoRepostEnabled = runCatching { repository.autoRepostOnIntakeFlow.first() }.getOrDefault(false)
            if (!autoRepostEnabled) return@launch

            val rules = runCatching { repository.rulesFlow.first() }.getOrDefault(emptyList())
            val matchedRule = TrackExtractionEngine.findMatchingRule(captured.metadata, rules)
            val config = matchedRule?.config ?: ExtractionConfig()
            val extracted = TrackExtractionEngine.extract(captured.metadata, config)

            val cleanTitle = extracted.cleanTitle.trim()
            val cleanArtist = extracted.cleanArtist.trim()
            val cleanAlbum = extracted.cleanAlbum.trim()

            if (cleanTitle.isBlank() && cleanArtist.isBlank()) return@launch

            val signature = "$cleanTitle|$cleanArtist|$cleanAlbum"
            if (signature == lastAutoRepostSignature && MediaRepostStateHolder.state.value.isActive) {
                return@launch
            }
            lastAutoRepostSignature = signature

            val sourceApp = captured.metadata.sourceLabel.ifBlank { captured.metadata.sourcePackage }

            MediaRepostService.startOrUpdate(
                context = applicationContext,
                title = cleanTitle,
                artist = cleanArtist,
                album = cleanAlbum,
                sourceApp = sourceApp,
                artworkKey = captured.artworkKey
            )

            repository.appendHistory(
                RepostHistoryEntry(
                    id = UUID.randomUUID().toString(),
                    timestampMs = System.currentTimeMillis(),
                    sourceApp = sourceApp,
                    cleanArtist = cleanArtist,
                    cleanTitle = cleanTitle,
                    cleanAlbum = cleanAlbum
                )
            )
        }
    }

    private fun resolveAppLabel(pkg: String): String {
        return try {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(pkg, 0)
            }
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    private fun extractArtwork(notification: Notification): Bitmap? {
        runCatching {
            val largeIcon = notification.getLargeIcon()
            if (largeIcon != null) {
                val drawable = largeIcon.loadDrawable(this)
                if (drawable != null) {
                    return drawableToBitmap(drawable)
                }
            }
        }

        val extras = notification.extras ?: return null
        val extraBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(Notification.EXTRA_LARGE_ICON_BIG, Bitmap::class.java)
                ?: extras.getParcelable(Notification.EXTRA_LARGE_ICON, Bitmap::class.java)
        } else {
            @Suppress("DEPRECATION")
            (extras.getParcelable(Notification.EXTRA_LARGE_ICON_BIG) as? Bitmap)
                ?: @Suppress("DEPRECATION")
                (extras.getParcelable(Notification.EXTRA_LARGE_ICON) as? Bitmap)
        }
        return extraBitmap
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 192
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 192
        val bitmap = Bitmap.createBitmap(width.coerceAtMost(512), height.coerceAtMost(512), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    override fun onDestroy() {
        NotificationListenerBridge.detachService(this)
        serviceScope.cancel()
        super.onDestroy()
    }
}
