@file:OptIn(ExperimentalMaterial3Api::class)

package vn.taivideo.app

import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

private const val DEFAULT_LENGTH = 30f
private const val MIN_LENGTH = 1f

private fun t(sec: Float): String {
    val total = (sec * 10).toInt()
    val m = total / 600
    val s = (total / 10) % 60
    val d = total % 10
    return String.format(Locale.US, "%d:%02d.%d", m, s, d)
}

private fun kindLabel(k: SaveKind) = when (k) {
    SaveKind.MUSIC -> "Chỉ lưu MP3 (gửi Zalo, nghe…)"
    SaveKind.RINGTONE -> "📞 Nhạc chuông cuộc gọi"
    SaveKind.NOTIFICATION -> "💬 Âm báo tin nhắn / thông báo"
    SaveKind.ALARM -> "⏰ Chuông báo thức"
    SaveKind.VIDEO -> "Đoạn video"
}

@Composable
fun TrimScreen(item: SavedItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val uri = remember(item) { Uri.parse(item.uri) }
    val sourceIsVideo = item.mime.startsWith("video")

    var duration by remember { mutableStateOf<Float?>(null) }
    var loadError by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf(0f..DEFAULT_LENGTH) }
    var toVideo by remember { mutableStateOf(sourceIsVideo) }
    var useAs by remember { mutableStateOf(SaveKind.RINGTONE) }
    var fadeIn by remember { mutableStateOf(false) }
    var fadeOut by remember { mutableStateOf(true) }

    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var job by remember { mutableStateOf<Job?>(null) }
    var resultMsg by remember { mutableStateOf<String?>(null) }
    var resultItem by remember { mutableStateOf<SavedItem?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var askPermission by remember { mutableStateOf(false) }

    BackHandler {
        job?.cancel()
        onClose()
    }

    LaunchedEffect(uri) {
        val d = withContext(Dispatchers.IO) { Trimmer.durationSec(ctx, uri) }
        if (d == null || d < MIN_LENGTH) {
            loadError = true
        } else {
            duration = d
            range = 0f..minOf(DEFAULT_LENGTH, d)
        }
    }

    // Trình phát để nghe / xem thử
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
        }
    }
    DisposableEffect(Unit) { onDispose { player.release() } }
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(playing) {
        if (playing) {
            player.seekTo((range.start * 1000).toLong())
            player.play()
            while (playing) {
                delay(100)
                if (player.currentPosition >= (range.endInclusive * 1000).toLong()) {
                    player.pause()
                    playing = false
                }
            }
        } else {
            player.pause()
        }
    }

    if (askPermission) {
        AlertDialog(
            onDismissRequest = { askPermission = false },
            title = { Text("Cần cho phép 1 lần") },
            text = {
                Text(
                    "Để đặt nhạc chuông, Android yêu cầu cho phép \"Sửa đổi cài đặt hệ thống\".\n\n" +
                        "Bấm \"Mở cài đặt\" → bật công tắc cho Tải Video → bấm nút quay lại, rồi bấm \"Lưu\" lần nữa.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    askPermission = false
                    RingtoneSetter.openPermissionScreen(ctx)
                }) { Text("Mở cài đặt") }
            },
            dismissButton = { TextButton(onClick = { askPermission = false }) { Text("Để sau") } },
        )
    }

    fun save() {
        val kind = if (toVideo) SaveKind.VIDEO else useAs
        if (kind != SaveKind.VIDEO && kind != SaveKind.MUSIC && !RingtoneSetter.canWrite(ctx)) {
            askPermission = true
            return
        }
        playing = false
        working = true
        progress = 0f
        error = null
        resultMsg = null
        resultItem = null
        job = scope.launch {
            try {
                val out = Trimmer.trim(
                    ctx, uri, item.mime, range.start, range.endInclusive,
                    toVideo = toVideo, fadeIn = fadeIn, fadeOut = fadeOut,
                ) { progress = it }
                val ext = if (toVideo) "mp4" else "mp3"
                val title = "${item.title} (${t(range.start)}-${t(range.endInclusive)})"
                val saved = withContext(Dispatchers.IO) {
                    MediaSaver.save(ctx, out, Names.safe(title, ext), kind).also { out.delete() }
                }
                val newItem = SavedItem(
                    id = UUID.randomUUID().toString(),
                    title = title,
                    source = item.source,
                    uri = saved.uri.toString(),
                    mime = saved.mime,
                    size = saved.size,
                    date = System.currentTimeMillis(),
                    thumbnail = item.thumbnail,
                )
                History.add(ctx, newItem)
                resultItem = newItem
                resultMsg = when (kind) {
                    SaveKind.VIDEO -> "✓ Đã lưu đoạn video vào thư viện ảnh"
                    SaveKind.MUSIC -> "✓ Đã lưu MP3 (thư mục Music/TaiVideo)"
                    else -> {
                        val ok = RingtoneSetter.set(ctx, saved.uri, kind)
                        val name = when (kind) {
                            SaveKind.RINGTONE -> "nhạc chuông cuộc gọi"
                            SaveKind.NOTIFICATION -> "âm báo"
                            else -> "chuông báo thức"
                        }
                        when {
                            !ok -> "Đã lưu vào mục nhạc chuông của máy, nhưng chưa tự đặt được. " +
                                "Vào Cài đặt → Âm thanh để chọn \"${saved.uri.lastPathSegment ?: "bài vừa cắt"}\"."
                            kind == SaveKind.ALARM -> "✓ Đã đặt làm $name mặc định.\n" +
                                "Nếu báo thức vẫn kêu chuông cũ: mở app Đồng hồ → bấm vào báo thức → Âm thanh → chọn bài vừa cắt."
                            else -> "✓ Đã đặt làm $name!"
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TaiVideo", "trim", e)
                error = if (ErrorKind.from(e) == ErrorKind.STORAGE_FULL) {
                    ErrorKind.STORAGE_FULL.message
                } else {
                    "Không cắt được file này. Thử chọn đoạn khác, hoặc tải lại video."
                }
            } finally {
                working = false
                job = null
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cắt nhạc / video", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = { job?.cancel(); onClose() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sourceIsVideo) {
                AndroidView(
                    factory = { c -> PlayerView(c).apply { useController = false; this.player = player } },
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black),
                )
            } else {
                Box(
                    Modifier.fillMaxWidth().height(120.dp).background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.MusicNote, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)

            if (loadError) {
                Text(
                    "Không mở được file này (có thể đã bị xoá khỏi máy).",
                    color = MaterialTheme.colorScheme.error,
                )
                return@Column
            }
            val dur = duration
            if (dur == null) {
                CircularProgressIndicator()
                return@Column
            }

            // --- chọn đoạn ---
            Text(
                "Từ ${t(range.start)}  đến ${t(range.endInclusive)}   (dài ${t(range.endInclusive - range.start)})",
                fontWeight = FontWeight.SemiBold,
            )
            RangeSlider(
                value = range,
                onValueChange = { r ->
                    if (r.endInclusive - r.start >= MIN_LENGTH) range = r
                    playing = false
                },
                valueRange = 0f..dur,
                enabled = !working,
            )
            fun nudge(startDelta: Float, endDelta: Float) {
                val s = (range.start + startDelta).coerceIn(0f, dur)
                val e = (range.endInclusive + endDelta).coerceIn(0f, dur)
                if (e - s >= MIN_LENGTH) range = s..e
                playing = false
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Đầu:", Modifier.width(56.dp))
                OutlinedButton(onClick = { nudge(-1f, 0f) }, enabled = !working) { Text("−1 giây") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { nudge(1f, 0f) }, enabled = !working) { Text("+1 giây") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cuối:", Modifier.width(56.dp))
                OutlinedButton(onClick = { nudge(0f, -1f) }, enabled = !working) { Text("−1 giây") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { nudge(0f, 1f) }, enabled = !working) { Text("+1 giây") }
            }
            FilledTonalButton(onClick = { playing = !playing }, enabled = !working) {
                Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(if (playing) "Dừng" else "Nghe thử đoạn này")
            }

            // --- loại kết quả ---
            if (sourceIsVideo) {
                Text("Lưu thành:", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = toVideo, onClick = { toVideo = true }, enabled = !working,
                        label = { Text("🎬 Đoạn video (MP4)", Modifier.padding(vertical = 8.dp)) },
                    )
                    FilterChip(
                        selected = !toVideo, onClick = { toVideo = false }, enabled = !working,
                        label = { Text("🎵 Chỉ lấy nhạc (MP3)", Modifier.padding(vertical = 8.dp)) },
                    )
                }
            }
            if (!toVideo) {
                Text("Dùng làm:", fontWeight = FontWeight.SemiBold)
                listOf(SaveKind.RINGTONE, SaveKind.NOTIFICATION, SaveKind.ALARM, SaveKind.MUSIC).forEach { k ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .selectable(selected = useAs == k, enabled = !working, onClick = { useAs = k })
                            .padding(vertical = 2.dp),
                    ) {
                        RadioButton(selected = useAs == k, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(kindLabel(k))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = fadeIn, onCheckedChange = { fadeIn = it }, enabled = !working)
                    Text("To dần ở đầu")
                    Spacer(Modifier.width(12.dp))
                    Checkbox(checked = fadeOut, onCheckedChange = { fadeOut = it }, enabled = !working)
                    Text("Nhỏ dần ở cuối")
                }
            }

            // --- lưu ---
            if (working) {
                Text(if (toVideo) "Đang cắt video… ${progress.toInt()}%" else "Đang cắt nhạc… ${progress.toInt()}%")
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { job?.cancel() }) { Text("Huỷ") }
            } else {
                Button(onClick = { save() }, modifier = Modifier.fillMaxWidth().height(60.dp)) {
                    Icon(Icons.Filled.ContentCut, null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            toVideo -> "Cắt và lưu video"
                            useAs == SaveKind.MUSIC -> "Cắt và lưu MP3"
                            else -> "Cắt và đặt làm chuông"
                        },
                    )
                }
            }

            error?.let {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
            resultMsg?.let { msg ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(msg, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        resultItem?.let { r -> ShareButtons(ctx, Uri.parse(r.uri), r.mime) }
                    }
                }
            }
        }
    }
}
