package com.enoky.threedplayer

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

fun timestamp(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    else "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun Home(
    model: MainModel,
    videos: List<Video>,
    file: () -> Unit,
    tree: () -> Unit,
    scan: () -> Unit,
    open: (Uri) -> Unit,
) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var search by rememberSaveable { mutableStateOf("") }
    var folder by rememberSaveable { mutableStateOf("") }
    var byName by rememberSaveable { mutableStateOf(false) }
    var favorites by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    LaunchedEffect(page, folder, search, favorites, byName) { grid.scrollToItem(0) }
    val labels = listOf("Home", "Library", "Settings")
    val icons = listOf(Icons.Default.Home, Icons.AutoMirrored.Filled.List, Icons.Default.Settings)
    val folders =
        remember(videos) { videos.map { it.folder }.filter { it.isNotEmpty() }.distinct().sorted() }
    val visible =
        remember(videos, page, folder, search, byName, favorites) {
            if (page == 0) videos.filter { it.watched > 0 }.take(12)
            else
                videos
                    .filter {
                        it.name.contains(search, true) &&
                            (folder.isEmpty() || it.folder == folder) &&
                            (!favorites || it.favorite)
                    }
                    .let { if (byName) it.sortedBy { v -> v.name.lowercase() } else it }
        }
    BoxWithConstraints(Modifier.safeDrawingPadding().fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        Row {
            if (wide)
                NavigationRail(containerColor = Ink) {
                    labels.forEachIndexed { i, label ->
                        NavigationRailItem(
                            page == i,
                            { page = i },
                            { Icon(icons[i], null) },
                            label = { Text(label) },
                        )
                    }
                }
            if (wide && page == 1 && folders.isNotEmpty())
                Column(
                    Modifier.width(175.dp).verticalScroll(rememberScrollState()).padding(12.dp)
                ) {
                    Text("Folders", style = MaterialTheme.typography.titleLarge)
                    (listOf("") + folders).forEach { f ->
                        FilterChip(
                            f == folder,
                            { folder = f },
                            { Text(f.ifEmpty { "All videos" }) },
                        )
                    }
                }
            Column {
                LazyVerticalGrid(
                    GridCells.Adaptive(155.dp),
                    Modifier.weight(1f).fillMaxWidth(),
                    state = grid,
                    contentPadding = PaddingValues(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val full: LazyGridItemSpanScope.() -> GridItemSpan = {
                        GridItemSpan(maxLineSpan)
                    }
                    item(span = full) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                androidx.compose.ui.res.painterResource(R.drawable.glasses),
                                null,
                                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (page == 0) "3D Player" else labels[page],
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.weight(1f))
                            if (page == 1)
                                IconButton(onClick = file) { Icon(Icons.Default.Add, "Open video") }
                        }
                    }
                    if (page == 0)
                        item(span = full) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFF213C4A), Panel, Color(0xFF352338))
                                        )
                                    )
                                    .padding(22.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    "STEREOSCOPIC VIDEO",
                                    color = Aqua,
                                    fontSize = 11.sp,
                                    letterSpacing = 2.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    "Watch in 3D",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    "Open a side-by-side or top/bottom movie, then select your glasses.",
                                    color = Muted,
                                )
                                Button(onClick = file) {
                                    Icon(Icons.Default.PlayArrow, null)
                                    Text("  Open video")
                                }
                            }
                        }
                    if (page != 2)
                        item(span = full) {
                            Column {
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            page = 1
                                            tree()
                                        }
                                    ) {
                                        Text("Add folder / USB")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            page = 1
                                            scan()
                                        }
                                    ) {
                                        Text("Scan device")
                                    }
                                }
                                if (model.scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                                if (page == 0)
                                    Text(
                                        "Recently watched",
                                        Modifier.padding(top = 18.dp),
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                else {
                                    OutlinedTextField(
                                        search,
                                        { search = it },
                                        Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        leadingIcon = { Icon(Icons.Default.Search, null) },
                                        placeholder = { Text("Search videos") },
                                    )
                                    Row(
                                        Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        FilterChip(
                                            favorites,
                                            { favorites = !favorites },
                                            { Text("Favorites") },
                                        )
                                        FilterChip(byName, { byName = !byName }, { Text("A–Z") })
                                        if (!wide)
                                            folders.forEach { f ->
                                                FilterChip(
                                                    folder == f,
                                                    { folder = if (folder == f) "" else f },
                                                    { Text(f) },
                                                )
                                            }
                                    }
                                }
                            }
                        }
                    if (page == 2)
                        item(span = full) {
                            val glasses by model.library.glasses.collectAsState(GlassesType.RED)
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text("Default glasses", style = MaterialTheme.typography.titleLarge)
                                Glasses(glasses) { scope.launch { model.library.setGlasses(it) } }
                                Calibration(glasses)
                                HorizontalDivider()
                                Text("Privacy", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "Your library, playback progress and settings stay on this device.",
                                    color = Muted,
                                )
                                OutlinedButton(onClick = { confirm = true }) {
                                    Text("Clear history")
                                }
                                Text("3D Player  •  0.1.0", color = Muted)
                            }
                        }
                    else {
                        if (visible.isEmpty())
                            item(span = full) {
                                Text(
                                    if (page == 0) "Videos you play will appear here."
                                    else "No matching videos.",
                                    color = Muted,
                                )
                            }
                        items(visible, key = { it.uri }) { v ->
                            Column(
                                Modifier.clip(RoundedCornerShape(14.dp))
                                    .background(Panel)
                                    .clickable { open(v.uri.toUri()) }
                            ) {
                                Box(
                                    Modifier.fillMaxWidth()
                                        .aspectRatio(16 / 9f)
                                        .background(Color.Black)
                                ) {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        null,
                                        Modifier.align(Alignment.Center),
                                        tint = Muted,
                                    )
                                    AsyncImage(
                                        v.uri.toUri(),
                                        null,
                                        Modifier.matchParentSize(),
                                        contentScale = ContentScale.Crop,
                                    )
                                    if (v.position > 0)
                                        Text(
                                            timestamp(v.position),
                                            Modifier.align(Alignment.BottomStart)
                                                .background(Color.Black.copy(.72f))
                                                .padding(4.dp),
                                            fontSize = 12.sp,
                                        )
                                    if (v.duration > 0)
                                        LinearProgressIndicator(
                                            progress = {
                                                (v.position.toFloat() / v.duration).coerceIn(0f, 1f)
                                            },
                                            modifier =
                                                Modifier.fillMaxWidth()
                                                    .align(Alignment.BottomCenter),
                                        )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        v.name,
                                        Modifier.weight(1f).padding(10.dp),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 14.sp,
                                    )
                                    IconButton(
                                        onClick = {
                                            scope.launch { model.library.dao.toggle(v.uri) }
                                        }
                                    ) {
                                        Icon(
                                            if (v.favorite) Icons.Default.Favorite
                                            else Icons.Default.FavoriteBorder,
                                            if (v.favorite) "Unfavorite" else "Favorite",
                                            tint = if (v.favorite) Coral else Muted,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (!wide)
                    NavigationBar(windowInsets = WindowInsets(0)) {
                        labels.forEachIndexed { i, label ->
                            NavigationBarItem(
                                page == i,
                                { page = i },
                                { Icon(icons[i], null) },
                                label = { Text(label) },
                            )
                        }
                    }
            }
        }
    }
    if (confirm)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Clear playback history?") },
            text = { Text("This resets resume positions. Files and favorites are kept.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch { model.library.dao.clearHistory() }
                        confirm = false
                    }
                ) {
                    Text("Clear")
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
}
