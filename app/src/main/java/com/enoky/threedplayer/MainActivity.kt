package com.enoky.threedplayer

import android.app.Application
import android.app.PictureInPictureParams
import android.content.*
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.video.VideoFrameDecoder
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@HiltAndroidApp
class PlayerApp : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: Context) =
        ImageLoader.Builder(context).components { add(VideoFrameDecoder.Factory()) }.build()
}

@HiltViewModel
class MainModel
@Inject
constructor(val library: Library, val playback: PlaybackController, private val app: Application) :
    ViewModel() {
    var scanning by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    val videos =
        library.dao.all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun scan(tree: Uri?) {
        if (scanning) return
        viewModelScope.launch {
            scanning = true
            try {
                val count = library.scan(tree)
                message =
                    if (count == 0) "No videos found. Check folder access."
                    else "Found $count videos"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Cannot scan storage. Check access and reconnect the drive."
            } finally {
                scanning = false
            }
        }
    }

    fun addSubtitle(uri: Uri) =
        viewModelScope.launch {
            try {
                val name =
                    withContext(Dispatchers.IO) {
                        androidx.documentfile.provider.DocumentFile.fromSingleUri(app, uri)?.name
                    }
                playback.subtitle(uri, name ?: uri.lastPathSegment.orEmpty())
            } catch (_: Exception) {
                message = "Could not open subtitles"
            }
        }
}

val Aqua = Color(0xFF62E7E3)
val Coral = Color(0xFFFF6479)
val Ink = Color(0xFF0D1119)
val Panel = Color(0xFF191F2B)
val Muted = Color(0xFFAEB9CB)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model: MainModel by viewModels()
    private val playback
        get() = model.playback

    private lateinit var connection: ListenableFuture<MediaController>
    private var pip by mutableStateOf(false)
    private var pending: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pending =
            if (savedInstanceState == null) intent.data
            else savedInstanceState.getString("video")?.let(Uri::parse)
        connection =
            MediaController.Builder(
                    this,
                    SessionToken(this, ComponentName(this, PlaybackService::class.java)),
                )
                .buildAsync()
        connection.addListener(
            {
                if (!isDestroyed) {
                    try {
                        connection.get()
                        if (playback.video == null || savedInstanceState == null)
                            pending?.let(::open)
                        pending = null
                    } catch (_: Exception) {
                        playback.error = "Playback service unavailable. Reopen the app."
                    }
                }
            },
            androidx.core.content.ContextCompat.getMainExecutor(this),
        )
        setContent {
            MaterialTheme(
                colorScheme =
                    darkColorScheme(
                        primary = Aqua,
                        onPrimary = Ink,
                        secondary = Coral,
                        background = Ink,
                        surface = Panel,
                        onSurface = Color.White,
                        onBackground = Color.White,
                        onSurfaceVariant = Muted,
                        secondaryContainer = Color(0xFF24444E),
                    )
            ) {
                Content()
            }
        }
    }

    private fun open(uri: Uri) {
        if (uri.scheme !in setOf("content", "file")) {
            model.message = "Select a local file"
            return
        }
        if (playback.player == null) {
            pending = uri
            return
        }
        if (uri.scheme == "content") model.library.grant(uri)
        playback.open(uri)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.let(::open)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("video", playback.video?.uri)
        super.onSaveInstanceState(outState)
    }

    override fun onStop() {
        if (!isChangingConfigurations && !isInPictureInPictureMode) playback.player?.pause()
        playback.checkpoint()
        super.onStop()
    }

    override fun onDestroy() {
        MediaController.releaseFuture(connection)
        super.onDestroy()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip = isInPictureInPictureMode
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (playback.video != null)
            when (keyCode) {
                KeyEvent.KEYCODE_SPACE -> {
                    playback.toggle()
                    return true
                }
                KeyEvent.KEYCODE_J -> {
                    playback.player?.seekBack()
                    return true
                }
                KeyEvent.KEYCODE_L -> {
                    playback.player?.seekForward()
                    return true
                }
            }
        return super.onKeyDown(keyCode, event)
    }

    @Composable
    private fun Content() {
        val file = rememberLauncherForActivityResult(OpenDocument()) { it?.let(::open) }
        val tree =
            rememberLauncherForActivityResult(OpenDocumentTree()) {
                if (it != null) {
                    model.library.grant(it)
                    model.scan(it)
                }
            }
        val subtitle =
            rememberLauncherForActivityResult(OpenDocument()) {
                if (it != null) {
                    model.library.grant(it)
                    model.addSubtitle(it)
                }
            }
        val permission =
            rememberLauncherForActivityResult(RequestMultiplePermissions()) {
                if (it.values.any { granted -> granted }) model.scan(null)
                else model.message = "Access declined. You can still open files and folders."
            }
        val watching = playback.video != null
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        LaunchedEffect(watching, pip) {
            bars.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (watching) bars.hide(WindowInsetsCompat.Type.systemBars())
            else bars.show(WindowInsetsCompat.Type.systemBars())
        }
        val openFile = {
            file.launch(arrayOf("video/*", "application/x-matroska", "application/octet-stream"))
        }
        LaunchedEffect(model.message) {
            model.message?.let {
                Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show()
                model.message = null
            }
        }
        Surface(Modifier.fillMaxSize(), color = Ink) {
            if (watching)
                Watch(
                    playback,
                    pip,
                    { subtitle.launch(arrayOf("*/*")) },
                    {
                        if (
                            !packageManager.hasSystemFeature(
                                "android.software.picture_in_picture"
                            ) ||
                                !runCatching {
                                        enterPictureInPictureMode(
                                            PictureInPictureParams.Builder().build()
                                        )
                                    }
                                    .getOrDefault(false)
                        )
                            model.message = "Picture-in-picture unavailable"
                    },
                )
            else {
                val videos by model.videos.collectAsStateWithLifecycle()
                Home(
                    model,
                    videos,
                    openFile,
                    { tree.launch(null) },
                    {
                        val sdk = android.os.Build.VERSION.SDK_INT
                        permission.launch(
                            when {
                                sdk >= 34 ->
                                    arrayOf(
                                        "android.permission.READ_MEDIA_VIDEO",
                                        "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
                                    )
                                sdk >= 33 -> arrayOf("android.permission.READ_MEDIA_VIDEO")
                                else -> arrayOf("android.permission.READ_EXTERNAL_STORAGE")
                            }
                        )
                    },
                    ::open,
                )
            }
            playback.error?.let { reason ->
                AlertDialog(
                    onDismissRequest = { playback.error = null },
                    title = { Text("Playback issue") },
                    text = { Text(reason) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                playback.close()
                                openFile()
                            }
                        ) {
                            Text("Open file")
                        }
                    },
                    dismissButton = {
                        if (watching)
                            TextButton(onClick = { playback.prepare(true) }) {
                                Text("Try original")
                            }
                    },
                )
            }
        }
    }
}
