package com.musicconverter.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private enum class LibraryView { SONGS, CRATE, PLAYLISTS }

@Composable
fun LibraryScreen(onGoToPress: () -> Unit) {
    val context = LocalContext.current
    val tracks by LocalLibrary.tracks.collectAsStateWithLifecycle()
    val playlists by LocalLibrary.playlists.collectAsStateWithLifecycle()
    val scanning by LocalLibrary.scanning.collectAsStateWithLifecycle()
    val libraryError by LocalLibrary.error.collectAsStateWithLifecycle()
    val player by AudioEngine.state.collectAsStateWithLifecycle()

    var view by rememberSaveable { mutableStateOf(LibraryView.SONGS.name) }
    var query by rememberSaveable { mutableStateOf("") }
    var openPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var granted by remember { mutableStateOf(LocalLibrary.hasPermission(context)) }
    var newPlaylistFor by remember { mutableStateOf<Track?>(null) }
    var showNewPlaylist by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        granted = LocalLibrary.hasPermission(context)
        LocalLibrary.refresh(context)
    }

    val currentView = LibraryView.valueOf(view)
    val q = query.trim()
    fun matches(t: Track) = q.isEmpty() ||
        t.title.contains(q, ignoreCase = true) ||
        t.artist.contains(q, ignoreCase = true) ||
        t.album.contains(q, ignoreCase = true)

    val songs = when (currentView) {
        LibraryView.CRATE -> tracks.filter { it.isCrate && matches(it) }
        else -> tracks.filter { matches(it) }
    }
    val openPlaylist = playlists.firstOrNull { it.id == openPlaylistId }

    Column(
        modifier = Modifier.fillMaxSize().background(Crate.Ink).statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("LIBRARY", color = Crate.Text, fontWeight = FontWeight.Black, fontSize = 22.sp, letterSpacing = 6.sp)
                Text(
                    if (scanning) "scanning\u2026" else "${tracks.size} songs on this device",
                    color = Crate.Muted, fontSize = 11.sp, letterSpacing = 1.sp
                )
            }
            Pill("RESCAN", selected = false, onClick = { LocalLibrary.refresh(context) })
        }

        if (!granted) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Crate.SurfaceHigh)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Showing only songs pressed by Crate. Allow access to play all your music.",
                    color = Crate.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Pill("ALLOW", selected = true, onClick = {
                    permissionLauncher.launch(
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU)
                            arrayOf(LocalLibrary.audioPermission(), android.Manifest.permission.POST_NOTIFICATIONS)
                        else arrayOf(LocalLibrary.audioPermission())
                    )
                })
            }
        }

        libraryError?.let {
            Text(it, color = Crate.Danger, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Pill("SONGS", currentView == LibraryView.SONGS, { view = LibraryView.SONGS.name; openPlaylistId = null })
            Pill("CRATE", currentView == LibraryView.CRATE, { view = LibraryView.CRATE.name; openPlaylistId = null })
            Pill("PLAYLISTS", currentView == LibraryView.PLAYLISTS, { view = LibraryView.PLAYLISTS.name })
        }

        if (currentView != LibraryView.PLAYLISTS || openPlaylist != null) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search title, artist, album", color = Crate.Muted) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Crate.Text, unfocusedTextColor = Crate.Text,
                    focusedBorderColor = Crate.Amber, unfocusedBorderColor = Crate.Line,
                    cursorColor = Crate.Amber
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (currentView == LibraryView.PLAYLISTS && openPlaylist == null) {
                PlaylistList(
                    playlists = playlists,
                    onOpen = { openPlaylistId = it.id },
                    onNew = { showNewPlaylist = true }
                )
            } else {
                val list = if (openPlaylist != null) LocalLibrary.resolve(openPlaylist).filter { matches(it) } else songs
                TrackList(
                    list = list,
                    playlists = playlists,
                    currentId = player.current?.id,
                    header = {
                        if (openPlaylist != null) {
                            PlaylistHeader(
                                name = openPlaylist.name,
                                count = list.size,
                                onBack = { openPlaylistId = null },
                                onPlay = { AudioEngine.play(list, 0) },
                                onShuffle = { AudioEngine.play(list.shuffled(), 0) },
                                onDelete = {
                                    LocalLibrary.deletePlaylist(openPlaylist.id)
                                    openPlaylistId = null
                                }
                            )
                        } else if (list.isNotEmpty()) {
                            Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Pill("PLAY ALL", true, { AudioEngine.play(list, 0) })
                                Pill("SHUFFLE", false, { AudioEngine.play(list.shuffled(), 0) })
                            }
                        }
                    },
                    emptyText = when {
                        openPlaylist != null -> "This playlist is empty. Use \u22EE on a song to add it."
                        currentView == LibraryView.CRATE -> "Nothing pressed yet. Convert a playlist in the Press tab and the songs appear here."
                        q.isNotEmpty() -> "No songs match \"$q\"."
                        else -> "No music found. Press a playlist, or allow access to your music."
                    },
                    onPlay = { index -> AudioEngine.play(list, index) },
                    onPlayNext = { AudioEngine.playNext(it) },
                    onAddToQueue = { AudioEngine.addToQueue(it) },
                    onAddToPlaylist = { track, id -> LocalLibrary.addToPlaylist(id, track.id) },
                    onNewPlaylist = { track -> newPlaylistFor = track; showNewPlaylist = true },
                    onRemoveFromPlaylist = openPlaylist?.let { pl -> { track: Track -> LocalLibrary.removeFromPlaylist(pl.id, track.id) } },
                    onGoToPress = onGoToPress,
                    showPressHint = openPlaylist == null && tracks.none { it.isCrate }
                )
            }
        }
    }

    if (showNewPlaylist) {
        NameDialog(
            title = "New playlist",
            initial = "",
            onDismiss = { showNewPlaylist = false; newPlaylistFor = null },
            onConfirm = { name ->
                val first = newPlaylistFor
                LocalLibrary.createPlaylist(name, if (first != null) listOf(first.id) else emptyList())
                showNewPlaylist = false
                newPlaylistFor = null
            }
        )
    }
}

