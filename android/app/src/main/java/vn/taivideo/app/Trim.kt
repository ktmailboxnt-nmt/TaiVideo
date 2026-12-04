package vn.taivideo.app

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.concurrent.thread

/** Chạy ffmpeg có sẵn trong app (của thư viện youtubedl-android). */
object Ffmpeg {
    suspend fun run(ctx: Context, args: List<String>, durationSec: Double, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            Engine.ensureReady(ctx)
            val bin = File(ctx.applicationInfo.nativeLibraryDir, "libffmpeg.so")
            val packages = File(ctx.noBackupFilesDir, "youtubedl-android/packages")
            val cmd = listOf(bin.absolutePath, "-hide_banner", "-nostats", "-loglevel", "error", "-progress", "pipe:1") + args
            val pb = ProcessBuilder(cmd)
            pb.environment()["LD_LIBRARY_PATH"] =
                "${packages.absolutePath}/python/usr/lib:${packages.absolutePath}/ffmpeg/usr/lib"
            pb.environment()["TMPDIR"] = ctx.cacheDir.absolutePath
            val p = pb.start()
            val err = StringBuilder()
            thread(isDaemon = true) {
                p.errorStream.bufferedReader().forEachLine { line ->
                    synchronized(err) { if (err.length < 8000) err.appendLine(line) }
                }
            }
            try {
                p.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        ensureActive() // người dùng bấm Huỷ
                        if (line.startsWith("out_time_us=") || line.startsWith("out_time_ms=")) {
                            val us = line.substringAfter('=').toLongOrNull() ?: continue
                            if (durationSec > 0) onProgress((us / 1_000_000.0 / durationSec * 100).toFloat().coerceIn(0f, 99f))
                        }
                    }
                }
                val code = p.waitFor()
                if (code != 0) throw IOException("ffmpeg lỗi $code: " + synchronized(err) { err.toString().takeLast(1500) })
            } finally {
                if (p.isAlive) p.destroy()
            }
        }
}

/** Cắt video / lấy nhạc từ file đã lưu trong máy. */
object Trimmer {
    fun durationSec(ctx: Context, uri: Uri): Float? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(ctx, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { it / 1000f }
        } catch (e: Exception) {
            null
        } finally {
            try {
                r.release()
            } catch (e: Exception) {
                // bỏ qua
            }
        }
    }

    private fun f(x: Double) = String.format(Locale.US, "%.3f", x)

    /**
     * Cắt đoạn [startSec, endSec].
     * [toVideo] = true: ra MP4 (H.264 + AAC). false: ra MP3 (có thể nhỏ dần đầu/cuối).
     */
    suspend fun trim(
        ctx: Context,
        uri: Uri,
        mime: String,
        startSec: Float,
        endSec: Float,
        toVideo: Boolean,
        fadeIn: Boolean,
        fadeOut: Boolean,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "trim")
        dir.deleteRecursively()
        dir.mkdirs()
        val input = File(dir, if (mime.startsWith("audio")) "in.mp3" else "in.mp4")
        val stream = ctx.contentResolver.openInputStream(uri) ?: throw IOException("Không mở được file")
        stream.use { i -> input.outputStream().use { i.copyTo(it) } }

        val dur = (endSec - startSec).toDouble()
        val out = File(dir, if (toVideo) "out.mp4" else "out.mp3")
        val args = mutableListOf("-y", "-ss", f(startSec.toDouble()), "-i", input.absolutePath, "-t", f(dur))
        if (toVideo) {
            args += listOf(
                "-map", "0:v:0", "-map", "0:a:0?",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "23", "-pix_fmt", "yuv420p",
                "-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2",
                "-c:a", "aac", "-b:a", "160k",
                "-movflags", "+faststart", out.absolutePath,
            )
        } else {
            args += listOf("-map", "0:a:0", "-vn")
            val fd = minOf(2.0, dur / 3)
            val filters = mutableListOf<String>()
            if (fadeIn) filters += "afade=t=in:st=0:d=${f(fd)}"
            if (fadeOut) filters += "afade=t=out:st=${f(dur - fd)}:d=${f(fd)}"
            if (filters.isNotEmpty()) args += listOf("-af", filters.joinToString(","))
            args += listOf("-c:a", "libmp3lame", "-b:a", "192k", out.absolutePath)
        }
        try {
            Ffmpeg.run(ctx, args, dur, onProgress)
        } finally {
            input.delete()
        }
        out
    }
}

/** Đặt nhạc chuông / âm báo / báo thức mặc định của máy. */
object RingtoneSetter {
    fun canWrite(ctx: Context): Boolean = Settings.System.canWrite(ctx)

    fun openPermissionScreen(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: Exception) {
            // máy không có màn hình này
        }
    }

    fun set(ctx: Context, uri: Uri, kind: SaveKind): Boolean {
        val type = when (kind) {
            SaveKind.RINGTONE -> RingtoneManager.TYPE_RINGTONE
            SaveKind.NOTIFICATION -> RingtoneManager.TYPE_NOTIFICATION
            SaveKind.ALARM -> RingtoneManager.TYPE_ALARM
            else -> return false
        }
        return try {
            RingtoneManager.setActualDefaultRingtoneUri(ctx, type, uri)
            true
        } catch (e: Exception) {
            false
        }
    }
}
