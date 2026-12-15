package com.example.service

import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import com.example.model.CapturedTrackInput
import com.example.model.PlaybackTiming
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

object NotificationListenerBridge {

    private const val MAX_CAPTURED_ITEMS = 12

    private var serviceRef: WeakReference<MediaNotificationListenerService>? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _capturedNotifications = MutableStateFlow<List<CapturedTrackInput>>(emptyList())
    val capturedNotifications: StateFlow<List<CapturedTrackInput>> = _capturedNotifications.asStateFlow()

    private val _activePackage = MutableStateFlow<String?>(null)
    val activePackage: StateFlow<String?> = _activePackage.asStateFlow()

    private val timingByPackage = ConcurrentHashMap<String, PlaybackTiming>()

    fun attachService(service: MediaNotificationListenerService) {
        serviceRef = WeakReference(service)
        _isConnected.value = true
    }

    fun detachService(service: MediaNotificationListenerService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
            _isConnected.value = false
        }
    }

    fun isListenerPermissionGranted(context: Context): Boolean {
        return runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        }.getOrDefault(false)
    }

    fun requestRebindIfNeeded(context: Context): Boolean {
        if (_isConnected.value || !isListenerPermissionGranted(context)) return false
        return runCatching {
            val component = ComponentName(context, MediaNotificationListenerService::class.java)
            NotificationListenerService.requestRebind(component)
            true
        }.getOrDefault(false)
    }

    fun requestUnbind() {
        val service = serviceRef?.get() ?: return
        runCatching { service.requestUnbind() }
    }

    fun updatePlaybackTiming(packageName: String, timing: PlaybackTiming) {
        if (packageName.isBlank()) return
        timingByPackage[packageName] = timing
    }

    fun getPlaybackTiming(packageName: String): PlaybackTiming {
        if (packageName.isBlank()) return PlaybackTiming()
        return timingByPackage[packageName] ?: PlaybackTiming()
    }

    fun trackSourcePlayback(packageName: String) {
        if (packageName.isBlank()) {
            stopTrackingSourcePlayback()
            return
        }
        serviceRef?.get()?.trackPlaybackForPackage(packageName)
    }

    fun stopTrackingSourcePlayback() {
        serviceRef?.get()?.stopTrackingPlayback()
    }

    fun seekActiveSource(positionMs: Long) {
        serviceRef?.get()?.seekTrackedSource(positionMs)
    }

    fun replaceActiveNotifications(
        inputs: List<CapturedTrackInput>,
        preferredActivePackage: String? = null
    ) {
        val deduped = LinkedHashMap<String, CapturedTrackInput>()
        for (input in inputs) {
            val key = input.appKey()
            if (key !in deduped) {
                deduped[key] = input
            }
        }

        val activeList = deduped.values.toMutableList()
        val targetKey = preferredActivePackage?.takeIf { it.isNotBlank() }?.lowercase()
            ?: _activePackage.value?.takeIf { it.isNotBlank() }?.lowercase()

        if (targetKey != null) {
            val idx = activeList.indexOfFirst { it.appKey() == targetKey }
            if (idx > 0) {
                val item = activeList.removeAt(idx)
                activeList.add(0, item)
            }
        }

        val finalList = activeList.take(MAX_CAPTURED_ITEMS)
        val activeKeys = finalList.map { it.metadata.sourcePackage }.toSet()
        timingByPackage.keys.retainAll { it in activeKeys }

        _capturedNotifications.value = finalList
        _activePackage.value = finalList.firstOrNull()?.metadata?.sourcePackage?.takeIf { it.isNotBlank() }
    }

    fun setActivePackage(packageName: String?) {
        val normalized = packageName?.takeIf { it.isNotBlank() }
        _activePackage.value = normalized
        if (normalized == null) return

        _capturedNotifications.update { current ->
            val idx = current.indexOfFirst { it.appKey() == normalized.lowercase() }
            if (idx <= 0) {
                current
            } else {
                val mutable = current.toMutableList()
                val item = mutable.removeAt(idx)
                mutable.add(0, item)
                mutable
            }
        }
    }

    fun requestActiveNotificationsScan(): Int {
        val service = serviceRef?.get() ?: return -1
        return service.scanActiveNotifications(triggerAutoRepost = true)
    }

    fun requestActiveNotificationsRefresh(): Int {
        val service = serviceRef?.get() ?: return -1
        return service.scanActiveNotifications(triggerAutoRepost = false)
    }

    private fun CapturedTrackInput.appKey(): String {
        return metadata.sourcePackage.ifBlank { metadata.sourceLabel }.lowercase()
    }
}
