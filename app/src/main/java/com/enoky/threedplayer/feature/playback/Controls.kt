package com.enoky.threedplayer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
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
                Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                    selected == type,
                    role = Role.RadioButton,
                ) {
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

enum class ControlPage(val label: String, val stereo: Boolean) {
    FORMAT("Format", true),
    GLASSES("Glasses", true),
    DEPTH("Depth", true),
    COLOR("Color", true),
    VIDEO("Video", false),
    AUDIO("Audio / CC", false),
    TOOLS("Tools", false),
}

@Composable
private fun <T> Choices(
    title: String,
    options: List<T>,
    current: T?,
    label: (T) -> String,
    placeholder: String = "Off",
    enabled: (T) -> Boolean = { true },
    select: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(
                enabled = options.isNotEmpty(),
                role = Role.Button,
            ) {
                expanded = true
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(
                current?.let(label) ?: placeholder,
                Modifier.weight(1.6f),
                color = if (options.isEmpty()) Muted else Aqua,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (options.isNotEmpty()) Icon(Icons.Default.ArrowDropDown, null, tint = Aqua)
        }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    modifier = Modifier.semantics { selected = option == current },
                    trailingIcon = {
                        if (option == current) Icon(Icons.Default.Check, null, tint = Aqua)
                    },
                    enabled = enabled(option),
                    onClick = {
                        expanded = false
                        select(option)
                    },
                )
            }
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
fun StereoControls(p: PlaybackController, page: ControlPage, showFormat: () -> Unit) {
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
    val packed = p.effective.layout.packed
    if (page == ControlPage.FORMAT) {
        Choices(
            "Input",
            StereoLayout.entries,
            s.layout,
            { if (it == StereoLayout.AUTO) "Auto · " + p.detection.layout.label else it.label },
        ) {
            p.adjust(s.copy(layout = it))
        }
        if (packed) {
            Choices("View", ViewingMode.entries, s.mode, { it.label }) {
                p.adjust(s.copy(mode = it))
            }
            if (p.effective.enabled) Toggle("Swap eyes", s.swap) { p.adjust(s.copy(swap = it)) }
        } else {
            val hint = p.detection.hint.takeIf { s.layout == StereoLayout.AUTO }
            Text(
                if (hint != null) "Possible ${hint.label}. Choose it under Input to try."
                else "For a split picture, choose the matching layout under Input.",
                color = Muted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Toggle("Remember for this video", p.remember) { p.adjust(s, it) }
        return
    }
    if (page == ControlPage.GLASSES) {
        if (!packed || s.mode != ViewingMode.GLASSES) {
            Text("Choose a stereo input and the Glasses view to use these colors.", color = Muted)
            TextButton(onClick = showFormat) { Text("Choose format") }
        }
        Glasses(s.glasses) { p.adjust(s.copy(glasses = it)) }
        val algorithms =
            if (s.glasses == GlassesType.RED) AnaglyphAlgorithm.entries
            else listOf(AnaglyphAlgorithm.COLOR, AnaglyphAlgorithm.GRAY)
        Choices("Conversion", algorithms, s.algorithm, { it.label }) {
            p.adjust(s.copy(algorithm = it))
        }
        var calibrate by remember { mutableStateOf(false) }
        TextButton(onClick = { calibrate = true }) { Text("Check lenses") }
        if (calibrate)
            AlertDialog(
                onDismissRequest = { calibrate = false },
                title = { Text(s.glasses.label) },
                text = { Calibration(s.glasses) },
                confirmButton = { TextButton(onClick = { calibrate = false }) { Text("Done") } },
            )
        return
    }
    if (!p.effective.enabled) {
        Text(
            "Choose a stereo input and a view other than Original to adjust the picture.",
            color = Muted,
        )
        OutlinedButton(onClick = showFormat) { Text("Choose format") }
        return
    }
    if (page == ControlPage.DEPTH) {
        Adjustment("Convergence (%)", s.convergence, -5f..5f) { p.adjust(s.copy(convergence = it)) }
        Adjustment("Vertical alignment (%)", s.vertical, -2f..2f) {
            p.adjust(s.copy(vertical = it))
        }
    } else {
        Adjustment("Brightness", s.brightness, -0.5f..0.5f) { p.adjust(s.copy(brightness = it)) }
        Adjustment("Contrast", s.contrast, 0f..2f) { p.adjust(s.copy(contrast = it)) }
        Adjustment("Saturation", s.saturation, 0f..2f) { p.adjust(s.copy(saturation = it)) }
    }
}

private data class Track(val group: Tracks.Group, val index: Int)

@Composable
private fun TrackPicker(p: PlaybackController, type: Int) {
    val player = p.player ?: return
    val tracks =
        p.tracks.groups
            .filter { it.type == type }
            .flatMap { group -> (0 until group.length).map { Track(group, it) } }
    Choices(
        if (type == C.TRACK_TYPE_AUDIO) "Audio" else "Subtitles",
        tracks,
        tracks.firstOrNull { it.group.isTrackSelected(it.index) },
        { track ->
            val f = track.group.getTrackFormat(track.index)
            val name =
                listOfNotNull(
                        f.label,
                        f.language?.let { Locale.forLanguageTag(it).displayLanguage },
                        f.sampleMimeType?.substringAfter('/'),
                    )
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(" · ")
            "${tracks.indexOf(track)+1}. ${name.ifEmpty { "Track" }}"
        },
        placeholder = if (tracks.isEmpty()) "None available" else "Off",
        enabled = { it.group.isTrackSupported(it.index) },
    ) { track ->
        player.trackSelectionParameters =
            player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(type, false)
                .setOverrideForType(
                    TrackSelectionOverride(track.group.mediaTrackGroup, track.index)
                )
                .build()
    }
}

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun PlaybackOptions(
    page: ControlPage,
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
    when (page) {
        ControlPage.VIDEO -> {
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
                select = resize,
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
        }
        ControlPage.AUDIO -> {
            TrackPicker(p, C.TRACK_TYPE_AUDIO)
            TrackPicker(p, C.TRACK_TYPE_TEXT)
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
        }
        ControlPage.TOOLS -> {
            OutlinedButton(onClick = pip) { Text("Picture-in-picture") }
            OutlinedButton(onClick = lock) { Text("Lock controls") }
        }
        else -> Unit
    }
}
