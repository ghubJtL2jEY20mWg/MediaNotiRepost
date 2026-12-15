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

    fun onMediaNotificationCaptured(input: CapturedTrackInput) {
        onMediaNotificationsBatch(listOf(input))
    }

    fun onMediaNotificationsBatch(inputs: List<CapturedTrackInput>) {
        if (inputs.isEmpty()) return
        _capturedNotifications.update { current ->
            val mutable = current.toMutableList()
            var changed = false

            for (input in inputs) {
                val appKey = input.appKey()
                val existingIndex = mutable.indexOfFirst { it.appKey() == appKey }
                if (existingIndex >= 0) {
                    val existing = mutable[existingIndex]
                    if (existing.metadata != input.metadata) {
                        mutable[existingIndex] = input
                        changed = true
                    }
                } else {
                    mutable.add(0, input)
                    changed = true
                }
            }

            if (!changed) {
                current
            } else {
                mutable.take(MAX_CAPTURED_ITEMS)
            }
        }
    }

    fun requestActiveNotificationsScan(): Int {
        val service = serviceRef?.get() ?: return -1
        return service.scanActiveNotifications(triggerAutoRepost = true)
    }

    private fun CapturedTrackInput.appKey(): String {
        return metadata.sourcePackage.ifBlank { metadata.sourceLabel }.lowercase()
    }
}
