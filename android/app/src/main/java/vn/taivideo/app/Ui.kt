@file:OptIn(ExperimentalMaterial3Api::class)

package vn.taivideo.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------
// Giao diện chung: chữ to, hỗ trợ chế độ tối
// ---------------------------------------------------------------------------

@Composable
private fun TaiVideoTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFFFF8A80))
        else -> lightColorScheme(primary = Color(0xFFD32F2F))
    }
    val base = Typography()
    val typography = base.copy(
        bodyLarge = base.bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 16.sp, lineHeight = 22.sp),
        titleMedium = base.titleMedium.copy(fontSize = 19.sp),
        titleLarge = base.titleLarge.copy(fontSize = 24.sp),
        labelLarge = base.labelLarge.copy(fontSize = 17.sp),
    )
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}

@Composable
fun AppUi(vm: MainViewModel) {
    TaiVideoTheme {
        val ctx = LocalContext.current
        var showNotice by remember { mutableStateOf(!Prefs.noticeShown(ctx)) }
        if (showNotice) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Lưu ý bản quyền") },
                text = {
                    Text(
                        "Chỉ tải video của bạn hoặc video được phép sử dụng. " +
                            "Khi dùng lại video của người khác, hãy ghi nguồn.",
                    )
                },
                confirmButton = {
                    Button(onClick = { Prefs.setNoticeShown(ctx); showNotice = false }) { Text("Đã hiểu") }
                },
            )
        }

        val trimItem = vm.trimItem
        if (trimItem != null) {
            TrimScreen(trimItem, onClose = { vm.trimItem = null })
            return@TaiVideoTheme
        }

        val titles = listOf("Tải video", "Đã tải", "Cài đặt")
        Scaffold(
            topBar = { TopAppBar(title = { Text(titles[vm.tab], fontWeight = FontWeight.Bold) }) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = vm.tab == 0, onClick = { vm.tab = 0 },
                        icon = { Icon(Icons.Filled.Download, null) }, label = { Text("Tải") },
                    )
                    NavigationBarItem(
                        selected = vm.tab == 1, onClick = { vm.tab = 1 },
                        icon = { Icon(Icons.Filled.VideoLibrary, null) }, label = { Text("Đã tải") },
                    )
                    NavigationBarItem(
                        selected = vm.tab == 2, onClick = { vm.tab = 2 },
                        icon = { Icon(Icons.Filled.Settings, null) }, label = { Text("Cài đặt") },
                    )
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                when (vm.tab) {
                    0 -> DownloadScreen(vm)
                    1 -> LibraryScreen(vm)
                    else -> SettingsScreen()
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Màn hình Tải
// ---------------------------------------------------------------------------

private fun qualityLabel(q: String) = when (q) {
    "mp3" -> "Chỉ tiếng (MP3)"
    "best" -> "Tốt nhất có sẵn"
    else -> "${q}p"
}

private fun neededPermissions(ctx: Context): Array<String> {
    val list = mutableListOf<String>()
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) list += Manifest.permission.WRITE_EXTERNAL_STORAGE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) list += Manifest.permission.POST_NOTIFICATIONS
    return list.filter {
        ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED
    }.toTypedArray()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val tasks by Downloads.tasks.collectAsState()
    val newVersion by Updater.newVersion.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val storageDenied = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            result[Manifest.permission.WRITE_EXTERNAL_STORAGE] == false
        if (storageDenied) vm.error = ErrorKind.NEED_PERMISSION.message else vm.download()
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        newVersion?.let { v ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Có bản app mới: $v", fontWeight = FontWeight.Bold)
                        Text("Tải về rồi mở file để cài đè. Video đã tải không bị mất.")
                        Button(onClick = { Share.openUrl(ctx, Updater.downloadUrl) }) {
                            Icon(Icons.Filled.Download, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Tải bản mới")
                        }
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = vm.url,
                onValueChange = { vm.url = it; vm.error = null },
                label = { Text("Dán link video vào đây") },
                placeholder = { Text("YouTube, TikTok, Facebook…") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge,
                trailingIcon = {
                    if (vm.url.isNotEmpty()) {
                        IconButton(onClick = { vm.clear() }) { Icon(Icons.Filled.Close, "Xoá") }
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { vm.check() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = {
                        val text = clipboard.getText()?.text
                        val link = Links.extract(text)
                        if (link != null) {
                            vm.url = link
                            vm.check()
                        } else {
                            vm.error = "Bộ nhớ tạm chưa có link. Vào app YouTube/TikTok/Facebook, bấm Chia sẻ → Sao chép liên kết."
                        }
                    },
                    modifier = Modifier.weight(1f).height(56.dp),
                ) {
                    Icon(Icons.Filled.ContentPaste, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Dán")
                }
                Button(
                    onClick = { vm.check() },
                    enabled = vm.url.isNotBlank() && !vm.checking,
                    modifier = Modifier.weight(1f).height(56.dp),
                ) {
                    Icon(Icons.Filled.Search, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Kiểm tra")
                }
            }
        }

        if (vm.checking) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (Engine.isReady) "Đang lấy thông tin video…"
                        else "Đang chuẩn bị lần đầu, có thể mất 10–30 giây…",
                    )
                }
            }
        }

        vm.error?.let { msg ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(
                        msg,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        vm.meta?.let { meta ->
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        if (meta.thumbnail != null) {
                            AsyncImage(
                                model = meta.thumbnail,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                                    .background(Color.Black),
                            )
                        }
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(meta.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(meta.source, formatDuration(meta.durationSec)).joinToString(" · "),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text("Chọn chất lượng:", fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                meta.qualities.forEach { q ->
                                    FilterChip(
                                        selected = vm.quality == q,
                                        onClick = { vm.quality = q },
                                        label = { Text(qualityLabel(q), modifier = Modifier.padding(vertical = 8.dp)) },
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    val missing = neededPermissions(ctx)
                                    if (missing.isEmpty()) vm.download() else permissionLauncher.launch(missing)
                                },
                                modifier = Modifier.fillMaxWidth().height(60.dp),
                            ) {
                                Icon(Icons.Filled.Download, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Tải về", fontSize = 20.sp)
                            }
                        }
                    }
                }
            }
        }

        if (tasks.isNotEmpty()) {
            item {
                Text(
                    "Danh sách tải",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(tasks.reversed(), key = { it.id }) { task -> TaskCard(task, vm) }
        } else if (vm.meta == null && !vm.checking && vm.error == null) {
            item { HowToCard() }
        }
    }
}

@Composable
private fun HowToCard() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Cách dùng nhanh", fontWeight = FontWeight.Bold)
            Text("1. Trong YouTube / TikTok / Facebook, bấm Chia sẻ → chọn \"Tải Video\".")
            Text("   Hoặc bấm Sao chép liên kết, rồi mở app này và bấm \"Dán\".")
            Text("2. Chọn chất lượng, bấm \"Tải về\".")
            Text("3. Tải xong bấm \"Gửi Zalo\". Video cũng nằm sẵn trong thư viện ảnh.")
        }
    }
}

