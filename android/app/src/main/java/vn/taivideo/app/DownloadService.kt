package vn.taivideo.app

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Dịch vụ chạy nền: tải tiếp cả khi tắt màn hình, hiện thông báo tiến trình. */
class DownloadService : Service() {

    companion object {
        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running = 0
    private var lastStartId = 0
    private var notifyJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TaiVideo:download").apply {
            setReferenceCounted(false)
            acquire(4 * 60 * 60 * 1000L)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val notification = Notifications.progress(this, Downloads.tasks.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(Notifications.PROGRESS_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(Notifications.PROGRESS_ID, notification)
        }
        if (notifyJob == null) {
            notifyJob = scope.launch {
                while (isActive) {
                    Notifications.showProgress(this@DownloadService, Downloads.tasks.value)
                    delay(1000)
                }
            }
        }
        pump()
        return START_NOT_STICKY
    }

    @Synchronized
    private fun pump() {
        while (running < Downloads.MAX_PARALLEL) {
            val task = Downloads.claimNext() ?: break
            running++
            scope.launch {
                try {
                    Worker.run(applicationContext, task)
                } finally {
                    workerDone()
                }
            }
        }
        if (running == 0) {
            notifyJob?.cancel()
            notifyJob = null
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(lastStartId)
        }
    }

    @Synchronized
    private fun workerDone() {
        running--
        pump()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
