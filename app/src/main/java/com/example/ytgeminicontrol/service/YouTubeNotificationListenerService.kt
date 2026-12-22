package com.example.ytgeminicontrol.service

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class YouTubeNotificationListenerService : NotificationListenerService() {

    @Inject
    lateinit var mediaStateHolder: YouTubeMediaStateHolder

    private val mainHandler = Handler(Looper.getMainLooper())
    private var sessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null

    private val componentName: ComponentName by lazy {
        ComponentName(this, YouTubeNotificationListenerService::class.java)
    }

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            updateTrackedController(controllers.orEmpty())
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushCurrentState(activeController)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushCurrentState(activeController)
        }

        override fun onSessionDestroyed() {
            Log.d(TAG, "YouTube MediaSession destroyed")
            detachController()
            mediaStateHolder.clear()
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "NotificationListener connected")
        mediaStateHolder.setListenerConnected(true)
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        sessionManager = manager
        runCatching {
            manager?.addOnActiveSessionsChangedListener(sessionsChangedListener, componentName, mainHandler)
            updateTrackedController(manager?.getActiveSessions(componentName).orEmpty())
        }.onFailure { e ->
            Log.w(TAG, "Failed to register MediaSession listener", e)
        }
    }

    override fun onListenerDisconnected() {
        Log.d(TAG, "NotificationListener disconnected")
        cleanup()
        mediaStateHolder.setListenerConnected(false)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn?.packageName != YouTubeAccessibilityService.YOUTUBE_PACKAGE) return
        refreshActiveSessions()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn?.packageName != YouTubeAccessibilityService.YOUTUBE_PACKAGE) return
        refreshActiveSessions()
    }

    override fun onDestroy() {
        cleanup()
        mediaStateHolder.setListenerConnected(false)
        super.onDestroy()
    }

    private fun refreshActiveSessions() {
        val manager = sessionManager ?: return
        runCatching {
            updateTrackedController(manager.getActiveSessions(componentName).orEmpty())
        }
    }

    private fun updateTrackedController(controllers: List<MediaController>) {
        val youtubeController = controllers.firstOrNull {
            it.packageName == YouTubeAccessibilityService.YOUTUBE_PACKAGE
        }
        if (youtubeController == null) {
            if (activeController != null) {
                Log.d(TAG, "No active YouTube MediaSession")
                detachController()
                mediaStateHolder.clear()
            }
            return
        }

        val currentToken = activeController?.sessionToken
        if (currentToken != youtubeController.sessionToken) {
            detachController()
            activeController = youtubeController
            runCatching {
                youtubeController.registerCallback(controllerCallback, mainHandler)
            }
            Log.d(TAG, "Attached to YouTube MediaSession")
        }
        pushCurrentState(youtubeController)
    }

    private fun pushCurrentState(controller: MediaController?) {
        if (controller == null) {
            mediaStateHolder.clear()
            return
        }
        val metadata = runCatching { controller.metadata }.getOrNull()
        val playbackState = runCatching { controller.playbackState }.getOrNull()
        val stateCode = playbackState?.state ?: PlaybackState.STATE_NONE

        if (stateCode == PlaybackState.STATE_STOPPED || stateCode == PlaybackState.STATE_ERROR) {
            mediaStateHolder.clear()
            return
        }

        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().trim()
        val channel = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_AUTHOR).orEmpty()

        mediaStateHolder.update(
            title = title,
            channel = channel.trim(),
            playbackState = stateCode
        )
        Log.d(
            TAG,
            "MediaSession update: title='${title.take(60)}' ch='${channel.trim().take(40)}' state=$stateCode"
        )
    }

    private fun detachController() {
        val prev = activeController ?: return
        activeController = null
        runCatching { prev.unregisterCallback(controllerCallback) }
    }

    private fun cleanup() {
        detachController()
        runCatching {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        }
        sessionManager = null
    }

    companion object {
        private const val TAG = "FocusTubeMedia"

        fun isEnabled(context: Context): Boolean {
            val expectedComponent = ComponentName(context, YouTubeNotificationListenerService::class.java)
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            return flat.split(':')
                .mapNotNull { ComponentName.unflattenFromString(it) }
                .any { it == expectedComponent }
        }
    }
}
