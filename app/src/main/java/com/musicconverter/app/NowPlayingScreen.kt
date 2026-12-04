package com.musicconverter.app

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun NowPlayingScreen(onOpenLibrary: () -> Unit, onOpenDsp: () -> Unit) {
    val context = LocalContext.current
    val player by AudioEngine.state.collectAsStateWithLifecycle()
    val track = player.current

    val cover by produceState<Bitmap?>(null, track?.id) {
        value = if (track == null) null else LocalLibrary.artwork(context, track, 600)
    }
    val glow = rememberGlow(cover)

    Box(modifier = Modifier.fillMaxSize().background(Crate.Ink)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(480.dp)
                .background(Brush.verticalGradient(listOf(glow.copy(alpha = 0.30f), Color.Transparent)))
        )

        if (track == null) {
            Column(
                modifier = Modifier.fillMaxSize().statusBarsPadding().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GlyphIcon(Glyph.DISC, Crate.Muted, Modifier.size(64.dp))
                Spacer(Modifier.height(16.dp))
                Text("Nothing on the turntable", color = Crate.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Pick a song from your library to start playing.",
                    color = Crate.Muted, fontSize = 13.sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                Pill("OPEN LIBRARY", selected = true, onClick = onOpenLibrary)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 24.dp, vertical = 12.dp)
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "NOW PLAYING", color = Crate.Muted, fontSize = 11.sp,
                            letterSpacing = 3.sp, modifier = Modifier.weight(1f)
                        )
                        Pill("DSP", selected = false, onClick = onOpenDsp)
                    }
                    Spacer(Modifier.height(16.dp))
                    TrackArt(
                        track = track, size = null, corner = 20.dp, px = 600,
                        modifier = Modifier.fillMaxWidth(0.82f).aspectRatio(1f)
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(
                        track.title, color = Crate.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" \u00B7 ")
                            .ifBlank { "Unknown artist" },
                        color = Crate.Muted, fontSize = 14.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(14.dp))
                    VisualizerView(active = player.isPlaying, modifier = Modifier.fillMaxWidth().height(56.dp))
                    Spacer(Modifier.height(8.dp))
                    SeekBar(player)
                    Spacer(Modifier.height(4.dp))
                    Transport(player)
                    player.error?.let { message ->
                        Spacer(Modifier.height(12.dp))
                        Text(
                            message, color = Crate.Danger, fontSize = 12.sp, textAlign = TextAlign.Center,
                            modifier = Modifier.clickable { AudioEngine.clearError() }
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "UP NEXT", color = Crate.Muted, fontSize = 11.sp, letterSpacing = 3.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                }
                itemsIndexed(player.queue) { i, t ->
                    QueueRow(t, current = i == player.index, onClick = { AudioEngine.skipTo(i) },
                        onRemove = { AudioEngine.removeFromQueue(i) })
                }
            }
        }
    }
}

@Composable
private fun SeekBar(player: PlayerState) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = player.durationMs.coerceAtLeast(1L)
    val fraction = (player.positionMs.toFloat() / duration).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = dragging ?: fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { AudioEngine.seekTo((it * duration).toLong()) }
                dragging = null
            },
            colors = SliderDefaults.colors(
                thumbColor = Crate.Amber,
                activeTrackColor = Crate.Amber,
                inactiveTrackColor = Crate.Line
            )
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            val shown = ((dragging ?: fraction) * duration).toLong()
            Text(formatTime(shown), color = Crate.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(formatTime(player.durationMs), color = Crate.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Transport(player: PlayerState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlyphButton(
            Glyph.SHUFFLE, 22.dp, if (player.shuffle) Crate.Amber else Crate.Muted,
            onClick = { AudioEngine.toggleShuffle() }
        )
        GlyphButton(Glyph.PREV, 28.dp, Crate.Text, onClick = { AudioEngine.previous() })
        GlyphButton(
            if (player.isPlaying) Glyph.PAUSE else Glyph.PLAY, 30.dp, Crate.Ink,
            onClick = { AudioEngine.togglePlay() }, background = Crate.Amber, box = 68.dp
        )
        GlyphButton(Glyph.NEXT, 28.dp, Crate.Text, onClick = { AudioEngine.next() })
        GlyphButton(
            if (player.repeat == RepeatKind.ONE) Glyph.REPEAT_ONE else Glyph.REPEAT, 22.dp,
            if (player.repeat == RepeatKind.OFF) Crate.Muted else Crate.Amber,
            onClick = { AudioEngine.cycleRepeat() }
        )
    }
}

@Composable
private fun QueueRow(track: Track, current: Boolean, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (current) Crate.SurfaceHigh else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArt(track, 40.dp, corner = 8.dp, px = 96)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title, color = if (current) Crate.Amber else Crate.Text, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                track.artist.ifBlank { "Unknown artist" }, color = Crate.Muted, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Text(formatTime(track.durationMs), color = Crate.Muted, fontSize = 12.sp)
        if (!current) {
            GlyphButton(Glyph.CLOSE, 14.dp, Crate.Muted, onClick = onRemove, box = 36.dp)
        }
    }
}
