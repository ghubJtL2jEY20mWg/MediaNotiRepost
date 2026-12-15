package com.example.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.data.AppPreferencesRepository
import com.example.engine.TrackExtractionEngine
import com.example.model.CapturedTrackInput
import com.example.model.ExtractionConfig
import com.example.model.InputSourceKind
import com.example.model.PlaybackTiming
import com.example.model.RawMetadataBundle
import com.example.model.RepostHistoryEntry
import com.example.model.StationRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class MediaNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var repository: AppPreferencesRepository

    private val initialPrefsLoaded = CompletableDeferred<Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var cachedRules: List<StationRule> = emptyList()

    @Volatile
    private var cachedAutoRepost: Boolean = true

    @Volatile
    private var lastAutoRepostSignature: String? = null

    @Volatile
    private var isListenerBound: Boolean = false

    private val appLabelCache = HashMap<String, String>(16)
    private val tokenByPackage = ConcurrentHashMap<String, MediaSession.Token>()

    private val trackingLock = Any()
    private var trackedPackage: String? = null
    private var trackedController: MediaController? = null
    private var trackedCallback: MediaController.Callback? = null

    override fun onCreate() {
        super.onCreate()
        repository = AppPreferencesRepository(applicationContext)

        serviceScope.launch {
            cachedRules = runCatching { repository.rulesFlow.first() }.getOrDefault(emptyList())
            cachedAutoRepost = runCatching { repository.autoRepostOnIntakeFlow.first() }.getOrDefault(true)
            initialPrefsLoaded.complete(Unit)

            launch {
                repository.rulesFlow.collect { rules ->
                    if (rules == cachedRules) return@collect
                    cachedRules = rules
                    lastAutoRepostSignature = null
                    if (isListenerBound && cachedAutoRepost) {
                        scanActiveNotifications(triggerAutoRepost = true)
                    }
                }
            }
            launch {
                repository.autoRepostOnIntakeFlow.collect { enabled ->
                    if (enabled == cachedAutoRepost) return@collect
                    cachedAutoRepost = enabled
                    if (enabled && isListenerBound) {
                        lastAutoRepostSignature = null
                        scanActiveNotifications(triggerAutoRepost = true)
                    }
                }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isListenerBound = true
        lastAutoRepostSignature = null
        NotificationListenerBridge.attachService(this)
        serviceScope.launch {
            initialPrefsLoaded.await()
            scanActiveNotifications(triggerAutoRepost = true)
        }
    }

    override fun onListenerDisconnected() {
        isListenerBound = false
        lastAutoRepostSignature = null
        stopTrackingPlayback()
        NotificationListenerBridge.detachService(this)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        // CRITICAL: Strictly ignore our own packageName to prevent infinite repost loops
        if (sbn.packageName == packageName) return

        val captured = extractMediaNotification(sbn) ?: return
        NotificationListenerBridge.onMediaNotificationCaptured(captured)
        if (initialPrefsLoaded.isCompleted) {
            maybeAutoRepost(captured)
        } else {
            serviceScope.launch {
                initialPrefsLoaded.await()
                maybeAutoRepost(captured)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        // Leave existing repost active until user stops or a new track arrives
    }

    fun trackPlaybackForPackage(targetPackage: String) {
        if (targetPackage.isBlank()) {
            stopTrackingPlayback()
            return
        }
        val controller = resolveMediaController(targetPackage) ?: return

        synchronized(trackingLock) {
            if (
                trackedPackage == targetPackage &&
                trackedController?.sessionToken == controller.sessionToken
            ) {
                return
            }
            unregisterTrackedControllerLocked()

            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    pushLiveTimingFromController(targetPackage, controller)
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    pushLiveTimingFromController(targetPackage, controller)
                }

                override fun onSessionDestroyed() {
                    stopTrackingPlayback()
                }
            }

            runCatching {
                controller.registerCallback(callback, mainHandler)
                trackedPackage = targetPackage
                trackedController = controller
                trackedCallback = callback
            }
        }
    }

    fun stopTrackingPlayback() {
        synchronized(trackingLock) {
            unregisterTrackedControllerLocked()
        }
    }

    fun seekTrackedSource(positionMs: Long) {
        val controller = synchronized(trackingLock) { trackedController } ?: return
        runCatching {
            controller.transportControls.seekTo(positionMs.coerceAtLeast(0L))
        }
    }

    private fun unregisterTrackedControllerLocked() {
        val controller = trackedController
        val callback = trackedCallback
        if (controller != null && callback != null) {
            runCatching { controller.unregisterCallback(callback) }
        }
        trackedPackage = null
        trackedController = null
        trackedCallback = null
    }

    private fun pushLiveTimingFromController(pkg: String, controller: MediaController) {
        val timing = extractPlaybackTiming(controller)
        NotificationListenerBridge.updatePlaybackTiming(pkg, timing)
        if (MediaRepostStateHolder.state.value.isActive) {
            MediaRepostService.updateTiming(applicationContext, timing)
        }
    }

    fun scanActiveNotifications(triggerAutoRepost: Boolean): Int {
        val seenPackages = HashSet<String>()
        val discovered = ArrayList<CapturedTrackInput>()
        var bestCandidate: CapturedTrackInput? = null
        var bestIsPlaying = false

        val activeList = runCatching { activeNotifications }.getOrNull().orEmpty()
        for (sbn in activeList) {
            if (sbn == null || sbn.packageName == packageName) continue
            val captured = extractMediaNotification(sbn) ?: continue
            seenPackages.add(sbn.packageName)
            discovered.add(captured)

            val playing = isNotificationPlaying(sbn.notification)
            if (
                bestCandidate == null ||
                (playing && !bestIsPlaying) ||
                (playing == bestIsPlaying && captured.timestampMs >= bestCandidate.timestampMs)
            ) {
                bestCandidate = captured
                bestIsPlaying = playing
            }
        }

        // Fallback: check active MediaSessions (catches Android 13+ Quick Settings media cards
        // whose notification may not appear in activeNotifications)
        val sessionControllers = runCatching {
            val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            manager?.getActiveSessions(ComponentName(this, MediaNotificationListenerService::class.java))
        }.getOrNull().orEmpty()

        for (controller in sessionControllers) {
            val pkg = controller.packageName ?: continue
            if (pkg == packageName || pkg in seenPackages) continue
            val state = controller.playbackState?.state
            if (state == PlaybackState.STATE_STOPPED || state == PlaybackState.STATE_NONE) continue
            val captured = extractFromMediaController(controller) ?: continue
            seenPackages.add(pkg)
            discovered.add(captured)

            val playing = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
            if (
                bestCandidate == null ||
                (playing && !bestIsPlaying) ||
                (playing == bestIsPlaying && captured.timestampMs >= bestCandidate.timestampMs)
            ) {
                bestCandidate = captured
                bestIsPlaying = playing
            }
        }

        if (discovered.isNotEmpty()) {
            NotificationListenerBridge.onMediaNotificationsBatch(discovered)
        }

        if (triggerAutoRepost && bestCandidate != null) {
            val target = bestCandidate
            if (initialPrefsLoaded.isCompleted) {
                maybeAutoRepost(target)
            } else {
                serviceScope.launch {
                    initialPrefsLoaded.await()
                    maybeAutoRepost(target)
                }
            }
        }
        return discovered.size
    }

    private fun isNotificationPlaying(notification: Notification?): Boolean {
        if (notification == null) return false
        val token = getMediaSessionToken(notification) ?: return false
        val state = runCatching { MediaController(this, token).playbackState?.state }.getOrNull()
        return state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }

    private fun isMediaNotification(notification: Notification): Boolean {
        val extras = notification.extras ?: return false
        val hasMediaSession = getMediaSessionToken(notification) != null
        val isTransportCategory = notification.category == Notification.CATEGORY_TRANSPORT
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isMediaStyleTemplate = template.contains("Media", ignoreCase = true)
        return hasMediaSession || isTransportCategory || isMediaStyleTemplate
    }

    private fun getMediaSessionToken(notification: Notification): MediaSession.Token? {
        val extras = notification.extras ?: return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelable(Notification.EXTRA_MEDIA_SESSION) as? MediaSession.Token
            }
        }.getOrNull()
    }

    private fun resolveMediaController(
        pkg: String,
        token: MediaSession.Token? = null
    ): MediaController? {
        val directToken = token ?: tokenByPackage[pkg]
        if (directToken != null) {
            runCatching { MediaController(this, directToken) }.getOrNull()?.let { return it }
        }
        val activeSessions = runCatching {
            val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            manager?.getActiveSessions(ComponentName(this, MediaNotificationListenerService::class.java))
        }.getOrNull().orEmpty()
        val matched = activeSessions.firstOrNull { it.packageName == pkg }
        if (matched != null) {
            tokenByPackage[pkg] = matched.sessionToken
        }
        return matched
    }

    private fun extractPlaybackTiming(controller: MediaController?): PlaybackTiming {
        if (controller == null) return PlaybackTiming()
        val meta = runCatching { controller.metadata }.getOrNull()
        val rawDuration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: -1L
        val hasFiniteDuration = rawDuration in 1_000L..86_400_000L

        if (!hasFiniteDuration) {
            return PlaybackTiming(durationMs = -1L, positionMs = -1L)
        }

        val pb = runCatching { controller.playbackState }.getOrNull()
        val state = pb?.state
        val isPlaying = state == null ||
            state == PlaybackState.STATE_PLAYING ||
            state == PlaybackState.STATE_BUFFERING
        val positionMs = pb?.position?.takeIf { it >= 0L } ?: 0L
        val speed = if (isPlaying) {
            pb?.playbackSpeed?.takeIf { it > 0f } ?: 1.0f
        } else {
            0f
        }
        val updateTime = pb?.lastPositionUpdateTime?.takeIf { it > 0L }
            ?: SystemClock.elapsedRealtime()

        return PlaybackTiming(
            durationMs = rawDuration,
            positionMs = positionMs,
            playbackSpeed = speed,
            isPlaying = isPlaying,
            positionUpdateTimeMs = updateTime
        )
    }

    private fun extractMediaNotification(sbn: StatusBarNotification): CapturedTrackInput? {
        val notification = sbn.notification ?: return null
        if (!isMediaNotification(notification)) return null

        val extras = notification.extras ?: return null
        var rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        var rawText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        var rawSubText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty().trim()
        val rawInfoText = extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString().orEmpty().trim()
        val rawBigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty().trim()

        val token = getMediaSessionToken(notification)
        if (token != null) {
            tokenByPackage[sbn.packageName] = token
        }

        val controller = resolveMediaController(sbn.packageName, token)
        if (controller != null) {
            val timing = extractPlaybackTiming(controller)
            NotificationListenerBridge.updatePlaybackTiming(sbn.packageName, timing)

            val meta = runCatching { controller.metadata }.getOrNull()
            val sessionTitle = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?.trim()
                .orEmpty()
                .ifBlank { meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.trim().orEmpty() }
            val sessionArtist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?.trim()
                .orEmpty()
                .ifBlank { meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.trim().orEmpty() }
                .ifBlank { meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.trim().orEmpty() }
            val sessionAlbum = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)
                ?.trim()
                .orEmpty()
                .ifBlank { rawSubText }

            if (sessionTitle.isNotBlank() && (rawTitle.isBlank() || timing.hasFiniteDuration)) {
                rawTitle = sessionTitle
            }
            rawText = TrackExtractionEngine.resolvePreferredArtistText(
                rawText = rawText,
                rawTitle = rawTitle,
                sessionTitle = sessionTitle,
                sessionArtist = sessionArtist,
                sessionAlbum = sessionAlbum,
                hasFiniteDuration = timing.hasFiniteDuration
            )
            if (rawSubText.isBlank() && sessionAlbum.isNotBlank()) {
                rawSubText = sessionAlbum
            }
        } else if (rawSubText.isNotBlank()) {
            rawText = TrackExtractionEngine.stripAlbumFromArtist(rawText, rawSubText)
        }

        if (rawTitle.isBlank() && rawText.isBlank() && rawSubText.isBlank() && rawBigText.isBlank()) {
            return null
        }

        val appLabel = resolveAppLabel(sbn.packageName)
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
            id = "pkg_${sbn.packageName}",
            metadata = bundle,
            timestampMs = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
            sourceKind = InputSourceKind.NOTIFICATION
        )
    }

    private fun extractFromMediaController(controller: MediaController): CapturedTrackInput? {
        val meta = controller.metadata ?: return null
        val timing = extractPlaybackTiming(controller)
        val rawTitle = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?.trim()
            .orEmpty()
            .ifBlank { meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.trim().orEmpty() }
        val sessionArtist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?.trim()
            .orEmpty()
            .ifBlank { meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.trim().orEmpty() }
            .ifBlank { meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.trim().orEmpty() }
        val rawSubText = meta.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty()
        val rawText = TrackExtractionEngine.resolvePreferredArtistText(
            rawText = sessionArtist,
            rawTitle = rawTitle,
            sessionTitle = rawTitle,
            sessionArtist = sessionArtist,
            sessionAlbum = rawSubText,
            hasFiniteDuration = timing.hasFiniteDuration
        )

        if (rawTitle.isBlank() && rawText.isBlank() && rawSubText.isBlank()) return null

        val pkg = controller.packageName
        tokenByPackage[pkg] = controller.sessionToken
        NotificationListenerBridge.updatePlaybackTiming(pkg, timing)

        val appLabel = resolveAppLabel(pkg)
        return CapturedTrackInput(
            id = "pkg_$pkg",
            metadata = RawMetadataBundle(
                sourceLabel = appLabel,
                sourcePackage = pkg,
                rawTitle = rawTitle,
                rawText = rawText,
                rawSubText = rawSubText
            ),
            timestampMs = System.currentTimeMillis(),
            sourceKind = InputSourceKind.NOTIFICATION
        )
    }

    private fun maybeAutoRepost(captured: CapturedTrackInput) {
        if (!cachedAutoRepost) return

        val matchedRule = TrackExtractionEngine.findMatchingRule(captured.metadata, cachedRules)
        val config = matchedRule?.config ?: ExtractionConfig()
        val extracted = TrackExtractionEngine.extract(captured.metadata, config)

        val cleanTitle = extracted.cleanTitle.trim()
        val cleanArtist = extracted.cleanArtist.trim()

        if (cleanTitle.isBlank() && cleanArtist.isBlank()) return

        val sourcePackage = captured.metadata.sourcePackage
        val timing = NotificationListenerBridge.getPlaybackTiming(sourcePackage)

        val signature = "$cleanTitle|$cleanArtist"
        val activeState = MediaRepostStateHolder.state.value
        if (
            activeState.isActive &&
            (signature == lastAutoRepostSignature ||
                (activeState.title == cleanTitle && activeState.artist == cleanArtist))
        ) {
            lastAutoRepostSignature = signature
            if (sourcePackage.isNotBlank()) {
                trackPlaybackForPackage(sourcePackage)
            }
            MediaRepostService.updateTiming(applicationContext, timing)
            return
        }
        lastAutoRepostSignature = signature

        val sourceApp = captured.metadata.sourceLabel.ifBlank { sourcePackage }

        MediaRepostService.startOrUpdate(
            context = applicationContext,
            title = cleanTitle,
            artist = cleanArtist,
            sourceApp = sourceApp,
            sourcePackage = sourcePackage,
            timing = timing
        )

        serviceScope.launch {
            repository.appendHistory(
                RepostHistoryEntry(
                    id = UUID.randomUUID().toString(),
                    timestampMs = System.currentTimeMillis(),
                    sourceApp = sourceApp,
                    cleanArtist = cleanArtist,
                    cleanTitle = cleanTitle
                )
            )
        }
    }

    private fun resolveAppLabel(pkg: String): String {
        synchronized(appLabelCache) {
            appLabelCache[pkg]?.let { return it }
        }
        val resolved = try {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(pkg, 0)
            }
            packageManager.getApplicationLabel(appInfo).toString().trim()
        } catch (_: Exception) {
            ""
        }
        if (resolved.isNotBlank()) {
            synchronized(appLabelCache) {
                if (appLabelCache.size >= 32) {
                    appLabelCache.clear()
                }
                appLabelCache[pkg] = resolved
            }
            return resolved
        }
        return pkg
    }

    override fun onDestroy() {
        isListenerBound = false
        stopTrackingPlayback()
        tokenByPackage.clear()
        NotificationListenerBridge.detachService(this)
        synchronized(appLabelCache) {
            appLabelCache.clear()
        }
        serviceScope.cancel()
        super.onDestroy()
    }
}
