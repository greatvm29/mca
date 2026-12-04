@file:OptIn(UnstableApi::class)

package com.musicconverter.app

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray

/**
 * The UI's handle on playback. It connects to [PlaybackService] through a MediaController,
 * mirrors the player into [state], and remembers the queue between launches.
 * The player itself lives in the service, so it survives the UI being closed.
 */
object AudioEngine {

    private const val PREFS = "crate_player"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var appContext: Context? = null
    private var controller: MediaController? = null
    private var connecting = false
    private var ticker: Job? = null

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    /** Connect (once) to the playback service, starting it if needed. Safe to call repeatedly. */
    fun connect(context: Context) {
        if (controller != null || connecting) return
        val app = context.applicationContext
        appContext = app
        connecting = true
        scope.launch {
            try {
                val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
                val c = MediaController.Builder(app, token).buildAsync().await()
                controller = c
                c.addListener(listener)
                publish()
                startTicker()
                restoreQueue(app, c)
            } catch (e: Exception) {
                _state.update { it.copy(connected = false, error = "Could not start the player: ${e.message ?: "unknown error"}") }
            } finally {
                connecting = false
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish()
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED
                )
            ) saveQueue()
        }

        override fun onPlayerError(error: PlaybackException) {
            val name = controller?.currentMediaItem?.mediaMetadata?.title?.toString() ?: "a track"
            _state.update { it.copy(error = "Couldn't play $name (missing or unsupported file) \u2014 skipped.") }
        }
    }

    private fun publish() {
        val c = controller ?: return
        val items = (0 until c.mediaItemCount).mapNotNull { i -> trackOf(c.getMediaItemAt(i)) }
        _state.update {
            it.copy(
                connected = true,
                queue = items,
                index = if (items.size == c.mediaItemCount) c.currentMediaItemIndex else -1,
                isPlaying = c.isPlaying,
                isBuffering = c.playbackState == Player.STATE_BUFFERING,
                positionMs = c.currentPosition.coerceAtLeast(0L),
                durationMs = if (c.duration > 0) c.duration else items.getOrNull(c.currentMediaItemIndex)?.durationMs ?: 0L,
                shuffle = c.shuffleModeEnabled,
                repeat = when (c.repeatMode) {
                    Player.REPEAT_MODE_ONE -> RepeatKind.ONE
                    Player.REPEAT_MODE_ALL -> RepeatKind.ALL
                    else -> RepeatKind.OFF
                }
            )
        }
    }

    /** The position only moves while something is observing it, so a closed UI costs nothing. */
    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                delay(250)
                val c = controller ?: continue
                if (c.isPlaying && _state.subscriptionCount.value > 0) {
                    val pos = c.currentPosition.coerceAtLeast(0L)
                    _state.update { it.copy(positionMs = pos) }
                }
            }
        }
    }

    // ---- queue -------------------------------------------------------------

    private fun trackOf(item: MediaItem): Track? {
        val id = item.mediaId.toLongOrNull() ?: return null
        return LocalLibrary.trackById(id) ?: item.localConfiguration?.uri?.let { uri ->
            Track(
                id = id,
                uri = uri,
                title = item.mediaMetadata.title?.toString() ?: "Unknown",
                artist = item.mediaMetadata.artist?.toString() ?: "",
                album = item.mediaMetadata.albumTitle?.toString() ?: "",
                durationMs = item.mediaMetadata.extras?.getLong("durationMs") ?: 0L,
                relativePath = "",
                dateAdded = 0L
            )
        }
    }

    private fun itemOf(track: Track): MediaItem {
        val extras = Bundle().apply { putLong("durationMs", track.durationMs) }
        return MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(track.uri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(track.uri).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist.ifBlank { null })
                    .setAlbumTitle(track.album.ifBlank { null })
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    /** Replace the queue with [tracks] and start playing at [startIndex]. */
    fun play(tracks: List<Track>, startIndex: Int) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        _state.update { it.copy(error = null) }
        c.setMediaItems(tracks.map { itemOf(it) }, startIndex.coerceIn(0, tracks.size - 1), 0L)
        c.prepare()
        c.play()
    }

    fun playNext(track: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            play(listOf(track), 0)
        } else {
            c.addMediaItem(c.currentMediaItemIndex + 1, itemOf(track))
        }
    }

    fun addToQueue(track: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) play(listOf(track), 0) else c.addMediaItem(itemOf(track))
    }

    fun removeFromQueue(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    fun skipTo(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            c.play()
        }
    }

    // ---- transport ---------------------------------------------------------

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
            c.play()
        }
    }

    fun next() {
        controller?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() }
    }

    fun previous() {
        controller?.seekToPrevious() // restarts the track if it has played for a few seconds
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    // ---- remembered queue --------------------------------------------------

    private fun saveQueue() {
        val app = appContext ?: return
        val c = controller ?: return
        val ids = JSONArray()
        for (i in 0 until c.mediaItemCount) c.getMediaItemAt(i).mediaId.toLongOrNull()?.let { ids.put(it) }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("queue", ids.toString())
            .putInt("index", c.currentMediaItemIndex)
            .putLong("position", c.currentPosition.coerceAtLeast(0L))
            .apply()
    }

    /** After a fresh start, put the last queue back (paused) so the mini-player is not empty. */
    private suspend fun restoreQueue(app: Context, c: MediaController) {
        if (c.mediaItemCount > 0) return
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString("queue", null) ?: return
        withTimeoutOrNull(5000) { LocalLibrary.tracks.first { it.isNotEmpty() } } ?: return
        val ids = try {
            JSONArray(raw).let { a -> (0 until a.length()).map { a.getLong(it) } }
        } catch (e: Exception) {
            return
        }
        val tracks = ids.mapNotNull { LocalLibrary.trackById(it) }
        if (tracks.isEmpty() || c.mediaItemCount > 0) return
        val savedIndex = prefs.getInt("index", 0)
        val savedId = ids.getOrNull(savedIndex)
        val index = tracks.indexOfFirst { it.id == savedId }.takeIf { it >= 0 } ?: 0
        c.setMediaItems(tracks.map { itemOf(it) }, index, prefs.getLong("position", 0L))
        c.prepare() // stays paused
    }
}
