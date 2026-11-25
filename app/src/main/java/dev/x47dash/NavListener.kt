package dev.x47dash

import android.app.Notification
import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap

class NavListener : NotificationListenerService() {

    companion object {
        const val MAPS_PACKAGE = "com.google.android.apps.maps"
        private const val CALLER_BANNER_MILLIS = 10_000L
        private const val BIKE_ALERT_BANNER_MILLIS = 15_000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private val clearCaller = Runnable { RideHub.callerName.value = null }
    private val clearBikeAlert = Runnable { RideHub.bikeAlert.value = null }
    private var sessionManager: MediaSessionManager? = null
    private var controller: MediaController? = null

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        attachMedia(controllers.orEmpty())
    }

    private val mediaCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publishMedia()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publishMedia()
        override fun onSessionDestroyed() = attachMedia(sessionManager?.getActiveSessions(component()).orEmpty())
    }

    override fun onListenerConnected() {
        val manager = getSystemService(MediaSessionManager::class.java)
        sessionManager = manager
        manager.addOnActiveSessionsChangedListener(sessionsChanged, component(), handler)
        attachMedia(manager.getActiveSessions(component()))
        activeNotifications?.forEach(::handle)
    }

    override fun onListenerDisconnected() {
        sessionManager?.removeOnActiveSessionsChangedListener(sessionsChanged)
        detachMedia()
        RideHub.nextTurn.value = null
    }

    override fun onNotificationPosted(notification: StatusBarNotification) = handle(notification)

    override fun onNotificationRemoved(notification: StatusBarNotification) {
        if (isMapsNavigation(notification)) RideHub.nextTurn.value = null
        if (notification.notification.category == Notification.CATEGORY_CALL) {
            handler.removeCallbacks(clearCaller)
            RideHub.callerName.value = null
        }
    }

    private fun component() = ComponentName(this, NavListener::class.java)

    private fun isMapsNavigation(notification: StatusBarNotification) =
        notification.packageName == MAPS_PACKAGE &&
            (notification.notification.category == Notification.CATEGORY_NAVIGATION || notification.isOngoing)

    private fun handle(statusBarNotification: StatusBarNotification) {
        val notification = statusBarNotification.notification
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        when {
            isMapsNavigation(statusBarNotification) -> RideHub.nextTurn.value = NextTurn(
                distance = title,
                instruction = text,
                eta = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty(),
                arrow = runCatching { notification.getLargeIcon()?.loadDrawable(this)?.toBitmap() }.getOrNull(),
            )
            statusBarNotification.packageName == BikeAlertStore.ULTRAVIOLETTE_PACKAGE && (title.isNotBlank() || text.isNotBlank()) -> {
                val alert = BikeAlert(statusBarNotification.postTime, title, text)
                if (BikeAlertStore.add(this, alert)) {
                    RideHub.bikeAlert.value = alert
                    handler.removeCallbacks(clearBikeAlert)
                    handler.postDelayed(clearBikeAlert, BIKE_ALERT_BANNER_MILLIS)
                }
            }
            notification.category == Notification.CATEGORY_CALL && title.isNotBlank() -> {
                RideHub.callerName.value = title
                handler.removeCallbacks(clearCaller)
                handler.postDelayed(clearCaller, CALLER_BANNER_MILLIS)
            }
        }
    }

    private fun attachMedia(controllers: List<MediaController>) {
        detachMedia()
        val chosen = controllers.firstOrNull { candidate -> candidate.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull()
        controller = chosen
        RideHub.mediaController = chosen
        chosen?.registerCallback(mediaCallback, handler)
        publishMedia()
    }

    private fun detachMedia() {
        controller?.unregisterCallback(mediaCallback)
        controller = null
        RideHub.mediaController = null
        RideHub.nowPlaying.value = null
    }

    private fun publishMedia() {
        val active = controller ?: return
        val metadata = active.metadata
        RideHub.nowPlaying.value = NowPlaying(
            title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(),
            artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(),
            isPlaying = active.playbackState?.state == PlaybackState.STATE_PLAYING,
        )
    }
}
