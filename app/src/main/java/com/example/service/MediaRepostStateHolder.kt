package com.example.service

import com.example.model.RepostBroadcastState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object MediaRepostStateHolder {
    private val _state = MutableStateFlow(RepostBroadcastState())
    val state: StateFlow<RepostBroadcastState> = _state.asStateFlow()

    fun setActive(
        title: String,
        artist: String,
        album: String,
        sourceApp: String,
        artworkKey: String? = null
    ) {
        _state.value = RepostBroadcastState(
            isActive = true,
            title = title,
            artist = artist,
            album = album,
            sourceApp = sourceApp,
            updatedAtMs = System.currentTimeMillis(),
            artworkKey = artworkKey
        )
    }

    fun setStopped() {
        _state.value = RepostBroadcastState(isActive = false)
    }
}
