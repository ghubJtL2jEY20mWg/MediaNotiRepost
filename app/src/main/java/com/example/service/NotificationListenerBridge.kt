package com.example.service

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.example.model.CapturedTrackInput
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference

object NotificationListenerBridge {

    private var serviceRef: WeakReference<MediaNotificationListenerService>? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _capturedNotifications = MutableStateFlow<List<CapturedTrackInput>>(emptyList())
    val capturedNotifications: StateFlow<List<CapturedTrackInput>> = _capturedNotifications.asStateFlow()

    private val _latestCaptured = MutableSharedFlow<CapturedTrackInput>(extraBufferCapacity = 16)
    val latestCaptured: SharedFlow<CapturedTrackInput> = _latestCaptured.asSharedFlow()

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

    fun onMediaNotificationCaptured(input: CapturedTrackInput) {
        val signature = input.contentSignature()
        _capturedNotifications.update { current ->
            val filtered = current.filterNot { it.contentSignature() == signature }
            (listOf(input) + filtered).take(25)
        }
        _latestCaptured.tryEmit(input)
    }

    fun requestActiveNotificationsScan(): Int {
        val service = serviceRef?.get() ?: return -1
        return service.scanActiveNotifications(triggerAutoRepost = true)
    }

    private fun CapturedTrackInput.contentSignature(): String {
        return listOf(
            metadata.sourcePackage,
            metadata.rawTitle,
            metadata.rawText,
            metadata.rawSubText,
            metadata.rawInfoText,
            metadata.rawBigText
        ).joinToString("|")
    }
}
