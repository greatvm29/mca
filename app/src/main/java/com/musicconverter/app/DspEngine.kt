package com.musicconverter.app

import android.content.Context
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Shared, persisted DSP settings (the UI writes them, [DspEngine] inside the playback
 * service applies them to the real audio session) plus what the device can do.
 */
object DspStore {

    private const val PREFS = "crate_dsp"
    private const val KEY = "settings"

    private var prefs: android.content.SharedPreferences? = null

    private val _settings = MutableStateFlow(DspSettings())
    val settings: StateFlow<DspSettings> = _settings.asStateFlow()

    private val _caps = MutableStateFlow(DspCaps())
    val caps: StateFlow<DspCaps> = _caps.asStateFlow()

    /** (frequency Hz, gain dB) control points; band gains are interpolated on a log-frequency axis. */
    private val PRESETS: Map<String, List<Pair<Int, Float>>> = linkedMapOf(
        "Flat" to listOf(60 to 0f, 16000 to 0f),
        "Bass boost" to listOf(60 to 6f, 250 to 4f, 1000 to 0f, 16000 to 0f),
        "Treble boost" to listOf(60 to 0f, 2000 to 0f, 8000 to 4f, 16000 to 6f),
        "Vocal" to listOf(60 to -3f, 250 to -1f, 1000 to 3f, 4000 to 4f, 16000 to -1f),
        "Rock" to listOf(60 to 5f, 250 to 2f, 1000 to -2f, 4000 to 3f, 16000 to 5f),
        "Loudness" to listOf(60 to 6f, 250 to 1f, 1000 to -1f, 4000 to 2f, 16000 to 5f)
    )

    val presetNames: List<String> get() = PRESETS.keys.toList()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        p.getString(KEY, null)?.let { json ->
            try {
                val o = JSONObject(json)
                val arr = o.optJSONArray("bands") ?: JSONArray()
                _settings.value = DspSettings(
                    enabled = o.optBoolean("enabled", true),
                    bandLevels = (0 until arr.length()).map { arr.getInt(it) },
                    bassBoost = o.optInt("bass", 0).coerceIn(0, 1000),
                    virtualizer = o.optInt("virt", 0).coerceIn(0, 1000),
                    loudnessGainMb = o.optInt("loud", 0).coerceIn(0, 1500),
                    preset = o.optString("preset", "Flat")
                )
            } catch (e: Exception) {
                // corrupt file: keep defaults
            }
        }
    }

    fun update(block: (DspSettings) -> DspSettings) {
        _settings.update(block)
        val s = _settings.value
        prefs?.edit()?.putString(
            KEY,
            JSONObject()
                .put("enabled", s.enabled)
                .put("bands", JSONArray(s.bandLevels))
                .put("bass", s.bassBoost)
                .put("virt", s.virtualizer)
                .put("loud", s.loudnessGainMb)
                .put("preset", s.preset)
                .toString()
        )?.apply()
    }

    fun publishCaps(caps: DspCaps) {
        _caps.value = caps
    }

    fun setBand(index: Int, levelMb: Int) {
        val n = _caps.value.bandCenterHz.size
        if (index !in 0 until n) return
        update { s ->
            val levels = (0 until n).map { s.bandLevels.getOrElse(it) { 0 } }.toMutableList()
            levels[index] = levelMb.coerceIn(_caps.value.minLevelMb, _caps.value.maxLevelMb)
            s.copy(bandLevels = levels, preset = "Custom")
        }
    }

    fun applyPreset(name: String) {
        val curve = PRESETS[name] ?: return
        val caps = _caps.value
        val levels = caps.bandCenterHz.map { hz ->
            (interpolateDb(curve, hz) * 100f).roundToInt().coerceIn(caps.minLevelMb, caps.maxLevelMb)
        }
        update { it.copy(bandLevels = levels, preset = name) }
    }

    fun reset() {
        update { DspSettings(enabled = it.enabled) }
        applyPreset("Flat")
    }

    private fun interpolateDb(curve: List<Pair<Int, Float>>, hz: Int): Float {
        if (hz <= curve.first().first) return curve.first().second
        if (hz >= curve.last().first) return curve.last().second
        for (i in 0 until curve.size - 1) {
            val (f0, g0) = curve[i]
            val (f1, g1) = curve[i + 1]
            if (hz in f0..f1) {
                val t = (ln(hz.toDouble()) - ln(f0.toDouble())) / (ln(f1.toDouble()) - ln(f0.toDouble()))
                return g0 + (g1 - g0) * t.toFloat()
            }
        }
        return 0f
    }
}

