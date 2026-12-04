package com.musicconverter.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private enum class CrateTab(val label: String, val glyph: Glyph) {
    PRESS("PRESS", Glyph.DISC),
    LIBRARY("LIBRARY", Glyph.LIST),
    PLAYING("PLAYING", Glyph.PLAY),
    DSP("DSP", Glyph.SLIDERS)
}

/**
 * App root: the existing converter ([MainScreen]) plus the player screens, joined by a
 * tab bar and a mini-player. Each tab keeps its own saved state when you switch away,
 * and playback lives in the service so it never depends on which tab is showing.
 */
@Composable
fun CrateRootScreen(sharedUrl: String?, onSharedUrlConsumed: () -> Unit) {
    val context = LocalContext.current
    var tabName by rememberSaveable { mutableStateOf(CrateTab.PRESS.name) }
    val tab = CrateTab.valueOf(tabName)
    val holder: SaveableStateHolder = rememberSaveableStateHolder()
    val player by AudioEngine.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { AudioEngine.connect(context) }
    // A link shared from YouTube always lands on the converter.
    LaunchedEffect(sharedUrl) { if (sharedUrl != null) tabName = CrateTab.PRESS.name }
    BackHandler(enabled = tab != CrateTab.PRESS) { tabName = CrateTab.PRESS.name }

    Column(modifier = Modifier.fillMaxSize().background(Crate.Ink)) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.navigationBars)) {
            holder.SaveableStateProvider(tabName) {
                when (tab) {
                    CrateTab.PRESS -> MainScreen(sharedUrl = sharedUrl, onSharedUrlConsumed = onSharedUrlConsumed)
                    CrateTab.LIBRARY -> LibraryScreen(onGoToPress = { tabName = CrateTab.PRESS.name })
                    CrateTab.PLAYING -> NowPlayingScreen(
                        onOpenLibrary = { tabName = CrateTab.LIBRARY.name },
                        onOpenDsp = { tabName = CrateTab.DSP.name }
                    )
                    CrateTab.DSP -> DspScreen()
                }
            }
        }

        if (player.current != null && tab != CrateTab.PLAYING) {
            MiniPlayer(player, onOpen = { tabName = CrateTab.PLAYING.name })
        }
        CrateTabBar(selected = tab, onSelect = { tabName = it.name })
    }
}

@Composable
private fun MiniPlayer(player: PlayerState, onOpen: () -> Unit) {
    val track = player.current ?: return
    val fraction = if (player.durationMs > 0) (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f) else 0f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Crate.SurfaceHigh)
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackArt(track, 40.dp, corner = 8.dp, px = 96)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, color = Crate.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    track.artist.ifBlank { "Unknown artist" }, color = Crate.Muted, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            GlyphButton(Glyph.PREV, 20.dp, Crate.Text, onClick = { AudioEngine.previous() }, box = 40.dp)
            GlyphButton(
                if (player.isPlaying) Glyph.PAUSE else Glyph.PLAY, 22.dp, Crate.Amber,
                onClick = { AudioEngine.togglePlay() }, box = 44.dp
            )
            GlyphButton(Glyph.NEXT, 20.dp, Crate.Text, onClick = { AudioEngine.next() }, box = 40.dp)
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Crate.Line)) {
            Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(Crate.Amber))
        }
    }
}

@Composable
private fun CrateTabBar(selected: CrateTab, onSelect: (CrateTab) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Crate.Surface)
            .navigationBarsPadding()
            .padding(vertical = 6.dp)
    ) {
        CrateTab.values().forEach { t ->
            val active = t == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(t) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GlyphIcon(t.glyph, if (active) Crate.Amber else Crate.Muted, Modifier.size(22.dp))
                Spacer(Modifier.height(3.dp))
                Text(
                    t.label, fontSize = 10.sp, letterSpacing = 1.sp,
                    color = if (active) Crate.Amber else Crate.Muted
                )
            }
        }
    }
}
