package com.enoky.threedplayer

import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import kotlin.math.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun Watch(p: PlaybackController, pip: Boolean, subtitle: () -> Unit, enterPip: () -> Unit) {
    val player = p.player ?: return
    val activity = requireNotNull(androidx.activity.compose.LocalActivity.current)
    val audio = remember { activity.getSystemService(AudioManager::class.java) }
    val window = activity.window
    var panel by remember { mutableStateOf<ControlPage?>(null) }
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var fit by remember { mutableIntStateOf(0) }
    var drag by remember { mutableStateOf<Long?>(null) }
    var notice by remember { mutableStateOf("") }
    var brightness by remember { mutableFloatStateOf(window.attributes.screenBrightness) }
    val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    var volume by remember {
        mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat())
    }
    fun setBrightness(value: Float) {
        brightness = value.coerceIn(.01f, 1f)
        window.attributes = window.attributes.apply { screenBrightness = brightness }
    }
    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, maxVolume.toFloat())
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume.roundToInt(), 0) }
    }
    fun seek(delta: Long) {
        if (player.isCurrentMediaItemSeekable)
            player.seekTo((player.currentPosition + delta).coerceIn(0, p.duration))
    }
    DisposableEffect(Unit) {
        val original = window.attributes.screenBrightness
        onDispose { window.attributes = window.attributes.apply { screenBrightness = original } }
    }
    LaunchedEffect(notice) {
        if (notice.isNotBlank()) {
            delay(1100)
            notice = ""
        }
    }
    LaunchedEffect(controls, p.playing, panel, drag != null, locked) {
        if (p.playing && panel == null && drag == null && !locked) {
            delay(3500)
            controls = false
        }
    }
    BackHandler {
        when {
            locked -> locked = false
            panel != null -> panel = null
            else -> p.close()
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
        val wide = maxWidth >= 840.dp || (maxWidth >= 600.dp && maxWidth > maxHeight)
        val compact = maxHeight < 400.dp
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    useController = false
                    setKeepContentOnPlayerReset(true)
                    setEnableComposeSurfaceSyncWorkaround(true)
                }
            },
            modifier =
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = if (pip) 1f else zoom
                    scaleY = scaleX
                },
            onRelease = { it.player = null },
            update = {
                it.player = player
                it.resizeMode = fit
                it.keepScreenOn = p.playing || p.buffering
            },
        )
        if (pip) return@BoxWithConstraints
        if (p.buffering) CircularProgressIndicator(Modifier.align(Alignment.Center))
        if (!locked)
            Box(
                Modifier.matchParentSize()
                    .pointerInput(player) {
                        detectTapGestures(
                            onTap = { controls = !controls },
                            onDoubleTap = {
                                val delta = if (it.x < size.width / 2) -10000L else 10000L
                                seek(delta)
                                notice = if (delta > 0) "+10 s" else "−10 s"
                            },
                        )
                    }
                    .pointerInput(player) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var axis = ""
                            var distance = 0f
                            val start = player.currentPosition
                            var active = true
                            while (active) {
                                val event = awaitPointerEvent()
                                active = event.changes.any { it.pressed }
                                if (event.changes.size > 1) axis = "pinch"
                                val change = event.changes.first()
                                val diff = change.position - down.position
                                if (
                                    axis.isEmpty() &&
                                        diff.getDistance() > viewConfiguration.touchSlop
                                ) {
                                    axis =
                                        if (abs(diff.x) > abs(diff.y)) "seek"
                                        else if (down.position.x < size.width / 2) "light"
                                        else "audio"
                                }
                                if (axis.isEmpty()) continue
                                event.changes.forEach { it.consume() }
                                val dy =
                                    (change.previousPosition.y - change.position.y) / size.height
                                when (axis) {
                                    "pinch" -> {
                                        zoom = (zoom * event.calculateZoom()).coerceIn(1f, 3f)
                                        drag = null
                                    }
                                    "seek" -> {
                                        distance += change.position.x - change.previousPosition.x
                                        if (player.isCurrentMediaItemSeekable)
                                            drag =
                                                (start + (distance / size.width * 120000).toLong())
                                                    .coerceIn(0, p.duration)
                                    }
                                    "light" -> {
                                        setBrightness(
                                            (if (brightness < 0) .5f else brightness) + dy
                                        )
                                        notice = "Screen ${(brightness*100).roundToInt()}%"
                                    }
                                    "audio" -> {
                                        setVolume(volume + dy * maxVolume)
                                        notice = "Volume ${volume.roundToInt()}"
                                    }
                                }
                            }
                            drag?.let { player.seekTo(it) }
                            drag = null
                        }
                    }
            )
        if (controls && panel == null && !locked) {
            Box(
                Modifier.matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(.85f),
                                Color.Transparent,
                                Color.Black.copy(.85f),
                            )
                        )
                    )
                    .safeDrawingPadding()
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { p.close() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close video")
                    }
                    Text(
                        p.video?.name.orEmpty(),
                        Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = { panel = ControlPage.FORMAT }) { Text("3D") }
                    IconButton(onClick = { panel = ControlPage.VIDEO }) {
                        Icon(Icons.Default.MoreVert, "Playback and subtitles")
                    }
                }
                Row(
                    Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    TextButton(
                        onClick = { seek(-10000) },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                    ) {
                        Text("−10 s")
                    }
                    FilledIconButton(
                        onClick = p::toggle,
                        modifier = Modifier.size(if (compact) 52.dp else 68.dp),
                    ) {
                        if (p.playing)
                            Text(
                                "Ⅱ",
                                fontSize = 24.sp,
                                modifier = Modifier.semantics { contentDescription = "Pause" },
                            )
                        else Icon(Icons.Default.PlayArrow, "Play", Modifier.size(36.dp))
                    }
                    TextButton(
                        onClick = { seek(10000) },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                    ) {
                        Text("+10 s")
                    }
                }
                Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(timestamp(drag ?: p.position), fontSize = 12.sp)
                        Slider(
                            (drag ?: p.position).toFloat(),
                            { drag = it.toLong() },
                            Modifier.weight(1f).padding(horizontal = 8.dp).semantics {
                                contentDescription = "Seek"
                            },
                            enabled = player.isCurrentMediaItemSeekable,
                            valueRange = 0f..p.duration.coerceAtLeast(1).toFloat(),
                            onValueChangeFinished = {
                                drag?.let { player.seekTo(it) }
                                drag = null
                            },
                        )
                        Text(timestamp(p.duration), fontSize = 12.sp)
                    }
                    if (!compact)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            val s = p.effective
                            TextButton(onClick = { panel = ControlPage.FORMAT }) {
                                Text(
                                    if (p.hdr) "HDR · Original"
                                    else
                                        s.layout.label +
                                            " · " +
                                            if (!s.enabled) "Original"
                                            else if (s.mode == ViewingMode.GLASSES) s.glasses.label
                                            else s.mode.label
                                )
                            }
                            if (s.enabled)
                                TextButton(
                                    onClick = { p.adjust(p.settings.copy(swap = !s.swap)) }
                                ) {
                                    Text(if (s.swap) "✓ Swapped" else "Swap eyes")
                                }
                            TextButton(onClick = { panel = ControlPage.AUDIO }) {
                                Text("Audio / CC")
                            }
                            TextButton(onClick = enterPip) { Text("PiP") }
                        }
                }
            }
        }
        if (locked)
            OutlinedButton(
                onClick = { locked = false },
                modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding(),
            ) {
                Text("Unlock")
            }
        if (notice.isNotBlank() || drag != null)
            Text(
                drag?.let(::timestamp) ?: notice,
                Modifier.align(Alignment.Center).background(Ink, CircleShape).padding(14.dp),
            )
        panel?.let { page ->
            Box(Modifier.matchParentSize().clickable { panel = null })
            val bounds =
                if (wide)
                    Modifier.width(minOf(400.dp, maxWidth * .55f))
                        .fillMaxHeight()
                        .align(Alignment.CenterEnd)
                else
                    Modifier.fillMaxWidth()
                        .heightIn(max = maxHeight * .9f)
                        .align(Alignment.BottomCenter)
            Surface(bounds, shape = RoundedCornerShape(20.dp), color = Panel.copy(.98f)) {
                Column(Modifier.safeDrawingPadding()) {
                    Row(
                        Modifier.padding(start = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (page.stereo) "3D settings" else "Playback",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (page.stereo && !p.direct && !p.hdr)
                            TextButton(
                                onClick = {
                                    p.adjust(StereoSettings())
                                    panel = ControlPage.FORMAT
                                }
                            ) {
                                Text("Reset 3D")
                            }
                        IconButton(onClick = { panel = null }) { Icon(Icons.Default.Close, "Done") }
                    }
                    Row(Modifier.fillMaxWidth().selectableGroup()) {
                        ControlPage.entries
                            .filter { it.stereo == page.stereo }
                            .forEach { option ->
                                val active = option == page
                                Box(
                                    Modifier.weight(1f)
                                        .heightIn(min = 48.dp)
                                        .background(
                                            if (active) Aqua.copy(.1f) else Color.Transparent
                                        )
                                        .selectable(active, role = Role.Tab) { panel = option },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        option.label,
                                        Modifier.padding(vertical = 6.dp),
                                        color = if (active) Aqua else Muted,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                    if (active)
                                        HorizontalDivider(
                                            Modifier.align(Alignment.BottomCenter),
                                            2.dp,
                                            Aqua,
                                        )
                                }
                            }
                    }
                    key(page) {
                        PanelBody(Modifier.weight(1f, fill = false)) {
                            if (page.stereo) StereoControls(p, page) { panel = ControlPage.FORMAT }
                            else {
                                PlaybackOptions(
                                    page,
                                    p,
                                    {
                                        panel = null
                                        subtitle()
                                    },
                                    fit,
                                    { fit = it },
                                    zoom,
                                    { zoom = it },
                                    {
                                        panel = null
                                        enterPip()
                                    },
                                    {
                                        panel = null
                                        locked = true
                                    },
                                )
                                if (page == ControlPage.TOOLS) {
                                    Text("Screen brightness")
                                    Slider(
                                        if (brightness < 0) .5f else brightness,
                                        ::setBrightness,
                                        Modifier.semantics {
                                            contentDescription = "Screen brightness"
                                        },
                                    )
                                }
                                if (page == ControlPage.AUDIO) {
                                    Text("Volume")
                                    Slider(
                                        volume,
                                        ::setVolume,
                                        Modifier.semantics { contentDescription = "Volume" },
                                        valueRange = 0f..maxVolume.toFloat(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Retain explicit paging for short windows and large accessibility fonts.
@Composable
private fun PanelBody(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxWidth()) {
        Column(
            Modifier.weight(1f, fill = false)
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            content = content,
        )
        if (scroll.canScrollForward || scroll.canScrollBackward) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(
                    enabled = scroll.canScrollBackward,
                    onClick = {
                        scope.launch {
                            scroll.animateScrollTo(
                                (scroll.value - scroll.viewportSize).coerceAtLeast(0)
                            )
                        }
                    },
                ) {
                    Text("Previous")
                }
                TextButton(
                    enabled = scroll.canScrollForward,
                    onClick = {
                        scope.launch {
                            scroll.animateScrollTo(
                                (scroll.value + scroll.viewportSize).coerceAtMost(scroll.maxValue)
                            )
                        }
                    },
                ) {
                    Text("More")
                }
            }
        }
    }
}
