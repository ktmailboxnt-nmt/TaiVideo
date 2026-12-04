package vn.taivideo.app

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Kiểm tra trên GitHub xem có bản app mới hơn không. */
object Updater {
    private const val REPO = "ktmailboxnt-nmt/TaiVideo"
    const val PAGE_URL = "https://ktmailboxnt-nmt.github.io/TaiVideo/"

    /** Tên bản mới (vd "1.0.5") nếu có, null nếu đang dùng bản mới nhất. */
    val newVersion = MutableStateFlow<String?>(null)

    /** Link tải thẳng bản mới nhất, đúng loại chip của máy. */
    val downloadUrl: String
        get() {
            val file = if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) "TaiVideo.apk" else "TaiVideo-may-cu-32bit.apk"
            return "https://github.com/$REPO/releases/latest/download/$file"
        }

    /** Trả về true nếu có bản mới, false nếu không, null nếu không kiểm tra được. */
    suspend fun check(): Boolean? = withContext(Dispatchers.IO) {
        try {
            val conn = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "TaiVideo-app")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val tag = JSONObject(body).optString("tag_name").removePrefix("v") // "1.0.5"
            val build = tag.substringAfterLast('.').toIntOrNull() ?: return@withContext null
            val hasNew = build > BuildConfig.VERSION_CODE
            newVersion.value = if (hasNew) tag else null
            hasNew
        } catch (e: Exception) {
            null
        }
    }
}
