package com.musicconverter.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

/**
 * Equaliser + effects. Every control writes to [DspStore], and [DspEngine] applies the
 * values to the live audio session; controls the device cannot honour are marked as such.
 */
@Composable
fun DspScreen() {
    val settings by DspStore.settings.collectAsStateWithLifecycle()
    val caps by DspStore.caps.collectAsStateWithLifecycle()
    val sliderColors = SliderDefaults.colors(
        thumbColor = Crate.Amber, activeTrackColor = Crate.Amber, inactiveTrackColor = Crate.Line
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Crate.Ink)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("DSP", color = Crate.Text, fontWeight = FontWeight.Black, fontSize = 22.sp, letterSpacing = 6.sp)
                Text("equaliser & sound shaping", color = Crate.Muted, fontSize = 11.sp, letterSpacing = 1.sp)
            }
            Switch(
                checked = settings.enabled,
                onCheckedChange = { on -> DspStore.update { it.copy(enabled = on) } },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Crate.Ink, checkedTrackColor = Crate.Amber,
                    uncheckedThumbColor = Crate.Muted, uncheckedTrackColor = Crate.SurfaceHigh
                )
            )
        }
        Spacer(Modifier.height(16.dp))

        if (!caps.ready) {
            Card {
                Text("Audio effects are starting\u2026", color = Crate.Text, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "They attach to the player as soon as it is ready. If this stays, your device may not offer audio effects.",
                    color = Crate.Muted, fontSize = 12.sp
                )
            }
            return@Column
        }

        SectionLabel("EQUALISER")
        if (caps.equalizer) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(DspStore.presetNames) { name ->
                    Pill(name, selected = settings.preset == name, onClick = { DspStore.applyPreset(name) })
                }
            }
            Spacer(Modifier.height(8.dp))
            Card {
                caps.bandCenterHz.forEachIndexed { i, hz ->
                    val level = settings.bandLevels.getOrElse(i) { 0 }
                    LabelRow(formatHz(hz), formatDb(level))
                    Slider(
                        value = level.toFloat(),
                        onValueChange = { DspStore.setBand(i, it.roundToInt()) },
                        valueRange = caps.minLevelMb.toFloat()..caps.maxLevelMb.toFloat(),
                        enabled = settings.enabled,
                        colors = sliderColors
                    )
                }
            }
        } else {
            Card { Text("This device does not provide an equaliser.", color = Crate.Muted, fontSize = 13.sp) }
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel("EFFECTS")
        Card {
            LabelRow("Bass boost", if (caps.bassBoost) "${settings.bassBoost / 10}%" else "not supported")
            Slider(
                value = settings.bassBoost.toFloat(),
                onValueChange = { v -> DspStore.update { it.copy(bassBoost = v.roundToInt()) } },
                valueRange = 0f..1000f,
                enabled = settings.enabled && caps.bassBoost,
                colors = sliderColors
            )
            LabelRow("Stereo widening", if (caps.virtualizer) "${settings.virtualizer / 10}%" else "not supported")
            Slider(
                value = settings.virtualizer.toFloat(),
                onValueChange = { v -> DspStore.update { it.copy(virtualizer = v.roundToInt()) } },
                valueRange = 0f..1000f,
                enabled = settings.enabled && caps.virtualizer,
                colors = sliderColors
            )
            LabelRow("Loudness gain", if (caps.loudness) "+${formatGain(settings.loudnessGainMb)} dB" else "not supported")
            Slider(
                value = settings.loudnessGainMb.toFloat(),
                onValueChange = { v -> DspStore.update { it.copy(loudnessGainMb = v.roundToInt()) } },
                valueRange = 0f..1500f,
                enabled = settings.enabled && caps.loudness,
                colors = sliderColors
            )
        }

        Spacer(Modifier.height(16.dp))
        Pill("RESET ALL", selected = false, onClick = { DspStore.reset() })
        Spacer(Modifier.height(8.dp))
        Text(
            "Effects are applied by Android's audio engine and may sound different between devices. " +
                "Raise loudness gain carefully; large values can distort.",
            color = Crate.Muted, fontSize = 11.sp
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Crate.Muted, fontSize = 11.sp, letterSpacing = 3.sp, modifier = Modifier.padding(bottom = 8.dp))
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Crate.Surface)
            .padding(16.dp)
    ) { content() }
}

@Composable
private fun LabelRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = Crate.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, color = Crate.Amber, fontSize = 13.sp)
    }
}

private fun formatHz(hz: Int): String = if (hz >= 1000) "${hz / 1000}${if (hz % 1000 >= 100) "." + (hz % 1000) / 100 else ""} kHz" else "$hz Hz"

private fun formatGain(mb: Int): String = "${mb / 100}.${(mb % 100) / 10}"

private fun formatDb(mb: Int): String = (if (mb > 0) "+" else if (mb < 0) "-" else "") + formatGain(kotlin.math.abs(mb)) + " dB"
