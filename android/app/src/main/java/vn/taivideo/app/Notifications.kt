package vn.taivideo.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object Notifications {
    const val PROGRESS_ID = 1
    private const val CH_PROGRESS = "progress"
    private const val CH_DONE = "done"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, "Đang tải", NotificationManager.IMPORTANCE_LOW),
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_DONE, "Tải xong", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    private fun openApp(ctx: Context, tab: Int): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_TAB, tab)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            ctx, tab, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    fun progress(ctx: Context, tasks: List<Task>): Notification {
        val active = tasks.filter { it.status == Status.RUNNING || it.status == Status.QUEUED }
        val running = active.filter { it.status == Status.RUNNING }
        val pct = if (running.isEmpty()) 0 else running.map { it.progress }.average().toInt()
        val title = if (active.size <= 1) "Đang tải video" else "Đang tải ${active.size} video"
        return NotificationCompat.Builder(ctx, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(running.firstOrNull()?.title ?: "Đang chuẩn bị…")
            .setProgress(100, pct, running.isEmpty())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(ctx, 0))
            .build()
    }

    fun showProgress(ctx: Context, tasks: List<Task>) {
        if (tasks.none { it.status == Status.RUNNING || it.status == Status.QUEUED }) return
        notify(ctx, PROGRESS_ID, progress(ctx, tasks))
    }

    fun done(ctx: Context, title: String, isAudio: Boolean) {
        val n = NotificationCompat.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(if (isAudio) "Đã lưu MP3 vào máy" else "Đã lưu vào thư viện ảnh")
            .setContentText(title)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, 1))
            .build()
        notify(ctx, title.hashCode(), n)
    }

    fun failed(ctx: Context, title: String, message: String) {
        val n = NotificationCompat.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("Không tải được: $title")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, 0))
            .build()
        notify(ctx, title.hashCode(), n)
    }

    private fun notify(ctx: Context, id: Int, n: Notification) {
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (e: SecurityException) {
            // người dùng không cho phép thông báo
        }
    }
}