/**
 * Drives Android's audio effects (equaliser, bass boost, virtualiser, loudness enhancer)
 * on the player's audio session, so the settings in [DspStore] genuinely change the sound.
 * Every effect is optional: devices without one simply report it as unsupported in [DspCaps].
 */
class DspEngine(private val scope: CoroutineScope) {

    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null
    private var sessionId = 0
    private var job: Job? = null

    fun attach(audioSessionId: Int) {
        if (audioSessionId == sessionId && eq != null) return
        releaseEffects()
        sessionId = audioSessionId
        if (audioSessionId == 0) return

        eq = create { Equalizer(0, audioSessionId) }
        bass = create { BassBoost(0, audioSessionId) }
        virt = create { Virtualizer(0, audioSessionId) }
        loud = create { LoudnessEnhancer(audioSessionId) }

        val e = eq
        val bands = e?.numberOfBands?.toInt() ?: 0
        val range = e?.bandLevelRange
        DspStore.publishCaps(
            DspCaps(
                ready = true,
                equalizer = e != null && bands > 0,
                bandCenterHz = (0 until bands).map { (e!!.getCenterFreq(it.toShort()) / 1000) },
                minLevelMb = range?.getOrNull(0)?.toInt() ?: -1500,
                maxLevelMb = range?.getOrNull(1)?.toInt() ?: 1500,
                bassBoost = bass?.strengthSupported == true,
                virtualizer = virt?.strengthSupported == true,
                loudness = loud != null
            )
        )
        // Re-apply the saved preset's shape if the user never customised the bands.
        if (DspStore.settings.value.bandLevels.size != bands && bands > 0) {
            DspStore.applyPreset(DspStore.settings.value.preset.takeIf { it != "Custom" } ?: "Flat")
        }

        job?.cancel()
        job = scope.launch {
            DspStore.settings.collect { apply(it) }
        }
    }

    private fun <T : AudioEffect> create(factory: () -> T): T? =
        try {
            factory()
        } catch (e: Exception) {
            null // effect not available on this device / session
        }

    private fun apply(s: DspSettings) {
        try {
            eq?.let { e ->
                e.enabled = s.enabled
                val range = e.bandLevelRange
                for (b in 0 until e.numberOfBands.toInt()) {
                    val level = s.bandLevels.getOrElse(b) { 0 }
                        .coerceIn(range[0].toInt(), range[1].toInt())
                    e.setBandLevel(b.toShort(), level.toShort())
                }
            }
        } catch (e: Exception) {
            // device rejected the change; keep playing
        }
        try {
            bass?.let { b ->
                b.enabled = s.enabled && s.bassBoost > 0
                if (b.strengthSupported) b.setStrength(s.bassBoost.toShort())
            }
        } catch (e: Exception) {
            // ignore
        }
        try {
            virt?.let { v ->
                v.enabled = s.enabled && s.virtualizer > 0
                if (v.strengthSupported) v.setStrength(s.virtualizer.toShort())
            }
        } catch (e: Exception) {
            // ignore
        }
        try {
            loud?.let { l ->
                l.setTargetGain(s.loudnessGainMb)
                l.enabled = s.enabled && s.loudnessGainMb > 0
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun releaseEffects() {
        job?.cancel()
        eq?.release(); bass?.release(); virt?.release(); loud?.release()
        eq = null; bass = null; virt = null; loud = null
    }

    fun release() {
        releaseEffects()
        sessionId = 0
        DspStore.publishCaps(DspCaps())
    }
}
