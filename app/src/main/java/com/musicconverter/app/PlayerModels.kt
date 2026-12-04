package com.musicconverter.app

import android.net.Uri

/** One audio file in the device's music library (a row from MediaStore). */
data class Track(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val relativePath: String,
    val dateAdded: Long
) {
    /** True for files pressed by the converter (Music/MusicConverter). */
    val isCrate: Boolean
        get() = relativePath.startsWith("Music/${MusicLibrary.FOLDER_NAME}", ignoreCase = true)
}

/** A user-made playlist. Tracks are referenced by MediaStore id. */
data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<Long>
)

enum class RepeatKind { OFF, ALL, ONE }

/** Everything the UI needs to draw the player. Produced by [AudioEngine]. */
data class PlayerState(
    val connected: Boolean = false,
    val queue: List<Track> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: RepeatKind = RepeatKind.OFF,
    val error: String? = null
) {
    val current: Track? get() = queue.getOrNull(index)
}

/** User-adjustable audio-processing settings. Applied for real by [DspEngine]. */
data class DspSettings(
    val enabled: Boolean = true,
    /** Equaliser band gains in millibels, one per band the device offers. Empty = flat. */
    val bandLevels: List<Int> = emptyList(),
    /** 0..1000 */
    val bassBoost: Int = 0,
    /** 0..1000 (stereo widening) */
    val virtualizer: Int = 0,
    /** Extra loudness in millibels, 0..1500 */
    val loudnessGainMb: Int = 0,
    val preset: String = "Flat"
)

/** What this device's audio effects can actually do, filled in by [DspEngine]. */
data class DspCaps(
    val ready: Boolean = false,
    val equalizer: Boolean = false,
    val bandCenterHz: List<Int> = emptyList(),
    val minLevelMb: Int = -1500,
    val maxLevelMb: Int = 1500,
    val bassBoost: Boolean = false,
    val virtualizer: Boolean = false,
    val loudness: Boolean = false
)

fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val m = total / 60
    val s = total % 60
    return "$m:${if (s < 10) "0" else ""}$s"
}
