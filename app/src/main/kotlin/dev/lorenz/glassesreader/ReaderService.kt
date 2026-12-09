package dev.lorenz.glassesreader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dev.lorenz.glassesreader.core.ReaderSession
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the glasses connection and the reading loop alive while the
 * phone is locked or the app is in the background.
 */
class ReaderService : LifecycleService() {
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val settings = Settings(this)
        GlassesRuntime.session.value?.let { running ->
            running.vision = settings.visionClient()
            settings.applyTo(running)
            GlassesRuntime.log("设置已更新")
            return START_STICKY
        }

        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GlassesReader:service")
            .apply { acquire() }

        val link = try {
            GlassesSupport.create(this, settings, lifecycleScope)
        } catch (e: Exception) {
            GlassesRuntime.log("无法连接眼镜：${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        val session = ReaderSession(link, settings.visionClient(), lifecycleScope)
        settings.applyTo(session)
        session.start()
        lifecycleScope.launch {
            session.state.collect { s ->
                when (s) {
                    is ReaderSession.State.Failed -> GlassesRuntime.log("出错：${s.message}")
                    is ReaderSession.State.Showing -> if (s.index == 0) GlassesRuntime.log("已回答，共 ${s.pages.size} 页")
                    else -> {}
                }
            }
        }
        GlassesRuntime.link.value = link
        GlassesRuntime.session.value = session
        GlassesRuntime.log("服务已启动（${GlassesSupport.name}）")
        return START_STICKY
    }

    override fun onDestroy() {
        GlassesRuntime.link.value?.let { runCatching { GlassesSupport.release(it) } }
        GlassesRuntime.link.value = null
        GlassesRuntime.session.value = null
        wakeLock?.let { if (it.isHeld) it.release() }
        GlassesRuntime.log("服务已停止")
        super.onDestroy()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "眼镜连接", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ReaderService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("眼镜阅读助手运行中")
            .setContentText("长按拍照提问，短按翻页，双击熄屏")
            .setContentIntent(open)
            .addAction(0, "停止", stop)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "reader"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "stop"

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, ReaderService::class.java))

        fun stop(context: Context) =
            context.startService(Intent(context, ReaderService::class.java).setAction(ACTION_STOP))
    }
}
