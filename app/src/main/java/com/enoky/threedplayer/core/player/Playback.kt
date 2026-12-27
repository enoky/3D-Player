package com.enoky.threedplayer

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.*
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.*
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

@AndroidEntryPoint
class PlaybackService : MediaSessionService() {
    @Inject lateinit var playback: PlaybackController
    private lateinit var session: MediaSession

    override fun onCreate() {
        super.onCreate()
        session = MediaSession.Builder(this, playback.attach()).build()
        playback.onReplacement = { session.player = it }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        session.release()
        playback.detach()
        super.onDestroy()
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Singleton
class PlaybackController
@Inject
constructor(@ApplicationContext private val context: Context, private val library: Library) :
    Player.Listener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var timer: Job? = null
    private var opening: Job? = null
    private var redraw: Job? = null
    private var renderer: StereoRenderer? = null
    var direct by mutableStateOf(false)
        private set

    var onReplacement: ((ExoPlayer) -> Unit)? = null
    var player by mutableStateOf<ExoPlayer?>(null)
        private set

    var video by mutableStateOf<Video?>(null)
        private set

    var settings by mutableStateOf(StereoSettings())
        private set

    var detection by mutableStateOf(Detection(StereoLayout.MONO))
        private set

    var hdr by mutableStateOf(false)
        private set

    var remember by mutableStateOf(true)
        private set

    var error by mutableStateOf<String?>(null)
    var tracks by mutableStateOf(Tracks.EMPTY)
        private set

    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var position by mutableLongStateOf(0)
    var duration by mutableLongStateOf(0)
    private var subtitles = emptyList<MediaItem.SubtitleConfiguration>()
    val effective
        get() =
            settings
                .normalized()
                .copy(
                    layout =
                        if (settings.layout == StereoLayout.AUTO) detection.layout
                        else settings.layout,
                    mode = if (hdr || direct) ViewingMode.ORIGINAL else settings.mode,
                )

    private fun create() =
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setSeekBackIncrementMs(10000)
            .setSeekForwardIncrementMs(10000)
            .build()
            .apply {
                setAudioAttributes(AudioAttributes.DEFAULT, true)
                setHandleAudioBecomingNoisy(true)
                addListener(this@PlaybackController)
            }

    fun attach(): ExoPlayer {
        val engine = create()
        direct = false
        player = engine
        timer =
            scope.launch {
                var ticks = 0
                while (isActive) {
                    delay(250)
                    player?.let {
                        if (
                            video != null &&
                                it.playerError == null &&
                                it.playbackState != Player.STATE_IDLE
                        ) {
                            position = it.currentPosition
                            duration = it.duration.coerceAtLeast(0)
                            if (++ticks % 20 == 0 && it.isPlaying) checkpoint()
                        }
                    }
                }
            }
        return engine
    }

    fun detach() {
        close()
        timer?.cancel()
        onReplacement = null
        player?.release()
        player = null
    }

    fun checkpoint() {
        val v = video ?: return
        val engine = player ?: return
        if (engine.playerError != null || engine.playbackState == Player.STATE_IDLE) return
        val at = if (engine.playbackState == Player.STATE_ENDED) 0 else engine.currentPosition
        val length = engine.duration.coerceAtLeast(duration)
        scope.launch { library.dao.progress(v.uri, at, length, System.currentTimeMillis()) }
    }

    fun close() {
        opening?.cancel()
        redraw?.cancel()
        checkpoint()
        video = null
        player?.pause()
        player?.stop()
        player?.clearMediaItems()
        error = null
        renderer = null
        tracks = Tracks.EMPTY
    }

    fun open(uri: Uri) {
        close()
        opening =
            scope.launch {
                try {
                    val v = library.resolve(uri)
                    val defaults = StereoSettings(glasses = library.glasses.first()).normalized()
                    settings = v.stereo ?: defaults
                    remember = true
                    detection = detect(v.name)
                    hdr = false
                    video = v
                    position = v.position
                    duration = v.duration
                    subtitles = emptyList()
                    prepare(false, true)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = "Cannot read this video. Reconnect storage or open it again."
                }
            }
    }

    fun prepare(original: Boolean = false, autoplay: Boolean = true) {
        val v = video ?: return
        error = null
        if (direct != original) {
            val old = player
            val fresh = create()
            onReplacement?.invoke(fresh)
            old?.removeListener(this)
            old?.release()
            player = fresh
            direct = original
        }
        val engine = player ?: return
        renderer = null
        if (subtitles.isEmpty()) {
            engine.trackSelectionParameters =
                engine.trackSelectionParameters
                    .buildUpon()
                    .clearOverrides()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .build()
        }
        engine.setMediaItem(
            MediaItem.Builder()
                .setUri(v.uri)
                .setMediaId(v.uri)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(v.name).build())
                .setSubtitleConfigurations(subtitles)
                .build(),
            position,
        )
        if (!direct) render(force = true)
        engine.prepare()
        engine.playWhenReady = autoplay
    }

