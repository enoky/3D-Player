package com.enoky.threedplayer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.ui.AspectRatioFrameLayout
import java.util.Locale

private val GlassesType.colors
    get() =
        when (this) {
            GlassesType.RED -> Color.Red to Color.Cyan
            GlassesType.GREEN -> Color.Green to Color.Magenta
            GlassesType.AMBER -> Color.Yellow to Color.Blue
        }

@Composable
fun Glasses(selected: GlassesType, change: (GlassesType) -> Unit) {
    Column {
        GlassesType.entries.forEach { type ->
            val (left, right) = type.colors
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.RadioButton) {
                    change(type)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected == type, null)
                Spacer(Modifier.width(12.dp))
                listOf(left, right).forEach {
                    Box(
                        Modifier.padding(end = 3.dp)
                            .size(21.dp, 15.dp)
                            .background(it, RoundedCornerShape(5.dp))
                    )
                }
                Text(type.label, Modifier.padding(start = 10.dp))
            }
        }
    }
}

@Composable
fun Calibration(type: GlassesType) {
    val (l, r) = type.colors
    Column(Modifier.widthIn(max = 500.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .background(Color.Black, RoundedCornerShape(16.dp))
                .padding(20.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Text("L", color = l, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            Text("+", color = Color.White, fontSize = 36.sp)
            Text("R", color = r, fontSize = 36.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            "Close one eye at a time. L should be brighter through the left lens, R through the right. Both eyes should see the cross. Take a break if viewing feels uncomfortable.",
            Modifier.padding(top = 8.dp),
            color = Muted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun <T> Choices(
    title: String,
    options: List<T>,
    current: T,
    label: (T) -> String,
    select: (T) -> Unit,
) {
    Text(title, fontWeight = FontWeight.SemiBold)
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(option == current, { select(option) }, { Text(label(option)) })
        }
    }
}

@Composable
private fun Adjustment(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    change: (Float) -> Unit,
) {
    Text("$title   " + "%.2f".format(value), color = Muted)
    Slider(value, change, Modifier.semantics { contentDescription = title }, valueRange = range)
}

@Composable
private fun Toggle(title: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(value, change, Modifier.semantics { contentDescription = title })
    }
}

@Composable
fun StereoControls(p: PlaybackController) {
    val s = p.settings
    if (p.direct) {
        Text("Original playback is active because video processing was bypassed.")
        OutlinedButton(onClick = { p.prepare() }) { Text("Retry 3D playback") }
        return
    }
    if (p.hdr) {
        Text("HDR video is shown in its original format. Use SDR video for 3D conversion.")
        return
    }
    Choices(
        "Input · detected " + p.detection.layout.label,
        StereoLayout.entries,
        s.layout,
        { it.label },
    ) {
        p.adjust(s.copy(layout = it))
    }
    p.detection.hint?.let {
        if (s.layout == StereoLayout.AUTO)
            Text("Possible ${it.label}. Select it above to try.", color = Aqua)
    }
    if (p.effective.layout.packed) {
        Choices("View", ViewingMode.entries, s.mode, { it.label }) { p.adjust(s.copy(mode = it)) }
        if (s.mode == ViewingMode.GLASSES) {
            Text("Glasses", fontWeight = FontWeight.SemiBold)
            Glasses(s.glasses) { p.adjust(s.copy(glasses = it)) }
            val algorithms =
                if (s.glasses == GlassesType.RED) AnaglyphAlgorithm.entries
                else listOf(AnaglyphAlgorithm.COLOR, AnaglyphAlgorithm.GRAY)
            Choices("Conversion", algorithms, s.algorithm, { it.label }) {
                p.adjust(s.copy(algorithm = it))
            }
        }
        if (s.mode != ViewingMode.ORIGINAL) {
            Toggle("Swap eyes", s.swap) { p.adjust(s.copy(swap = it)) }
            Adjustment("Convergence (%)", s.convergence, -5f..5f) {
                p.adjust(s.copy(convergence = it))
            }
            Adjustment("Vertical alignment (%)", s.vertical, -2f..2f) {
                p.adjust(s.copy(vertical = it))
            }
            Adjustment("Brightness", s.brightness, -0.5f..0.5f) {
                p.adjust(s.copy(brightness = it))
            }
            Adjustment("Contrast", s.contrast, 0f..2f) { p.adjust(s.copy(contrast = it)) }
            Adjustment("Saturation", s.saturation, 0f..2f) { p.adjust(s.copy(saturation = it)) }
        }
    } else
        Text(
            "Original picture. For a split image select the matching side-by-side or top/bottom layout.",
            color = Muted,
        )
    Toggle("Remember for this video", p.remember) { p.adjust(s, it) }
    OutlinedButton(onClick = { p.adjust(StereoSettings()) }) { Text("Reset 3D settings") }
    Calibration(s.glasses)
}

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun PlaybackOptions(
    p: PlaybackController,
    subtitle: () -> Unit,
    fit: Int,
    resize: (Int) -> Unit,
    zoom: Float,
    scale: (Float) -> Unit,
    pip: () -> Unit,
    lock: () -> Unit,
) {
    val player = p.player ?: return
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    Choices("Speed", listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f), speed, { "$it×" }) {
        player.setPlaybackSpeed(it)
        speed = it
    }
    Choices(
        "Picture",
        listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            AspectRatioFrameLayout.RESIZE_MODE_FILL,
        ),
        fit,
        {
            when (it) {
                0 -> "Fit"
                4 -> "Crop"
                else -> "Stretch"
            }
        },
        resize,
    )
    Adjustment("Zoom", zoom, 1f..3f, scale)
    TextButton(
        onClick = {
            scale(1f)
            resize(0)
        }
    ) {
        Text("Reset picture")
    }
    for (type in listOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_TEXT)) {
        Text(
            if (type == C.TRACK_TYPE_AUDIO) "Audio tracks" else "Subtitles",
            fontWeight = FontWeight.Bold,
        )
        val groups = p.tracks.groups.filter { it.type == type }
        for (group in groups) for (i in 0 until group.length) {
            val f = group.getTrackFormat(i)
            val label =
                listOfNotNull(
                        f.label,
                        f.language?.let { Locale.forLanguageTag(it).displayLanguage },
                        f.sampleMimeType?.substringAfter('/'),
                    )
                    .joinToString(" · ")
            TextButton(
                enabled = group.isTrackSupported(i),
                onClick = {
                    player.trackSelectionParameters =
                        player.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(type, false)
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i))
                            .build()
                },
            ) {
                Text((if (group.isTrackSelected(i)) "✓ " else "") + label)
            }
        }
    }
    TextButton(
        onClick = {
            player.trackSelectionParameters =
                player.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
        }
    ) {
        Text("Turn off subtitles")
    }
    OutlinedButton(onClick = subtitle) { Text("Open subtitle file") }
    OutlinedButton(onClick = pip) { Text("Picture-in-picture") }
    OutlinedButton(onClick = lock) { Text("Lock controls") }
}
