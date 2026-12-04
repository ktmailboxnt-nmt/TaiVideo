package vn.taivideo.app

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Thông tin video sau khi bấm "Kiểm tra". */
data class VideoMeta(
    val url: String,
    val title: String,
    val thumbnail: String?,
    val durationSec: Int,
    val source: String,
    /** "360", "720", "1080", "best" (không rõ độ phân giải) và luôn có "mp3". */
    val qualities: List<String>,
)

class AppException(val kind: ErrorKind, cause: Throwable? = null) : Exception(kind.name, cause)

/** Bộ tải video: yt-dlp + ffmpeg chạy ngay trên điện thoại. */
object Engine {
    private const val TAG = "TaiVideo"
    private const val MAX_DURATION_SEC = 3 * 3600

    private val initLock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isReady = false
        private set

    /** Phiên bản yt-dlp đang dùng (hiện ở màn Cài đặt). */
    val ytdlpVersion = MutableStateFlow<String?>(null)

    /** Gọi khi mở app: chuẩn bị sẵn bộ tải, rồi tự cập nhật nếu đã hơn 1 ngày. */
    fun warmUp(ctx: Context) {
        scope.launch {
            try {
                ensureReady(ctx)
                if (System.currentTimeMillis() - Prefs.lastUpdate(ctx) > 20L * 3600 * 1000 &&
                    !Downloads.hasActive()
                ) {
                    update(ctx)
                }
            } catch (e: Exception) {
                Log.w(TAG, "warmUp", e)
            }
        }
    }

    suspend fun ensureReady(ctx: Context) {
        if (isReady) return
        initLock.withLock {
            if (isReady) return
            withContext(Dispatchers.IO) {
                val app = ctx.applicationContext
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                ytdlpVersion.value = YoutubeDL.getInstance().version(app)
            }
            isReady = true
        }
    }

    enum class UpdateResult { UPDATED, UP_TO_DATE, FAILED }

    /** Cập nhật yt-dlp lên bản mới nhất (tải từ GitHub). */
    suspend fun update(ctx: Context): UpdateResult = withContext(Dispatchers.IO) {
        try {
            ensureReady(ctx)
            val app = ctx.applicationContext
            val status = YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
            Prefs.setLastUpdate(app, System.currentTimeMillis())
            ytdlpVersion.value = YoutubeDL.getInstance().version(app)
            if (status == YoutubeDL.UpdateStatus.DONE) UpdateResult.UPDATED else UpdateResult.UP_TO_DATE
        } catch (e: Exception) {
            Log.w(TAG, "update", e)
            UpdateResult.FAILED
        }
    }

    suspend fun getInfo(ctx: Context, url: String): VideoMeta = withContext(Dispatchers.IO) {
        ensureReady(ctx)
        val request = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--playlist-items", "1")
            addOption("--socket-timeout", 30)
        }
        val info = try {
            YoutubeDL.getInstance().getInfo(request)
        } catch (e: Exception) {
            Log.w(TAG, "getInfo $url", e)
            throw AppException(ErrorKind.from(e), e)
        }

        val duration = info.duration
        if (duration > MAX_DURATION_SEC) throw AppException(ErrorKind.TOO_LONG)

        // Mức chất lượng tính theo cạnh ngắn (video dọc 1080x1920 vẫn là 1080p).
        var best = 0
        var hasVideo = false
        val formats = info.formats
        if (formats.isNullOrEmpty()) {
            hasVideo = true
            best = shortSide(info.width, info.height)
        } else {
            for (f in formats) {
                if (f.vcodec == "none") continue
                hasVideo = true
                best = maxOf(best, shortSide(f.width, f.height))
            }
        }
        val qualities = mutableListOf<String>()
        if (hasVideo) {
            if (best <= 0) {
                qualities += "best"
            } else {
                for (q in listOf(360, 720, 1080)) if (best >= q * 0.95) qualities += q.toString()
                if (qualities.isEmpty()) qualities += "360"
            }
        }
        qualities += "mp3"

        var thumb = info.thumbnail
        if (thumb.isNullOrBlank()) thumb = info.thumbnails?.lastOrNull()?.url

