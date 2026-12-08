package com.infesto.raindrop.ui.components

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.infesto.raindrop.util.hasMediaAccess
import com.infesto.raindrop.util.mediaListenerComponent

/**
 * Controls for the media that's playing (a paused session stays so it can be resumed). Shows
 * nothing without notification access or media. Tapping the title opens the playing app.
 */
@Composable
fun HomeMedia(onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val watcher = remember { MediaWatcher(context) }
    // Only follows the sessions while the launcher is visible
    LifecycleResumeEffect(watcher) {
        watcher.start()
        onPauseOrDispose { watcher.stop() }
    }
    val controller = watcher.controller ?: return
    val metadata = watcher.metadata
    val controls = controller.transportControls
    val art = remember(metadata) {
        (metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART))?.asImageBitmap()
    }
    val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
        ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
    val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
        ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
        ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
    val fontFamily = LocalListStyle.current.appFont.fontFamily
    val shape = RoundedCornerShape(16.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .combinedClickable(
                onClick = {
                    context.packageManager.getLaunchIntentForPackage(controller.packageName)
                        ?.let { context.startActivity(it) }
                },
                onLongClick = onLongClick,
                onClickLabel = "Open media app"
            )
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (art != null) {
            Image(
                art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title.orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = fontFamily,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (artist != null) {
                Text(
                    artist,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = fontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        // Platform icons: no extra icon dependency
        MediaButton(android.R.drawable.ic_media_previous, "Previous") { controls.skipToPrevious() }
        if (watcher.isPlaying) {
            MediaButton(android.R.drawable.ic_media_pause, "Pause") { controls.pause() }
        } else {
            MediaButton(android.R.drawable.ic_media_play, "Play") { controls.play() }
        }
        MediaButton(android.R.drawable.ic_media_next, "Next") { controls.skipToNext() }
    }
}

@Composable
private fun MediaButton(icon: Int, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon), contentDescription = description, tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** Follows the active media sessions and picks the one to show. Needs notification access. */
private class MediaWatcher(private val context: Context) {
    var controller by mutableStateOf<MediaController?>(null)
        private set
    var metadata by mutableStateOf<MediaMetadata?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set

    private val sessionManager = context.getSystemService(MediaSessionManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var controllers: List<MediaController> = emptyList()
    private var listening = false

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = update()
        override fun onMetadataChanged(metadata: MediaMetadata?) = update()
        override fun onSessionDestroyed() = update()
    }
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        setControllers(list.orEmpty())
    }

    fun start() {
        if (!hasMediaAccess(context)) {
            controller = null
            return
        }
        try {
            val component = mediaListenerComponent(context)
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
            listening = true
            setControllers(sessionManager.getActiveSessions(component))
        } catch (_: SecurityException) {
            // Access was revoked in the meantime
            controller = null
        }
    }

    /** Stops listening but keeps showing the current session, so a paused one is still there on return. */
    fun stop() {
        if (listening) sessionManager.removeOnActiveSessionsChangedListener(sessionsListener)
        listening = false
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = emptyList()
    }

    private fun setControllers(list: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = list
        list.forEach { it.registerCallback(callback, handler) }
        update()
    }

    private fun update() {
        val state = { c: MediaController -> c.playbackState?.state }
        val playing = controllers.firstOrNull { state(it) == PlaybackState.STATE_PLAYING }
        // Otherwise keep the shown session while it's paused or loading, so it can be resumed
        val kept = controller?.let { shown ->
            controllers.firstOrNull { it.sessionToken == shown.sessionToken }
        }?.takeIf { state(it) in KeptStates }
        val current = playing ?: kept
        controller = current
        metadata = current?.metadata
        isPlaying = current != null && state(current) == PlaybackState.STATE_PLAYING
    }

    private companion object {
        val KeptStates = setOf(
            PlaybackState.STATE_PAUSED,
            PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_CONNECTING,
            PlaybackState.STATE_SKIPPING_TO_NEXT,
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS
        )
    }
}
