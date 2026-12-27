package com.example.shiguangphotos

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun Viewer(
    items: List<MediaItem>,
    startIndex: Int,
    favorites: Set<Long>,
    hidden: Set<Long>,
    onToggleFavorite: (MediaItem) -> Unit,
    onToggleHidden: (MediaItem) -> Unit,
    onDeleted: () -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))) { items.size }
    var barsVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showEdit by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val current = items.getOrNull(pagerState.currentPage) ?: run { onClose(); return }

    val trashLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) { onDeleted(); onClose() }
    }

    fun deleteCurrent() {
        val uri = Uri.parse(current.uri)
        if (Build.VERSION.SDK_INT >= 30) {
            val request = if (current.isTrashed)
                MediaStore.createDeleteRequest(ctx.contentResolver, listOf(uri))
            else
                MediaStore.createTrashRequest(ctx.contentResolver, listOf(uri), true)
            trashLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
        } else {
            runCatching { ctx.contentResolver.delete(uri, null, null) }
            onDeleted(); onClose()
        }
    }

    fun shareCurrent() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = current.mime.ifBlank { if (current.isVideo) "video/*" else "image/*" }
            putExtra(Intent.EXTRA_STREAM, Uri.parse(current.uri))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(intent, "分享"))
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .offset(y = (dragY / 3).dp)
            .pointerInput(zoomed) {
                if (!zoomed) detectVerticalDragGestures(
                    onDragEnd = { if (dragY > 260f) onClose() else dragY = 0f },
                    onDragCancel = { dragY = 0f }
                ) { _, amount -> dragY = (dragY + amount).coerceAtLeast(0f) }
            }
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = items[page]
            if (item.isVideo) {
                VideoPage(item, onTap = { barsVisible = !barsVisible })
            } else {
                PhotoPage(item, onTap = { barsVisible = !barsVisible },
                    onZoomChanged = { if (page == pagerState.currentPage) zoomed = it })
            }
        }

        AnimatedVisibility(barsVisible, modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f))
                    .statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.ArrowBack, "返回", tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        Instant.ofEpochMilli(current.dateTakenMs)
                            .atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm")),
                        color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                    )
                    Text("${pagerState.currentPage + 1} / ${items.size}",
                        color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                }
                IconButton(onClick = { showInfo = true }) {
                    Icon(Icons.Default.Info, "信息", tint = Color.White)
                }
            }
        }

        AnimatedVisibility(barsVisible, modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f))
                    .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { shareCurrent() }) {
                    Icon(Icons.Default.Share, "分享", tint = Color.White)
                }
                IconButton(onClick = { onToggleFavorite(current) }) {
                    Icon(
                        if (current.id in favorites) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        "收藏",
                        tint = if (current.id in favorites) Color(0xFFFF3B5C) else Color.White
                    )
                }
                if (!current.isVideo) {
                    IconButton(onClick = { showEdit = true }) {
                        Icon(Icons.Default.Tune, "编辑", tint = Color.White)
                    }
                }
                IconButton(onClick = { onToggleHidden(current) }) {
                    Icon(
                        if (current.id in hidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        if (current.id in hidden) "取消隐藏" else "隐藏", tint = Color.White
                    )
                }
                IconButton(onClick = { deleteCurrent() }) {
                    Icon(Icons.Default.Delete, "删除", tint = Color.White)
                }
            }
        }
    }

    if (showInfo) InfoSheet(current) { showInfo = false }
    if (showEdit && !current.isVideo) {
        EditSheet(current, onDismiss = { showEdit = false }) { message ->
            showEdit = false
            Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
            scope.launch { onDeleted() }
        }
    }
}

