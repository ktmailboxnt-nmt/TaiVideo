package vn.taivideo.app

import android.content.Context
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.UUID

enum class Status { QUEUED, RUNNING, DONE, ERROR, CANCELLED }

/** Một video đang chờ / đang tải / đã xong trong phiên hiện tại. */
data class Task(
    val id: String,
    val url: String,
    val title: String,
    val thumbnail: String?,
    val source: String,
    val quality: String,
    val status: Status = Status.QUEUED,
    val progress: Float = 0f,
    val error: String? = null,
    val savedUri: String? = null,
    val mime: String? = null,
)

/** Hàng đợi tải. Tối đa [MAX_PARALLEL] video tải cùng lúc (xem DownloadService). */
object Downloads {
    const val MAX_PARALLEL = 2

    private val _tasks = MutableStateFlow<List<Task>>(emptyList())
    val tasks: StateFlow<List<Task>> = _tasks.asStateFlow()

    fun enqueue(ctx: Context, meta: VideoMeta, quality: String) {
        val task = Task(
            id = UUID.randomUUID().toString(),
            url = meta.url,
            title = meta.title,
            thumbnail = meta.thumbnail,
            source = meta.source,
            quality = quality,
        )
        _tasks.update { it + task }
        DownloadService.start(ctx)
    }

    fun retry(ctx: Context, id: String) {
        update(id) { it.copy(status = Status.QUEUED, progress = 0f, error = null) }
        DownloadService.start(ctx)
    }

    fun get(id: String): Task? = _tasks.value.firstOrNull { it.id == id }

    fun update(id: String, change: (Task) -> Task) {
        _tasks.update { list -> list.map { if (it.id == id) change(it) else it } }
    }

    /** Lấy video kế tiếp đang chờ và đánh dấu là đang tải. */
    @Synchronized
    fun claimNext(): Task? {
        val next = _tasks.value.firstOrNull { it.status == Status.QUEUED } ?: return null
        update(next.id) { it.copy(status = Status.RUNNING) }
        return get(next.id)
    }

    fun cancel(id: String) {
        val t = get(id) ?: return
        if (t.status == Status.QUEUED || t.status == Status.RUNNING) {
            update(id) { it.copy(status = Status.CANCELLED, error = null) }
            if (t.status == Status.RUNNING) Engine.cancel(id)
        }
    }

    /** Ẩn khỏi danh sách (video đã lưu vẫn còn trong thư viện ảnh). */
    fun dismiss(id: String) {
        cancel(id)
        _tasks.update { list -> list.filterNot { it.id == id } }
    }

    fun hasActive(): Boolean =
        _tasks.value.any { it.status == Status.QUEUED || it.status == Status.RUNNING }
}

/** Tải 1 video từ đầu tới cuối: tải → lưu vào thư viện → ghi lịch sử → báo. */
object Worker {
    private const val TAG = "TaiVideo"

    suspend fun run(ctx: Context, task: Task) {
        val dir = File(ctx.cacheDir, "dl/${task.id}")
        try {
            dir.deleteRecursively()
            dir.mkdirs()
            Engine.ensureReady(ctx)
            Engine.download(task, dir) { p ->
                Downloads.update(task.id) { it.copy(progress = maxOf(it.progress, p)) }
            }
            if (Downloads.get(task.id)?.status != Status.RUNNING) return

            val file = Engine.findOutput(dir)
            val isAudio = task.quality == "mp3"
            val name = Names.safe(task.title, if (isAudio) "mp3" else "mp4")
            val saved = MediaSaver.save(ctx, file, name, isAudio)
            History.add(
                ctx,
                SavedItem(
                    id = task.id,
                    title = task.title,
                    source = task.source,
                    uri = saved.uri.toString(),
                    mime = saved.mime,
                    size = saved.size,
                    date = System.currentTimeMillis(),
                    thumbnail = task.thumbnail,
                ),
            )
            Downloads.update(task.id) {
                it.copy(status = Status.DONE, progress = 100f, savedUri = saved.uri.toString(), mime = saved.mime)
            }
            Notifications.done(ctx, task.title, isAudio)
        } catch (e: YoutubeDL.CanceledException) {
            Downloads.update(task.id) { it.copy(status = Status.CANCELLED) }
        } catch (e: Exception) {
            if (Downloads.get(task.id)?.status == Status.CANCELLED) return
            Log.w(TAG, "Tải lỗi ${task.url}", e)
            val kind = ErrorKind.from(e)
            Downloads.update(task.id) { it.copy(status = Status.ERROR, error = kind.message) }
            Notifications.failed(ctx, task.title, kind.message)
        } finally {
            dir.deleteRecursively()
        }
    }
}

object Names {
    fun safe(title: String, ext: String): String {
        var t = title.replace(Regex("""[\\/:*?"<>|#%\u0000-\u001f]+"""), " ")
        t = t.replace(Regex("""\s+"""), " ").trim(' ', '.')
        if (t.length > 80) t = t.take(80).trim()
        if (t.isEmpty()) t = "video"
        return "$t.$ext"
    }
}