@Composable
private fun PlaylistList(playlists: List<Playlist>, onOpen: (Playlist) -> Unit, onNew: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Pill("+ NEW PLAYLIST", selected = true, onClick = onNew) }
        if (playlists.isEmpty()) {
            item {
                Text("No playlists yet.", color = Crate.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
            }
        }
        items(playlists, key = { it.id }) { p ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Crate.Surface)
                    .clickable { onOpen(p) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlyphIcon(Glyph.LIST, Crate.Amber, Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, color = Crate.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${LocalLibrary.resolve(p).size} songs", color = Crate.Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun PlaylistHeader(
    name: String,
    count: Int,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onDelete: () -> Unit
) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
        Text(name, color = Crate.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$count songs", color = Crate.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("BACK", false, onBack)
            Pill("PLAY", true, onPlay)
            Pill("SHUFFLE", false, onShuffle)
            Pill("DELETE", false, onDelete)
        }
    }
}

@Composable
private fun TrackList(
    list: List<Track>,
    playlists: List<Playlist>,
    currentId: Long?,
    header: @Composable () -> Unit,
    emptyText: String,
    onPlay: (Int) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track, String) -> Unit,
    onNewPlaylist: (Track) -> Unit,
    onRemoveFromPlaylist: ((Track) -> Unit)?,
    onGoToPress: () -> Unit,
    showPressHint: Boolean
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
        item { header() }
        if (list.isEmpty()) {
            item {
                Column(Modifier.padding(24.dp)) {
                    Text(emptyText, color = Crate.Muted, fontSize = 13.sp)
                    if (showPressHint) {
                        Spacer(Modifier.height(12.dp))
                        Pill("GO TO PRESS", selected = true, onClick = onGoToPress)
                    }
                }
            }
        }
        items(list.size, key = { list[it].id }) { index ->
            val track = list[index]
            TrackRow(
                track = track,
                current = track.id == currentId,
                playlists = playlists,
                onClick = { onPlay(index) },
                onPlayNext = { onPlayNext(track) },
                onAddToQueue = { onAddToQueue(track) },
                onAddToPlaylist = { id -> onAddToPlaylist(track, id) },
                onNewPlaylist = { onNewPlaylist(track) },
                onRemoveFromPlaylist = onRemoveFromPlaylist?.let { f -> { f(track) } }
            )
        }
    }
}

@Composable
private fun TrackRow(
    track: Track,
    current: Boolean,
    playlists: List<Playlist>,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: (String) -> Unit,
    onNewPlaylist: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)?
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArt(track, 46.dp, corner = 8.dp, px = 96)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title, color = if (current) Crate.Amber else Crate.Text, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                listOf(track.artist.ifBlank { "Unknown artist" }, formatTime(track.durationMs)).joinToString(" \u00B7 "),
                color = Crate.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            GlyphButton(Glyph.MORE, 18.dp, Crate.Muted, onClick = { menu = true }, box = 40.dp)
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Play next") }, onClick = { menu = false; onPlayNext() })
                DropdownMenuItem(text = { Text("Add to queue") }, onClick = { menu = false; onAddToQueue() })
                playlists.forEach { p ->
                    DropdownMenuItem(
                        text = { Text("Add to ${p.name}") },
                        enabled = track.id !in p.trackIds,
                        onClick = { menu = false; onAddToPlaylist(p.id) }
                    )
                }
                DropdownMenuItem(text = { Text("New playlist\u2026") }, onClick = { menu = false; onNewPlaylist() })
                if (onRemoveFromPlaylist != null) {
                    DropdownMenuItem(text = { Text("Remove from playlist") }, onClick = { menu = false; onRemoveFromPlaylist() })
                }
            }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Crate.Surface,
        title = { Text(title, color = Crate.Text) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text("Name", color = Crate.Muted) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Crate.Text, unfocusedTextColor = Crate.Text,
                    focusedBorderColor = Crate.Amber, unfocusedBorderColor = Crate.Line,
                    cursorColor = Crate.Amber
                )
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) {
                Text("Create", color = Crate.Amber)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Crate.Muted) } }
    )
}
