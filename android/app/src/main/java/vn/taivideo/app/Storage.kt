package vn.taivideo.app

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Loại file lưu và thư mục tương ứng (trong thư mục đó, file nằm ở TaiVideo/). */
enum class SaveKind(val dir: String, val isAudio: Boolean, val flag: String?) {
    VIDEO(Environment.DIRECTORY_MOVIES, false, null),
    MUSIC(Environment.DIRECTORY_MUSIC, true, MediaStore.Audio.AudioColumns.IS_MUSIC),
    RINGTONE(Environment.DIRECTORY_RINGTONES, true, MediaStore.Audio.AudioColumns.IS_RINGTONE),
    NOTIFICATION(Environment.DIRECTORY_NOTIFICATIONS, true, MediaStore.Audio.AudioColumns.IS_NOTIFICATION),
    ALARM(Environment.DIRECTORY_ALARMS, true, MediaStore.Audio.AudioColumns.IS_ALARM),
}

/** Lưu file vào thư viện: video → Movies/TaiVideo, MP3 → Music/TaiVideo, nhạc chuông → Ringtones/TaiVideo… */
object MediaSaver {
    data class Saved(val uri: Uri, val mime: String, val size: Long)

    fun save(ctx: Context, file: File, displayName: String, isAudio: Boolean): Saved =
        save(ctx, file, displayName, if (isAudio) SaveKind.MUSIC else SaveKind.VIDEO)

    fun save(ctx: Context, file: File, displayName: String, kind: SaveKind): Saved {
        val isAudio = kind.isAudio
        val mime = if (isAudio) "audio/mpeg" else "video/mp4"
        val size = file.length()
        val resolver = ctx.contentResolver
        val baseDir = kind.dir

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = if (isAudio) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$baseDir/TaiVideo")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                kind.flag?.let { put(it, 1) }
            }
            val uri = resolver.insert(collection, values)
                ?: throw IllegalStateException("Không tạo được file trong thư viện")
            try {
                resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            return Saved(uri, mime, size)
        }

        // Android 8–9: ghi thẳng vào thư mục chung rồi báo cho thư viện biết.
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(baseDir), "TaiVideo")
        dir.mkdirs()
        val target = uniqueFile(dir, displayName)
        file.copyTo(target)
        val values = ContentValues().apply {
            @Suppress("DEPRECATION")
            put(MediaStore.MediaColumns.DATA, target.absolutePath)
            put(MediaStore.MediaColumns.DISPLAY_NAME, target.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.SIZE, size)
            kind.flag?.let { put(it, 1) }
        }
        val collection = if (isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values)
            ?: throw IllegalStateException("Không ghi được vào thư viện")
        return Saved(uri, mime, size)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (f.exists()) f = File(dir, "$base ($i).$ext").also { i++ }
        return f
    }

    fun delete(ctx: Context, uri: Uri): Boolean = try {
        ctx.contentResolver.delete(uri, null, null) > 0
    } catch (e: Exception) {
        false
    }
}

/** Một video đã lưu (màn "Đã tải"). */
data class SavedItem(
    val id: String,
    val title: String,
    val source: String,
    val uri: String,
    val mime: String,
    val size: Long,
    val date: Long,
    val thumbnail: String?,
)

/** Lịch sử tải, lưu trong file history.json của app. */
object History {
    private val _items = MutableStateFlow<List<SavedItem>>(emptyList())
    val items: StateFlow<List<SavedItem>> = _items.asStateFlow()
    private var loaded = false

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val f = file(ctx)
        if (!f.exists()) return
        try {
            val arr = JSONArray(f.readText())
            val list = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SavedItem(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    source = o.optString("source", ""),
                    uri = o.getString("uri"),
                    mime = o.optString("mime", "video/mp4"),
                    size = o.optLong("size", 0),
                    date = o.optLong("date", 0),
                    thumbnail = o.optString("thumbnail", "").ifBlank { null },
                )
            }
            _items.value = list
        } catch (e: Exception) {
            // file hỏng: bỏ qua
        }
    }

    fun add(ctx: Context, item: SavedItem) {
        load(ctx)
        _items.update { listOf(item) + it }
        save(ctx)
    }

    fun remove(ctx: Context, id: String) {
        _items.update { list -> list.filterNot { it.id == id } }
        save(ctx)
    }

    @Synchronized
    private fun save(ctx: Context) {
        val arr = JSONArray()
        for (it in _items.value) {
            arr.put(
                JSONObject()
                    .put("id", it.id).put("title", it.title).put("source", it.source)
                    .put("uri", it.uri).put("mime", it.mime).put("size", it.size)
                    .put("date", it.date).put("thumbnail", it.thumbnail ?: ""),
            )
        }
        val f = file(ctx)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(f)
    }

    private fun file(ctx: Context) = File(ctx.filesDir, "history.json")
}

object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun defaultQuality(ctx: Context): String = sp(ctx).getString("quality", "720") ?: "720"
    fun setDefaultQuality(ctx: Context, q: String) = sp(ctx).edit().putString("quality", q).apply()

    fun lastUpdate(ctx: Context): Long = sp(ctx).getLong("last_update", 0)
    fun setLastUpdate(ctx: Context, t: Long) = sp(ctx).edit().putLong("last_update", t).apply()

    fun noticeShown(ctx: Context): Boolean = sp(ctx).getBoolean("notice_shown", false)
    fun setNoticeShown(ctx: Context) = sp(ctx).edit().putBoolean("notice_shown", true).apply()
}

/** Mở / chia sẻ / gửi Zalo. */
object Share {
    private const val ZALO = "com.zing.zalo"

    fun isZaloInstalled(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(ZALO, 0)
        true
    } catch (e: Exception) {
        false
    }

    fun send(ctx: Context, uri: Uri, mime: String, zalo: Boolean) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (zalo && isZaloInstalled(ctx)) {
            try {
                ctx.startActivity(Intent(intent).setPackage(ZALO))
                return
            } catch (e: ActivityNotFoundException) {
                // rơi xuống danh sách chia sẻ chung
            }
        } else if (zalo) {
            Toast.makeText(ctx, "Máy chưa cài Zalo, chọn app khác để gửi", Toast.LENGTH_LONG).show()
        }
        ctx.startActivity(
            Intent.createChooser(intent, "Gửi video qua").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun open(ctx: Context, uri: Uri, mime: String) {
        try {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: Exception) {
            Toast.makeText(ctx, "Không mở được – có thể video đã bị xoá khỏi máy", Toast.LENGTH_LONG).show()
        }
    }

    fun openUrl(ctx: Context, url: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            // không có trình duyệt
        }
    }
}

object Links {
    private val urlRegex = Regex("""https?://\S+""")
    private val hosts = listOf("youtube.com", "youtu.be", "tiktok.com", "facebook.com", "fb.watch", "fb.com")

    /** Lấy link đầu tiên trong đoạn chữ (khi chia sẻ, TikTok gửi kèm cả chữ). */
    fun extract(text: String?): String? =
        text?.let { urlRegex.find(it)?.value?.trimEnd('.', ',', ')', '"', '\'', ';') }

    fun isSupported(url: String): Boolean {
        val host = try {
            Uri.parse(url).host?.lowercase()
        } catch (e: Exception) {
            null
        } ?: return false
        return hosts.any { host == it || host.endsWith(".$it") }
    }
}
