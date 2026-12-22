package com.example.ytgeminicontrol.service

import android.media.session.PlaybackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class YouTubeMediaState(
    val title: String,
    val channel: String,
    val playbackState: Int,
    val updatedAtMs: Long
) {
    val isPlaying: Boolean
        get() = playbackState == PlaybackState.STATE_PLAYING

    val isActivePlaybackState: Boolean
        get() = playbackState == PlaybackState.STATE_PLAYING ||
            playbackState == PlaybackState.STATE_BUFFERING
}

@Singleton
class YouTubeMediaStateHolder @Inject constructor() {

    private val _state = MutableStateFlow<YouTubeMediaState?>(null)
    val state: StateFlow<YouTubeMediaState?> = _state.asStateFlow()

    private val _isListenerConnected = MutableStateFlow(false)
    val isListenerConnected: StateFlow<Boolean> = _isListenerConnected.asStateFlow()

    fun setListenerConnected(connected: Boolean) {
        _isListenerConnected.value = connected
        if (!connected) {
            _state.value = null
        }
    }

    fun update(title: String, channel: String, playbackState: Int, nowMs: Long = System.currentTimeMillis()) {
        val cleanTitle = title.trim()
        val cleanChannel = channel.trim()
        if (cleanTitle.isEmpty() && cleanChannel.isEmpty() && playbackState == PlaybackState.STATE_NONE) {
            _state.value = null
            return
        }
        val prev = _state.value
        val resolvedTitle = cleanTitle.ifEmpty { prev?.title.orEmpty() }
        val resolvedChannel = cleanChannel.ifEmpty {
            if (resolvedTitle == prev?.title) prev.channel else ""
        }
        _state.value = YouTubeMediaState(
            title = resolvedTitle,
            channel = resolvedChannel,
            playbackState = playbackState,
            updatedAtMs = nowMs
        )
    }

    fun clear() {
        _state.value = null
    }
}