@Composable
private fun TaskCard(task: Task, vm: MainViewModel) {
    val ctx = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (task.status != Status.RUNNING && task.status != Status.QUEUED) {
                    IconButton(onClick = { Downloads.dismiss(task.id) }) { Icon(Icons.Filled.Close, "Ẩn") }
                }
            }
            when (task.status) {
                Status.QUEUED -> {
                    Text("Đang chờ…  (${qualityLabel(task.quality)})")
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { Downloads.cancel(task.id) }) { Text("Huỷ") }
                }
                Status.RUNNING -> {
                    val pct = task.progress.toInt()
                    Text(if (pct >= 85 && task.quality != "mp3") "Đang ghép hình và tiếng… $pct%" else "Đang tải… $pct%")
                    LinearProgressIndicator(
                        progress = { task.progress / 100f },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    )
                    OutlinedButton(onClick = { Downloads.cancel(task.id) }) { Text("Huỷ") }
                }
                Status.DONE -> {
                    Text(
                        if (task.quality == "mp3") "✓ Đã lưu MP3 vào máy (thư mục Music/TaiVideo)"
                        else "✓ Đã lưu vào thư viện ảnh",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val uri = task.savedUri?.let(Uri::parse)
                    val mime = task.mime ?: "video/mp4"
                    val saved = History.items.collectAsState().value.firstOrNull { it.id == task.id }
                    if (uri != null) ShareButtons(ctx, uri, mime, onTrim = saved?.let { { vm.trimItem = it } })
                }
                Status.ERROR -> {
                    Text(task.error ?: ErrorKind.UNAVAILABLE.message, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = { Downloads.retry(ctx, task.id) }) {
                        Icon(Icons.Filled.Refresh, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Thử lại")
                    }
                }
                Status.CANCELLED -> Text("Đã huỷ", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShareButtons(
    ctx: Context,
    uri: Uri,
    mime: String,
    onDelete: (() -> Unit)? = null,
    onTrim: (() -> Unit)? = null,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(onClick = { Share.send(ctx, uri, mime, zalo = true) }) {
            Icon(Icons.AutoMirrored.Filled.Send, null)
            Spacer(Modifier.width(6.dp))
            Text("Gửi Zalo")
        }
        FilledTonalButton(onClick = { Share.open(ctx, uri, mime) }) {
            Icon(Icons.Filled.PlayArrow, null)
            Spacer(Modifier.width(6.dp))
            Text("Xem")
        }
        OutlinedButton(onClick = { Share.send(ctx, uri, mime, zalo = false) }) {
            Icon(Icons.Filled.Share, null)
            Spacer(Modifier.width(6.dp))
            Text("Khác")
        }
        if (onTrim != null) {
            OutlinedButton(onClick = onTrim) {
                Icon(Icons.Filled.ContentCut, null)
                Spacer(Modifier.width(6.dp))
                Text("Cắt")
            }
        }
        if (onDelete != null) {
            OutlinedButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, null)
                Spacer(Modifier.width(6.dp))
                Text("Xoá")
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Màn hình Đã tải
// ---------------------------------------------------------------------------

@Composable
private fun LibraryScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val items by History.items.collectAsState()
    var query by remember { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<SavedItem?>(null) }

    toDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Xoá video này?") },
            text = { Text("\"${item.title}\" sẽ bị xoá khỏi điện thoại (cả trong thư viện ảnh).") },
            confirmButton = {
                Button(onClick = {
                    MediaSaver.delete(ctx, Uri.parse(item.uri))
                    History.remove(ctx, item.id)
                    toDelete = null
                }) { Text("Xoá") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Không") } },
        )
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.openTrimFromUri(uri)
    }

    val filtered = remember(items, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) items else items.filter { it.title.lowercase().contains(q) }
    }

    Column(Modifier.fillMaxSize()) {
        Button(
            onClick = { pickFile.launch(arrayOf("video/*", "audio/*")) },
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp).height(56.dp),
        ) {
            Icon(Icons.Filled.ContentCut, null)
            Spacer(Modifier.width(8.dp))
            Text("Cắt video / nhạc có sẵn trong máy")
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Tìm theo tên video") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        if (filtered.isEmpty()) {
            Text(
                if (items.isEmpty()) "Chưa có video nào. Tải video ở tab \"Tải\"." else "Không tìm thấy.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(filtered, key = { it.id }) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { Share.open(ctx, Uri.parse(item.uri), item.mime) },
                        ) {
                            AsyncImage(
                                model = item.thumbnail,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.width(120.dp).aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Text(
                                    listOf(
                                        if (item.mime.startsWith("audio")) "MP3" else item.source,
                                        formatDate(item.date),
                                        Formatter.formatShortFileSize(ctx, item.size),
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        ShareButtons(
                            ctx, Uri.parse(item.uri), item.mime,
                            onDelete = { toDelete = item },
                            onTrim = { vm.trimItem = item },
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Màn hình Cài đặt
// ---------------------------------------------------------------------------

@Composable
private fun SettingsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var quality by remember { mutableStateOf(Prefs.defaultQuality(ctx)) }
    val ytdlp by Engine.ytdlpVersion.collectAsState()
    var updating by remember { mutableStateOf(false) }
    var updateMsg by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Chất lượng mặc định", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        listOf("360", "720", "1080", "mp3").forEach { q ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().selectable(
                    selected = quality == q,
                    onClick = { quality = q; Prefs.setDefaultQuality(ctx, q) },
                ).padding(vertical = 4.dp),
            ) {
                RadioButton(selected = quality == q, onClick = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    when (q) {
                        "360" -> "360p – nhẹ nhất, gửi nhanh"
                        "720" -> "720p – nét, vừa phải (khuyên dùng)"
                        "1080" -> "1080p – nét nhất, file nặng"
                        else -> "Chỉ tiếng (MP3)"
                    },
                )
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        Text("Bộ tải video", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "App tự cập nhật mỗi ngày để tải được khi YouTube/TikTok/Facebook thay đổi. " +
                "Nếu tải bị lỗi nhiều, bấm cập nhật ngay.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Phiên bản: ${ytdlp ?: "đang chuẩn bị…"}")
        Button(
            onClick = {
                updating = true
                updateMsg = null
                scope.launch {
                    updateMsg = when (Engine.update(ctx)) {
                        Engine.UpdateResult.UPDATED -> "Đã cập nhật bản mới."
                        Engine.UpdateResult.UP_TO_DATE -> "Đang dùng bản mới nhất."
                        Engine.UpdateResult.FAILED -> "Không cập nhật được, kiểm tra mạng rồi thử lại."
                    }
                    updating = false
                }
            },
            enabled = !updating,
        ) {
            if (updating) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Đang cập nhật…")
            } else {
                Icon(Icons.Filled.Refresh, null)
                Spacer(Modifier.width(8.dp))
                Text("Cập nhật ngay")
            }
        }
        updateMsg?.let { Text(it) }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        Text("Ứng dụng", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Tải Video – phiên bản ${BuildConfig.VERSION_NAME}")
        var checkingApp by remember { mutableStateOf(false) }
        var appMsg by remember { mutableStateOf<String?>(null) }
        val newVersion by Updater.newVersion.collectAsState()
        if (newVersion != null) {
            Button(onClick = { Share.openUrl(ctx, Updater.downloadUrl) }) {
                Icon(Icons.Filled.Download, null)
                Spacer(Modifier.width(8.dp))
                Text("Tải bản mới $newVersion")
            }
        } else {
            OutlinedButton(
                onClick = {
                    checkingApp = true
                    appMsg = null
                    scope.launch {
                        appMsg = when (Updater.check()) {
                            true -> null
                            false -> "Bạn đang dùng bản mới nhất."
                            null -> "Không kiểm tra được, kiểm tra mạng rồi thử lại."
                        }
                        checkingApp = false
                    }
                },
                enabled = !checkingApp,
            ) { Text(if (checkingApp) "Đang kiểm tra…" else "Kiểm tra bản app mới") }
        }
        appMsg?.let { Text(it) }
        OutlinedButton(onClick = { Share.openUrl(ctx, Updater.PAGE_URL) }) {
            Icon(Icons.Filled.Share, null)
            Spacer(Modifier.width(8.dp))
            Text("Trang giới thiệu app (để chia sẻ)")
        }
        Text(
            "Lưu ý: chỉ tải video của bạn hoặc video được phép sử dụng; ghi nguồn khi dùng lại. " +
                "Không tải được video riêng tư, video cần đăng nhập, livestream đang phát.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------------------

private fun formatDuration(sec: Int): String? {
    if (sec <= 0) return null
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
}

private fun formatDate(t: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(t))
