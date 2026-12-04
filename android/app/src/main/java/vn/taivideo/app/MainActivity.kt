package vn.taivideo.app

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.IntentCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        History.load(this)
        Engine.warmUp(this)
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { Updater.check() }
    }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()

    var tab by mutableStateOf(0)
    var trimItem by mutableStateOf<SavedItem?>(null)
    var url by mutableStateOf("")
    var checking by mutableStateOf(false)
    var meta by mutableStateOf<VideoMeta?>(null)
    var quality by mutableStateOf("720")
    var error by mutableStateOf<String?>(null)
    private var lastAutoFilled: String? = null

    fun check() {
        val link = Links.extract(url)
        if (link == null) {
            error = ErrorKind.INVALID.message
            meta = null
            return
        }
        url = link
        checking = true
        error = null
        meta = null
        viewModelScope.launch {
            try {
                val m = Engine.getInfo(ctx, link)
                meta = m
                quality = pickQuality(m.qualities, Prefs.defaultQuality(ctx))
            } catch (e: Exception) {
                error = ErrorKind.from(e).message
            } finally {
                checking = false
            }
        }
    }

    /** Chọn mức mặc định; nếu không có thì lấy mức gần nhất bên dưới. */
    private fun pickQuality(available: List<String>, wanted: String): String {
        if (wanted in available) return wanted
        val videos = available.filter { it != "mp3" }
        if (wanted == "mp3" || videos.isEmpty()) return available.first()
        val w = wanted.toIntOrNull() ?: return videos.last()
        return videos.lastOrNull { (it.toIntOrNull() ?: 0) <= w } ?: videos.first()
    }

    fun download() {
        val m = meta ?: return
        Downloads.enqueue(ctx, m, quality)
        meta = null
        url = ""
        error = null
    }

    fun clear() {
        url = ""
        meta = null
        error = null
    }

    /** Mở màn Cắt với 1 file chọn từ máy (hoặc được chia sẻ từ app khác). */
    fun openTrimFromUri(uri: Uri): Boolean {
        val resolver = ctx.contentResolver
        var name: String? = null
        var size = 0L
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        } catch (e: Exception) {
            // bỏ qua, dùng tên mặc định
        }
        var mime = resolver.getType(uri)
        if (mime == null || !(mime.startsWith("video/") || mime.startsWith("audio/"))) {
            val ext = name?.substringAfterLast('.', "")?.lowercase()
            mime = ext?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
        }
        if (mime == null || !(mime.startsWith("video/") || mime.startsWith("audio/"))) {
            error = "File này không phải video hoặc nhạc"
            tab = 0
            return false
        }
        val title = name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "File trong máy"
        trimItem = SavedItem(
            id = "file-" + System.currentTimeMillis(),
            title = title,
            source = "Từ máy",
            uri = uri.toString(),
            mime = mime,
            size = size,
            date = System.currentTimeMillis(),
            thumbnail = null,
        )
        return true
    }

    fun receiveShared(text: String?) {
        val link = Links.extract(text) ?: return
        tab = 0
        url = link
        lastAutoFilled = link
        check()
    }

    /** Mở app mà bộ nhớ tạm đang có link YouTube/TikTok/Facebook → tự điền sẵn. */
    fun autoFillFromClipboard(clip: String?) {
        if (url.isNotBlank() || meta != null || checking) return
        val link = Links.extract(clip) ?: return
        if (link == lastAutoFilled || !Links.isSupported(link)) return
        lastAutoFilled = link
        url = link
    }
}

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_TAB = "tab"
    }

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent { AppUi(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.action == Intent.ACTION_SEND) {
            val type = intent.type ?: ""
            val stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            if (stream != null && (type.startsWith("video/") || type.startsWith("audio/"))) {
                // Chia sẻ 1 video / bài nhạc sang → mở màn Cắt
                vm.openTrimFromUri(stream)
            } else {
                vm.receiveShared(intent.getStringExtra(Intent.EXTRA_TEXT))
            }
        } else if (intent.hasExtra(EXTRA_TAB)) {
            vm.tab = intent.getIntExtra(EXTRA_TAB, 0)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        // Android chỉ cho đọc bộ nhớ tạm khi app đang hiện trên màn hình.
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
            vm.autoFillFromClipboard(text)
        } catch (e: Exception) {
            // bỏ qua
        }
    }
}
