package com.musicconverter.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * The player's view of the device's music: tracks (from MediaStore) and playlists.
 *
 * - Scanning runs on a background dispatcher, never on the main thread.
 * - A ContentObserver keeps the list current when files are added or removed, and the
 *   converter also calls [refresh] after every pressed song, so new MP3s show up at once.
 * - Without the audio permission Android still lets the app see files it created itself
 *   (the converter's output), so the library degrades to "Crate songs only".
 */
object LocalLibrary {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var refreshJob: Job? = null

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        scope.launch { _playlists.value = loadPlaylists(app) }
        app.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) {
                    refresh(app)
                }
            }
        )
        refresh(app)
    }

    /** Permission that lets the app read every audio file (not only its own). */
    fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED

    /** Re-read MediaStore. Calls made in quick succession are merged into one scan. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        if (appContext == null) appContext = app
        refreshJob?.cancel()
        refreshJob = scope.launch {
            kotlinx.coroutines.delay(300)
            _scanning.value = true
            try {
                _tracks.value = queryTracks(app)
                _error.value = null
            } catch (e: SecurityException) {
                _error.value = "No permission to read the music library."
            } catch (e: Exception) {
                _error.value = "Could not read the music library: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                _scanning.value = false
            }
        }
    }

    private fun queryTracks(context: Context): List<Track> {
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DISPLAY_NAME
        )
        val selection =
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0 AND " +
                "${MediaStore.Audio.Media.IS_PENDING} = 0"
        val out = ArrayList<Track>()
        context.contentResolver.query(
            collection, projection, selection, null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iPath = c.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val iName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val artist = c.getString(iArtist)?.takeUnless { it == MediaStore.UNKNOWN_STRING } ?: ""
                val album = c.getString(iAlbum)?.takeUnless { it == MediaStore.UNKNOWN_STRING } ?: ""
                val title = c.getString(iTitle)?.takeIf { it.isNotBlank() }
                    ?: c.getString(iName)?.substringBeforeLast('.')
                    ?: "Unknown"
                out.add(
                    Track(
                        id = id,
                        uri = Uri.withAppendedPath(collection, id.toString()),
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = c.getLong(iDur),
                        relativePath = c.getString(iPath) ?: "",
                        dateAdded = c.getLong(iAdded)
                    )
                )
            }
        }
        return out
    }

    fun trackById(id: Long): Track? = _tracks.value.firstOrNull { it.id == id }

    // ---- playlists ---------------------------------------------------------

    private fun playlistFile(context: Context) = File(context.filesDir, "playlists.json")

    private fun loadPlaylists(context: Context): List<Playlist> {
        val f = playlistFile(context)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val ids = o.optJSONArray("tracks") ?: JSONArray()
                Playlist(
                    id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                    name = o.optString("name", "Playlist"),
                    trackIds = (0 until ids.length()).map { ids.getLong(it) }
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun persistPlaylists(list: List<Playlist>) {
        val app = appContext ?: return
        scope.launch {
            val arr = JSONArray()
            list.forEach { p ->
                arr.put(
                    JSONObject().put("id", p.id).put("name", p.name)
                        .put("tracks", JSONArray(p.trackIds))
                )
            }
            try {
                val target = playlistFile(app)
                val tmp = File(app.filesDir, "playlists.json.tmp")
                tmp.writeText(arr.toString(), Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(arr.toString(), Charsets.UTF_8)
                    tmp.delete()
                }
            } catch (e: Exception) {
                _error.value = "Could not save playlists."
            }
        }
    }

    private fun changePlaylists(block: (List<Playlist>) -> List<Playlist>) {
        _playlists.update { block(it) }
        persistPlaylists(_playlists.value)
    }

    fun createPlaylist(name: String, initial: List<Long> = emptyList()): String {
        val id = UUID.randomUUID().toString()
        val clean = name.trim().ifEmpty { "New playlist" }
        changePlaylists { it + Playlist(id, clean, initial.distinct()) }
        return id
    }

    fun renamePlaylist(id: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        changePlaylists { list -> list.map { if (it.id == id) it.copy(name = clean) else it } }
    }

    fun deletePlaylist(id: String) {
        changePlaylists { list -> list.filterNot { it.id == id } }
    }

    fun addToPlaylist(id: String, trackId: Long) {
        changePlaylists { list ->
            list.map { if (it.id == id && trackId !in it.trackIds) it.copy(trackIds = it.trackIds + trackId) else it }
        }
    }

    fun removeFromPlaylist(id: String, trackId: Long) {
        changePlaylists { list ->
            list.map { if (it.id == id) it.copy(trackIds = it.trackIds.filterNot { t -> t == trackId }) else it }
        }
    }

    /** Playlist tracks that still exist in the library, in playlist order. */
    fun resolve(playlist: Playlist): List<Track> {
        val byId = _tracks.value.associateBy { it.id }
        return playlist.trackIds.mapNotNull { byId[it] }
    }

    // ---- artwork -----------------------------------------------------------

    private val artCache = object : LruCache<Long, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }

    /** Embedded cover art of a track (scaled to about [px]), or null when it has none. */
    suspend fun artwork(context: Context, track: Track, px: Int = 512): Bitmap? {
        artCache.get(track.id)?.let { return it }
        val bmp = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.loadThumbnail(track.uri, Size(px, px), null)
            } catch (e: Exception) {
                null
            }
        }
        if (bmp != null) artCache.put(track.id, bmp)
        return bmp
    }
}
