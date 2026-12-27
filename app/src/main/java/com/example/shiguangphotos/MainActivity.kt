package com.example.shiguangphotos

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID
import kotlin.math.sqrt

private val AccentBlue = Color(0xFF0A84FF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App() }
    }
}

private fun mediaPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33)
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

@Composable
private fun App() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var themeMode by remember { mutableStateOf(store.themeMode) }
    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val scheme = if (dark) darkColorScheme(primary = AccentBlue)
    else lightColorScheme(primary = AccentBlue)
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            GalleryRoot(store, themeMode) { mode -> themeMode = mode; store.themeMode = mode }
        }
    }
}

private enum class Tab(val label: String) { Library("图库"), Albums("相簿"), Search("搜索") }

@Composable
private fun GalleryRoot(store: Store, themeMode: String, onThemeMode: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var granted by remember {
        mutableStateOf(mediaPermissions().any {
            ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
        })
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result -> granted = result.values.any { it } }

    if (!granted) {
        PermissionScreen(
            onRequest = { permLauncher.launch(mediaPermissions()) },
            onOpenSettings = {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + ctx.packageName)))
            }
        )
        return
    }

    var allItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var trashedItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var favorites by remember { mutableStateOf(store.favorites()) }
    var hidden by remember { mutableStateOf(store.hidden()) }
    var customAlbums by remember { mutableStateOf(store.customAlbums()) }
    var tab by remember { mutableStateOf(Tab.Library) }
    var viewerItems by remember { mutableStateOf<List<MediaItem>?>(null) }
    var viewerIndex by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            loading = true
            val (items, trashed) = withContext(Dispatchers.IO) {
                MediaRepo.queryAll(ctx) to MediaRepo.queryAll(ctx, trashed = true)
            }
            allItems = items; trashedItems = trashed; loading = false
        }
    }
    LaunchedEffect(Unit) { reload() }

    val visibleItems = remember(allItems, hidden) { allItems.filter { it.id !in hidden } }

    fun openViewer(items: List<MediaItem>, index: Int) {
        viewerItems = items; viewerIndex = index
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when {
                    loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    tab == Tab.Library -> LibraryScreen(
                        items = visibleItems, favorites = favorites, store = store,
                        customAlbums = customAlbums,
                        onAlbumsChanged = { customAlbums = store.customAlbums() },
                        onOpen = { items, i -> openViewer(items, i) },
                        onSettings = { showSettings = true },
                        onChanged = { reload() }
                    )
                    tab == Tab.Albums -> AlbumsScreen(
                        allItems = allItems, visibleItems = visibleItems,
                        trashedItems = trashedItems, favorites = favorites, hidden = hidden,
                        customAlbums = customAlbums, store = store,
                        onAlbumsChanged = { customAlbums = store.customAlbums() },
                        onOpen = { items, i -> openViewer(items, i) },
                        onChanged = { reload() },
                        onSettings = { showSettings = true }
                    )
                    else -> SearchScreen(
                        items = visibleItems, favorites = favorites, store = store,
                        onOpen = { items, i -> openViewer(items, i) },
                        onSettings = { showSettings = true }
                    )
                }
            }
            NavigationBar {
                NavigationBarItem(
                    selected = tab == Tab.Library, onClick = { tab = Tab.Library },
                    icon = { Icon(Icons.Default.PhotoLibrary, null) }, label = { Text("图库") })
                NavigationBarItem(
                    selected = tab == Tab.Albums, onClick = { tab = Tab.Albums },
                    icon = { Icon(Icons.Default.Collections, null) }, label = { Text("相簿") })
                NavigationBarItem(
                    selected = tab == Tab.Search, onClick = { tab = Tab.Search },
                    icon = { Icon(Icons.Default.Search, null) }, label = { Text("搜索") })
            }
        }

        viewerItems?.let { items ->
            Viewer(
                items = items, startIndex = viewerIndex,
                favorites = favorites, hidden = hidden,
                onToggleFavorite = { item ->
                    val fav = item.id !in favorites
                    store.setFavorite(item.id, fav); favorites = store.favorites()
                },
                onToggleHidden = { item ->
                    val hide = item.id !in hidden
                    store.setHidden(item.id, hide); hidden = store.hidden()
                    Toast.makeText(ctx, if (hide) "已隐藏" else "已取消隐藏", Toast.LENGTH_SHORT).show()
                },
                onDeleted = { reload() },
                onClose = { viewerItems = null }
            )
        }

        if (showSettings) {
            SettingsDialog(themeMode, onThemeMode) { showSettings = false }
        }
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit, onOpenSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.PhotoLibrary, null, modifier = Modifier.size(72.dp), tint = AccentBlue)
        Spacer(Modifier.height(20.dp))
        Text("时光相册需要访问你的照片和视频", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text("所有内容只在本机读取和显示，不联网、不上传。",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRequest) { Text("允许访问照片和视频") }
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = onOpenSettings) { Text("去系统设置开启") }
    }
}