@Composable
private fun PhotoPage(item: MediaItem, onTap: () -> Unit, onZoomChanged: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.id) {
        bitmap = withContext(Dispatchers.IO) {
            MediaRepo.decodeSampled(ctx, Uri.parse(item.uri), 2048)
        }
    }
    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 6f)
        offset = if (scale > 1f) offset + panChange else Offset.Zero
        onZoomChanged(scale > 1.05f)
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        scale = if (scale > 1.05f) 1f else 2.5f
                        if (scale == 1f) offset = Offset.Zero
                        onZoomChanged(scale > 1.05f)
                    }
                )
            }
            .transformable(transformState),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bmp.asImageBitmap(), contentDescription = item.name,
                modifier = Modifier.fillMaxSize().graphicsLayer(
                    scaleX = scale, scaleY = scale,
                    translationX = offset.x, translationY = offset.y
                ),
                contentScale = ContentScale.Fit
            )
        } else {
            CircularProgressIndicator(color = Color.White)
        }
    }
}

@Composable
private fun VideoPage(item: MediaItem, onTap: () -> Unit) {
    var playing by remember(item.id) { mutableStateOf(false) }
    var position by remember(item.id) { mutableIntStateOf(0) }
    var duration by remember(item.id) { mutableIntStateOf(item.durationMs.toInt()) }
    var videoView by remember { mutableStateOf<VideoView?>(null) }

    LaunchedEffect(playing, item.id) {
        while (playing) {
            videoView?.let {
                position = it.currentPosition
                if (it.duration > 0) duration = it.duration
            }
            delay(250)
        }
    }

    Box(Modifier.fillMaxSize().clickable { onTap() }, contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                VideoView(context).apply {
                    setVideoURI(Uri.parse(item.uri))
                    setOnPreparedListener { mp ->
                        duration = mp.duration
                        seekTo(1)
                    }
                    setOnCompletionListener { playing = false; position = 0 }
                    videoView = this
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        if (!playing) {
            Box(
                Modifier.size(72.dp).clip(RoundedCornerShape(36.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { videoView?.start(); playing = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PlayArrow, "播放", tint = Color.White,
                    modifier = Modifier.size(44.dp))
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 84.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    if (playing) { videoView?.pause(); playing = false }
                    else { videoView?.start(); playing = true }
                }) {
                    Icon(
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        if (playing) "暂停" else "播放", tint = Color.White
                    )
                }
                Text(Logic.formatDuration(position.toLong()), color = Color.White, fontSize = 12.sp)
                Slider(
                    value = if (duration > 0) position.toFloat() / duration else 0f,
                    onValueChange = { v ->
                        val target = (v * duration).toInt()
                        videoView?.seekTo(target); position = target
                    },
                    modifier = Modifier.weight(1f)
                )
                Text(Logic.formatDuration(duration.toLong()), color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InfoSheet(item: MediaItem, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var exif by remember(item.id) { mutableStateOf<MediaRepo.ExifInfo?>(null) }
    LaunchedEffect(item.id) {
        exif = withContext(Dispatchers.IO) { MediaRepo.exif(ctx, item) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text(item.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.height(10.dp))
            InfoRow("拍摄时间", Instant.ofEpochMilli(item.dateTakenMs)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm:ss")))
            InfoRow("尺寸", "${item.width} × ${item.height}")
            InfoRow("大小", Logic.formatSize(item.sizeBytes))
            InfoRow("相册", item.bucket)
            InfoRow("路径", item.relativePath.ifBlank { "—" })
            if (item.isVideo) InfoRow("时长", Logic.formatDuration(item.durationMs))
            exif?.camera?.let { InfoRow("相机", it) }
            val params = listOfNotNull(exif?.aperture, exif?.iso, exif?.focal, exif?.exposure)
            if (params.isNotEmpty()) InfoRow("参数", params.joinToString("  "))
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp), fontSize = 14.sp)
        Text(value, fontSize = 14.sp)
    }
}

private val filterMatrices: List<Pair<String, ColorMatrix?>> = listOf(
    "原图" to null,
    "鲜明" to ColorMatrix(floatArrayOf(
        1.15f, 0f, 0f, 0f, -12f, 0f, 1.12f, 0f, 0f, -10f,
        0f, 0f, 1.15f, 0f, -12f, 0f, 0f, 0f, 1f, 0f)),
    "黑白" to ColorMatrix().apply { setSaturation(0f) },
    "暖色" to ColorMatrix(floatArrayOf(
        1.12f, 0f, 0f, 0f, 10f, 0f, 1.02f, 0f, 0f, 4f,
        0f, 0f, 0.88f, 0f, -8f, 0f, 0f, 0f, 1f, 0f)),
    "冷色" to ColorMatrix(floatArrayOf(
        0.9f, 0f, 0f, 0f, -6f, 0f, 1.0f, 0f, 0f, 2f,
        0f, 0f, 1.14f, 0f, 10f, 0f, 0f, 0f, 1f, 0f))
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditSheet(item: MediaItem, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var rotation by remember { mutableIntStateOf(0) }
    var cropRatio by remember { mutableStateOf<Float?>(null) }
    var filterIndex by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(item.id) {
        source = withContext(Dispatchers.IO) {
            MediaRepo.decodeSampled(ctx, Uri.parse(item.uri), 1600)
        }
    }

    fun transformed(src: Bitmap): Bitmap {
        var bmp = src
        cropRatio?.let { ratio ->
            val w = bmp.width; val h = bmp.height
            val currentRatio = w.toFloat() / h
            bmp = if (currentRatio > ratio) {
                val newW = (h * ratio).toInt()
                Bitmap.createBitmap(bmp, (w - newW) / 2, 0, newW, h)
            } else {
                val newH = (w / ratio).toInt()
                Bitmap.createBitmap(bmp, 0, (h - newH) / 2, w, newH)
            }
        }
        if (rotation % 360 != 0) {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        }
        filterMatrices[filterIndex].second?.let { cm ->
            val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
            canvas.drawBitmap(bmp, 0f, 0f, paint)
            bmp = out
        }
        return bmp
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("编辑（另存为副本）", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.height(12.dp))
            val src = source
            if (src != null) {
                val preview = remember(src, rotation, cropRatio, filterIndex) { transformed(src) }
                Image(preview.asImageBitmap(), null,
                    modifier = Modifier.fillMaxWidth().height(280.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Fit)
            } else {
                Box(Modifier.fillMaxWidth().height(280.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { rotation = (rotation + 90) % 360 }) {
                    Icon(Icons.Default.RotateRight, null); Spacer(Modifier.width(4.dp)); Text("旋转")
                }
                listOf<Pair<String, Float?>>("原比例" to null, "1:1" to 1f, "4:3" to 4f / 3, "16:9" to 16f / 9)
                    .forEach { (label, ratio) ->
                        FilterChip(selected = cropRatio == ratio, onClick = { cropRatio = ratio },
                            label = { Text(label) })
                    }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filterMatrices.forEachIndexed { i, (label, _) ->
                    FilterChip(selected = filterIndex == i, onClick = { filterIndex = i },
                        label = { Text(label) })
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(
                enabled = src != null && !saving,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val bmp = source ?: return@Button
                    saving = true
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                val edited = transformed(bmp)
                                val values = ContentValues().apply {
                                    put(MediaStore.Images.Media.DISPLAY_NAME,
                                        "IMG_edit_${System.currentTimeMillis()}.jpg")
                                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                    if (Build.VERSION.SDK_INT >= 29) {
                                        put(MediaStore.Images.Media.RELATIVE_PATH,
                                            "DCIM/ShiguangPhotos")
                                    }
                                }
                                val uri = ctx.contentResolver.insert(
                                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                                    ?: error("insert failed")
                                ctx.contentResolver.openOutputStream(uri)?.use { out ->
                                    edited.compress(Bitmap.CompressFormat.JPEG, 92, out)
                                } ?: error("open failed")
                            }.isSuccess
                        }
                        onSaved(if (ok) "已保存副本到 DCIM/ShiguangPhotos" else "保存失败")
                    }
                }
            ) { Text(if (saving) "保存中…" else "保存副本") }
        }
    }
}