    fun subtitle(uri: Uri, name: String) {
        val mime =
            when (name.substringAfterLast('.').lowercase()) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass",
                "ssa" -> MimeTypes.TEXT_SSA
                "srt" -> MimeTypes.APPLICATION_SUBRIP
                else -> {
                    error = "Choose an SRT, VTT, SSA or ASS file."
                    return
                }
            }
        subtitles =
            listOf(
                MediaItem.SubtitleConfiguration.Builder(uri)
                    .setMimeType(mime)
                    .setLabel(name)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
            )
        player?.let {
            it.trackSelectionParameters =
                it.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .build()
        }
        prepare(direct, player?.playWhenReady == true)
    }

    fun adjust(value: StereoSettings, persist: Boolean = remember) {
        settings = value.normalized()
        remember = persist
        render()
        val id = video?.uri ?: return
        val saved = settings.takeIf { persist }
        scope.launch { library.dao.remember(id, saved) }
        redraw?.cancel()
        if (!playing && !direct)
            redraw =
                scope.launch {
                    delay(100)
                    if (video?.uri == id && !playing) player?.let { it.seekTo(it.currentPosition) }
                }
    }

    private fun render(force: Boolean = false) {
        if (direct) return
        val s = effective
        val next =
            if (!s.enabled) null
            else renderer?.takeIf { it.settings.layout == s.layout } ?: StereoRenderer(s.layout)
        next?.settings = s
        if (force || renderer !== next) {
            renderer = next
            player?.setVideoEffects(listOfNotNull(next))
        }
    }

    override fun onTracksChanged(tracks: Tracks) {
        this.tracks = tracks
        val v = video ?: return
        val group =
            tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected } ?: return
        val f = group.getTrackFormat((0 until group.length).first { group.isTrackSelected(it) })
        hdr = ColorInfo.isTransferHdr(f.colorInfo)
        val metadata =
            when (f.stereoMode) {
                C.STEREO_MODE_LEFT_RIGHT -> StereoLayout.HSBS
                C.STEREO_MODE_TOP_BOTTOM -> StereoLayout.HOU
                C.STEREO_MODE_MONO,
                C.STEREO_MODE_STEREO_MESH -> StereoLayout.MONO
                else -> null
            }
        detection = detect(v.name, metadata, f.width, f.height)
        render()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        playing = isPlaying
        if (!playing) checkpoint()
    }

    override fun onPlaybackStateChanged(state: Int) {
        buffering = state == Player.STATE_BUFFERING
        if (state == Player.STATE_ENDED) checkpoint()
    }

    override fun onPlayerError(e: PlaybackException) {
        error =
            when (e.errorCode) {
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                    "File unavailable. Reconnect the drive or reopen the file to restore access."
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                    "This device cannot decode the video format."
                else ->
                    "Playback stopped · " +
                        e.errorCodeName.removePrefix("ERROR_CODE_").replace('_', ' ')
            }
    }

    fun toggle() {
        player?.let {
            if (it.playbackState == Player.STATE_ENDED) it.seekTo(0)
            if (it.playWhenReady && it.playbackState != Player.STATE_ENDED) it.pause()
            else it.play()
        }
    }
}