@Composable
private fun SettingsDialog(themeMode: String, onThemeMode: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置") },
        text = {
            Column {
                Text("外观", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色")
                        .forEach { (mode, label) ->
                            FilterChip(selected = themeMode == mode,
                                onClick = { onThemeMode(mode) }, label = { Text(label) })
                        }
                }
                Spacer(Modifier.height(18.dp))
                Text("关于", fontWeight = FontWeight.SemiBold)
                Text("时光相册 v0.1.0\n本地相册，不联网、不收集数据。开源（MIT）。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } }
    )
}

@Composable
private fun Thumb(item: MediaItem, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var bmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.id) {
        bmp = withContext(Dispatchers.IO) { MediaRepo.thumbnail(ctx, item) }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        bmp?.let {
            Image(it.asImageBitmap(), item.name, Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaGrid(
    items: List<MediaItem>,
    favorites: Set<Long>,
    columns: Int,
    grouped: Boolean,
    selected: Set<Long>,
    selectionMode: Boolean,
    onTap: (Int) -> Unit,
    onLongPress: (MediaItem) -> Unit,
    footer: String? = null,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState =
        rememberLazyGridState()
) {
    val sections = remember(items, grouped) {
        if (grouped) Logic.groupByDay(items, LocalDate.now())
        else listOf("" to items)
    }
    var flatIndex = 0
    val indexById = remember(items) { items.withIndex().associate { it.value.id to it.index } }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = gridState,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        sections.forEach { (label, sectionItems) ->
            if (label.isNotEmpty()) {
                stickyHeader(key = "h_$label") {
                    Text(
                        label, fontWeight = FontWeight.Bold, fontSize = 17.sp,
                        modifier = Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
            items(sectionItems, key = { it.id }) { item ->
                val idx = indexById[item.id] ?: flatIndex
                Box(
                    Modifier.aspectRatio(1f)
                        .combinedClickable(
                            onClick = { onTap(idx) },
                            onLongClick = { onLongPress(item) }
                        )
                ) {
                    Thumb(item, Modifier.fillMaxSize())
                    if (item.isVideo) {
                        Row(
                            Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.PlayArrow, null, tint = Color.White,
                                modifier = Modifier.size(12.dp))
                            Text(Logic.formatDuration(item.durationMs), color = Color.White,
                                fontSize = 10.sp)
                        }
                    }
                    if (item.isMotionPhoto) {
                        Icon(Icons.Default.MotionPhotosOn, null, tint = Color.White,
                            modifier = Modifier.align(Alignment.TopStart).padding(4.dp).size(16.dp))
                    }
                    if (item.id in favorites && !selectionMode) {
                        Icon(Icons.Default.Favorite, null, tint = Color(0xFFFF3B5C),
                            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(15.dp))
                    }
                    if (selectionMode) {
                        val isSel = item.id in selected
                        Box(
                            Modifier.align(Alignment.BottomEnd).padding(5.dp).size(24.dp)
                                .clip(CircleShape)
                                .background(if (isSel) AccentBlue else Color.Black.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSel) Icon(Icons.Default.Check, null, tint = Color.White,
                                modifier = Modifier.size(16.dp))
                        }
                        if (isSel) Box(Modifier.fillMaxSize()
                            .background(AccentBlue.copy(alpha = 0.18f)))
                    }
                }
            }
        }
        if (footer != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(footer, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

/** Two-finger pinch that only consumes events when two pointers are down. */
private fun Modifier.pinchDensity(onPinch: (Float) -> Unit): Modifier =
    this.pointerInput(Unit) {
        awaitPointerEventScope {
            var lastDistance = 0f
            while (true) {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2) {
                    val a = pressed[0].position; val b = pressed[1].position
                    val dx = a.x - b.x; val dy = a.y - b.y
                    val distance = sqrt(dx * dx + dy * dy)
                    if (lastDistance > 0f && distance > 0f) {
                        onPinch(distance / lastDistance)
                    }
                    lastDistance = distance
                    pressed.forEach { it.consume() }
                } else {
                    lastDistance = 0f
                }
            }
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryScreen(
    items: List<MediaItem>,
    favorites: Set<Long>,
    store: Store,
    customAlbums: List<CustomAlbum>,
    onAlbumsChanged: () -> Unit,
    onOpen: (List<MediaItem>, Int) -> Unit,
    onSettings: () -> Unit,
    onChanged: () -> Unit
) {
    val ctx = LocalContext.current
    var columns by remember { mutableIntStateOf(3) }
    var pinchAccum by remember { mutableFloatStateOf(1f) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val selectionMode = selected.isNotEmpty()
    var showAlbumPicker by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val yearMonths = remember(items) { Logic.yearMonths(items).take(24) }

    val trashLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) { selected = emptySet(); onChanged() }
    }

    fun deleteSelected() {
        val uris = items.filter { it.id in selected }.map { Uri.parse(it.uri) }
        if (uris.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 30) {
            val request = MediaStore.createTrashRequest(ctx.contentResolver, uris, true)
            trashLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
        } else {
            uris.forEach { runCatching { ctx.contentResolver.delete(it, null, null) } }
            selected = emptySet(); onChanged()
        }
    }

    fun shareSelected() {
        val uris = items.filter { it.id in selected }.map { Uri.parse(it.uri) }
        if (uris.isEmpty()) return
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(intent, "分享"))
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (selectionMode) "已选 ${selected.size} 项" else "图库",
                fontSize = 30.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            if (selectionMode) {
                TextButton(onClick = { selected = emptySet() }) { Text("取消") }
            } else {
                IconButton(onClick = {
                    columns = when (columns) { 3 -> 5; 5 -> 7; else -> 3 }
                }) { Icon(Icons.Default.GridView, "网格密度") }
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "设置") }
            }
        }
        if (!selectionMode && yearMonths.size > 1) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                yearMonths.take(6).forEach { (label, monthStart) ->
                    AssistChip(onClick = {
                        val target = items.indexOfFirst {
                            it.date.withDayOfMonth(1) == monthStart
                        }
                        if (target >= 0) scope.launch {
                            // Approximate: headers add rows; scroll near the item.
                            gridState.animateScrollToItem(target)
                        }
                    }, label = { Text(label, fontSize = 12.sp) })
                }
            }
        }
        Box(Modifier.weight(1f).pinchDensity { factor ->
            pinchAccum *= factor
            if (pinchAccum > 1.35f) {
                columns = when (columns) { 7 -> 5; 5 -> 3; else -> 3 }; pinchAccum = 1f
            } else if (pinchAccum < 0.74f) {
                columns = when (columns) { 3 -> 5; 5 -> 7; else -> 7 }; pinchAccum = 1f
            }
        }) {
            if (items.isEmpty()) {
                EmptyHint("还没有照片", "用相机拍一张，或把图片放进相册文件夹后回来看看。")
            } else {
                MediaGrid(
                    items = items, favorites = favorites, columns = columns,
                    grouped = true, selected = selected, selectionMode = selectionMode,
                    gridState = gridState,
                    onTap = { idx ->
                        if (selectionMode) {
                            val id = items[idx].id
                            selected = if (id in selected) selected - id else selected + id
                        } else onOpen(items, idx)
                    },
                    onLongPress = { item -> selected = selected + item.id },
                    footer = "共 ${items.count { !it.isVideo }} 张照片，" +
                        "${items.count { it.isVideo }} 个视频"
                )
            }
        }
        if (selectionMode) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = { shareSelected() }) {
                    Icon(Icons.Default.Share, null); Spacer(Modifier.width(4.dp)); Text("分享")
                }
                TextButton(onClick = {
                    selected.forEach { store.setFavorite(it, true) }
                    Toast.makeText(ctx, "已加入收藏", Toast.LENGTH_SHORT).show()
                    selected = emptySet(); onChanged()
                }) {
                    Icon(Icons.Default.Favorite, null); Spacer(Modifier.width(4.dp)); Text("收藏")
                }
                TextButton(onClick = { showAlbumPicker = true }) {
                    Icon(Icons.Default.Collections, null); Spacer(Modifier.width(4.dp)); Text("加入相簿")
                }
                TextButton(onClick = { deleteSelected() }) {
                    Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(4.dp))
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (showAlbumPicker) {
        AlbumPickerDialog(
            albums = customAlbums, store = store,
            onDismiss = { showAlbumPicker = false },
            onPicked = { album ->
                val albums = store.customAlbums()
                albums.firstOrNull { it.id == album.id }?.itemIds?.addAll(selected)
                store.saveCustomAlbums(albums)
                showAlbumPicker = false; selected = emptySet(); onAlbumsChanged()
                Toast.makeText(ctx, "已加入「${album.name}」", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun EmptyHint(title: String, body: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AlbumPickerDialog(
    albums: List<CustomAlbum>, store: Store,
    onDismiss: () -> Unit, onPicked: (CustomAlbum) -> Unit
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("加入相簿") },
        text = {
            Column {
                if (albums.isEmpty()) Text("还没有自建相簿，先新建一个。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                albums.forEach { album ->
                    Row(
                        Modifier.fillMaxWidth()
                            .combinedClickableRow { onPicked(album) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Collections, null, tint = AccentBlue)
                        Spacer(Modifier.width(10.dp))
                        Text(album.name, Modifier.weight(1f))
                        Text("${album.itemIds.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newName, { newName = it },
                        label = { Text("新建相簿") }, singleLine = true,
                        modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        if (newName.isNotBlank()) {
                            val album = CustomAlbum(UUID.randomUUID().toString(),
                                newName.trim(), mutableSetOf())
                            val albumsNow = store.customAlbums(); albumsNow.add(album)
                            store.saveCustomAlbums(albumsNow)
                            onPicked(album)
                        }
                    }) { Text("新建") }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

private fun Modifier.combinedClickableRow(onClick: () -> Unit): Modifier =
    this.then(Modifier.pointerInput(onClick) {
        androidx.compose.foundation.gestures.detectTapGestures(onTap = { onClick() })
    })

private data class AlbumEntry(
    val title: String, val items: List<MediaItem>,
    val custom: CustomAlbum? = null, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null
)

@Composable
private fun AlbumsScreen(
    allItems: List<MediaItem>,
    visibleItems: List<MediaItem>,
    trashedItems: List<MediaItem>,
    favorites: Set<Long>,
    hidden: Set<Long>,
    customAlbums: List<CustomAlbum>,
    store: Store,
    onAlbumsChanged: () -> Unit,
    onOpen: (List<MediaItem>, Int) -> Unit,
    onChanged: () -> Unit,
    onSettings: () -> Unit
) {
    var opened by remember { mutableStateOf<AlbumEntry?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<CustomAlbum?>(null) }
    var deleteTarget by remember { mutableStateOf<CustomAlbum?>(null) }

    val today = LocalDate.now()
    val smart = listOf(
        AlbumEntry("收藏", visibleItems.filter { it.id in favorites }, icon = Icons.Default.Favorite),
        AlbumEntry("最近项目", visibleItems.filter {
            !it.date.isBefore(today.minusDays(30))
        }, icon = Icons.Default.Schedule),
        AlbumEntry("视频", visibleItems.filter { it.isVideo }, icon = Icons.Default.Videocam),
        AlbumEntry("自拍", visibleItems.filter { it.isSelfie }, icon = Icons.Default.Face),
        AlbumEntry("截图", visibleItems.filter { it.isScreenshot },
            icon = Icons.Default.Screenshot),
        AlbumEntry("已隐藏", allItems.filter { it.id in hidden },
            icon = Icons.Default.VisibilityOff),
        AlbumEntry("最近删除", trashedItems, icon = Icons.Default.Delete)
    )
    val buckets = visibleItems.groupBy { it.bucket }.entries
        .sortedByDescending { it.value.size }
        .map { AlbumEntry(it.key, it.value) }
    val customs = customAlbums.map { album ->
        AlbumEntry(album.name, allItems.filter { it.id in album.itemIds }, custom = album)
    }

    val current = opened
    if (current != null) {
        // Refresh contents from latest data when possible.
        val freshItems = when {
            current.custom != null ->
                allItems.filter { it.id in (customAlbums.firstOrNull {
                    it.id == current.custom.id }?.itemIds ?: emptySet()) }
            current.title == "最近删除" -> trashedItems
            current.title == "已隐藏" -> allItems.filter { it.id in hidden }
            else -> current.items.filter { item -> visibleItems.any { it.id == item.id } }
        }
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { opened = null }) {
                    Icon(Icons.Default.ArrowBack, "返回")
                }
                Text(current.title, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${freshItems.size} 项", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (freshItems.isEmpty()) {
                EmptyHint("这个相簿是空的", "在图库长按选择照片，可以加入自建相簿。")
            } else {
                MediaGrid(
                    items = freshItems, favorites = favorites, columns = 3,
                    grouped = false, selected = emptySet(), selectionMode = false,
                    onTap = { idx -> onOpen(freshItems, idx) },
                    onLongPress = {}
                )
            }
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("相簿", fontSize = 30.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f))
                IconButton(onClick = { showCreate = true }) {
                    Icon(Icons.Default.Add, "新建相簿")
                }
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "设置") }
            }
        }
        item { SectionTitle("智能相簿") }
        items(smart.chunked(2)) { row ->
            AlbumRow(row) { opened = it }
        }
        if (customs.isNotEmpty()) {
            item { SectionTitle("我的相簿") }
            items(customs.chunked(2)) { row ->
                AlbumRow(row, onClick = { opened = it },
                    onLongPress = { entry -> entry.custom?.let { renameTarget = it } })
            }
        }
        if (buckets.isNotEmpty()) {
            item { SectionTitle("设备相册") }
            items(buckets.chunked(2)) { row ->
                AlbumRow(row) { opened = it }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showCreate) {
        NameDialog("新建相簿", "", onDismiss = { showCreate = false }) { name ->
            val albums = store.customAlbums()
            albums.add(CustomAlbum(UUID.randomUUID().toString(), name, mutableSetOf()))
            store.saveCustomAlbums(albums); showCreate = false; onAlbumsChanged()
        }
    }
    renameTarget?.let { album ->
        NameDialog("重命名相簿", album.name, onDismiss = { renameTarget = null },
            extraAction = "删除相簿" to { deleteTarget = album; renameTarget = null }) { name ->
            val albums = store.customAlbums()
            albums.firstOrNull { it.id == album.id }?.name = name
            store.saveCustomAlbums(albums); renameTarget = null; onAlbumsChanged()
        }
    }
    deleteTarget?.let { album ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除相簿「${album.name}」？") },
            text = { Text("只删除相簿本身，里面的照片不会被删除。") },
            confirmButton = {
                TextButton(onClick = {
                    val albums = store.customAlbums()
                    albums.removeAll { it.id == album.id }
                    store.saveCustomAlbums(albums); deleteTarget = null; onAlbumsChanged()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumRow(
    row: List<AlbumEntry>,
    onClick: (AlbumEntry) -> Unit,
    onLongPress: ((AlbumEntry) -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        row.forEach { entry ->
            Column(
                Modifier.weight(1f).combinedClickable(
                    onClick = { onClick(entry) },
                    onLongClick = { onLongPress?.invoke(entry) }
                )
            ) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val cover = entry.items.firstOrNull()
                    if (cover != null) Thumb(cover, Modifier.fillMaxSize())
                    else Icon(entry.icon ?: Icons.Default.Collections, null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp))
                }
                Spacer(Modifier.height(6.dp))
                Text(entry.title, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text("${entry.items.size}", fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (row.size == 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun NameDialog(
    title: String, initial: String, onDismiss: () -> Unit,
    extraAction: Pair<String, () -> Unit>? = null,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("相簿名称") },
                    singleLine = true)
                extraAction?.let { (label, action) ->
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = action) {
                        Text(label, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim()) }) {
                Text("确定")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchScreen(
    items: List<MediaItem>,
    favorites: Set<Long>,
    store: Store,
    onOpen: (List<MediaItem>, Int) -> Unit,
    onSettings: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    var recents by remember { mutableStateOf(store.recentSearches()) }

    val results = remember(items, query, category, favorites) {
        items.filter { item ->
            val catOk = when (category) {
                "视频" -> item.isVideo
                "收藏" -> item.id in favorites
                "截图" -> item.isScreenshot
                "自拍" -> item.isSelfie
                else -> true
            }
            catOk && Logic.matchesSearch(item, query)
        }
    }
    val searching = query.isNotBlank() || category != null

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("搜索", fontSize = 30.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "设置") }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("文件名、日期或相册名，如 2026年12月") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                    Icon(Icons.Default.Close, "清除")
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("视频", "收藏", "截图", "自拍").forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { category = if (category == cat) null else cat },
                    label = { Text(cat) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (!searching) {
            if (recents.isEmpty()) {
                EmptyHint("搜索你的照片", "可以按文件名、年月或相册名找，也可以点上面的分类。")
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("最近搜索", fontWeight = FontWeight.Bold, fontSize = 17.sp,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = { store.clearSearches(); recents = emptyList() }) {
                        Text("清除")
                    }
                }
                LazyColumn {
                    items(recents) { recent ->
                        Row(
                            Modifier.fillMaxWidth()
                                .combinedClickableRow { query = recent }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Schedule, null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Text(recent)
                        }
                    }
                }
            }
        } else {
            if (results.isEmpty()) {
                EmptyHint("没有结果", "换个关键词试试，比如年份或相册名。")
            } else {
                MediaGrid(
                    items = results, favorites = favorites, columns = 3,
                    grouped = false, selected = emptySet(), selectionMode = false,
                    onTap = { idx ->
                        if (query.isNotBlank()) {
                            store.addSearch(query); recents = store.recentSearches()
                        }
                        onOpen(results, idx)
                    },
                    onLongPress = {},
                    footer = "找到 ${results.size} 项"
                )
            }
        }
    }
}