        VideoMeta(
            url = url,
            title = info.title?.takeIf { it.isNotBlank() } ?: "Video",
            thumbnail = thumb,
            durationSec = duration,
            source = sourceName(info.extractorKey ?: info.extractor),
            qualities = qualities,
        )
    }

    private fun shortSide(w: Int, h: Int): Int =
        if (w > 0 && h > 0) minOf(w, h) else maxOf(h, 0)

    fun sourceName(key: String?): String {
        val k = key?.lowercase() ?: return "Khác"
        return when {
            "youtube" in k -> "YouTube"
            "tiktok" in k -> "TikTok"
            "facebook" in k -> "Facebook"
            "instagram" in k -> "Instagram"
            else -> key
        }
    }

    /**
     * Tải về thư mục [dir]. Chặn (blocking) cho tới khi xong.
     * [onProgress] nhận % từ 0 đến 100.
     */
    fun download(task: Task, dir: File, onProgress: (Float) -> Unit) {
        val request = YoutubeDLRequest(task.url).apply {
            addOption("--no-playlist")
            addOption("--playlist-items", "1")
            addOption("--no-mtime")
            addOption("--socket-timeout", 30)
            addOption("--retries", 5)
            addOption("--fragment-retries", 5)
            addOption("-o", File(dir, "media.%(ext)s").absolutePath)
            if (task.quality == "mp3") {
                addOption("-f", "ba/b")
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "192K")
            } else {
                // Ưu tiên hình H.264 + tiếng AAC: điện thoại nào, Zalo nào cũng phát được.
                val sort = buildString {
                    if (task.quality != "best") append("res:${task.quality},")
                    append("vcodec:h264,acodec:aac,ext:mp4:m4a")
                }
                addOption("-f", "bv*+ba/b")
                addOption("-S", sort)
                addOption("--merge-output-format", "mp4")
                addOption("--remux-video", "mp4")
            }
        }

        // yt-dlp tải hình và tiếng riêng (mỗi phần chạy 0→100%): gộp thành 1 thanh.
        var phase = 0
        var last = 0f
        YoutubeDL.getInstance().execute(request, task.id) { progress: Float, _: Long, _: String ->
            val p = progress.coerceIn(0f, 100f)
            if (p + 30f < last) phase++
            last = p
            val overall = when {
                task.quality == "mp3" -> p * 0.95f
                phase == 0 -> p * 0.85f
                else -> 85f + p * 0.13f
            }
            onProgress(overall)
        }
    }

    fun cancel(taskId: String) {
        try {
            YoutubeDL.getInstance().destroyProcessById(taskId)
        } catch (e: Exception) {
            Log.w(TAG, "cancel", e)
        }
    }

    fun findOutput(dir: File): File {
        val files = dir.listFiles().orEmpty().filter {
            it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") &&
                !it.name.endsWith(".temp") && !it.name.contains(".part-Frag")
        }
        return files.maxByOrNull { it.length() } ?: throw AppException(ErrorKind.UNAVAILABLE)
    }
}

/** Các loại lỗi, với câu thông báo dễ hiểu. */
enum class ErrorKind(val message: String) {
    INVALID("Link không hợp lệ hoặc không phải video"),
    PRIVATE("Video riêng tư hoặc cần đăng nhập, không tải được"),
    NETWORK("Không có mạng, kiểm tra Wi-Fi hoặc 4G rồi thử lại"),
    UNAVAILABLE("Trang này tạm thời không tải được, thử lại sau"),
    TOO_LONG("Video dài quá 3 giờ, không tải được"),
    LIVE("Video đang phát trực tiếp, chờ phát xong rồi tải"),
    STORAGE_FULL("Bộ nhớ điện thoại đã đầy"),
    NEED_PERMISSION("Cần cho phép lưu video vào máy để tiếp tục"),
    ;

    companion object {
        fun from(e: Throwable): ErrorKind {
            if (e is AppException) return e.kind
            val msg = buildString {
                var t: Throwable? = e
                while (t != null) {
                    append(t.message ?: "").append(' ')
                    t = t.cause
                }
            }.lowercase()
            return when {
                "no space left" in msg || "enospc" in msg -> STORAGE_FULL
                "is live" in msg || "live event will begin" in msg || "premieres in" in msg -> LIVE
                listOf(
                    "private", "login", "log in", "sign in", "cookies", "authentication",
                    "members-only", "confirm your age", "age-restricted", "inappropriate",
                    "not available to you", "permission",
                ).any { it in msg } -> PRIVATE
                listOf(
                    "unsupported url", "is not a valid url", "no video could be found",
                    "there's no video", "no video formats found", "no media found", "http error 404",
                ).any { it in msg } -> INVALID
                listOf(
                    "unable to resolve host", "failed to resolve", "name or service not known",
                    "temporary failure in name resolution", "network is unreachable",
                    "no address associated", "connection refused", "timed out",
                ).any { it in msg } -> NETWORK
                else -> UNAVAILABLE
            }
        }
    }
}
