package app.glasstavern

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat

object Notif {
    private const val CH_GEN = "gen"
    private const val CH_DONE = "done"

    fun channels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_GEN, tr("Генерация ответа"), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_DONE, tr("Ответ готов"), NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun open(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun generating(ctx: Context, text: String): Notification {
        channels(ctx)
        return NotificationCompat.Builder(ctx, CH_GEN)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle("GlassTavern").setContentText(text)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open(ctx)).build()
    }

    @SuppressLint("MissingPermission")
    fun done(ctx: Context, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        channels(ctx)
        val n = NotificationCompat.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text.take(160))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text.take(600)))
            .setAutoCancel(true).setContentIntent(open(ctx)).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(2, n) }
    }
}

/** Держит процесс живым, пока идёт генерация ответа. */
class GenService : Service() {
    private var lock: PowerManager.WakeLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = Notif.generating(this, tr("Персонаж отвечает…"))
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) ServiceCompat.startForeground(this, 1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(1, n)
        }
        if (lock == null) {
            lock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "glasstavern:gen").apply { acquire(15 * 60 * 1000L) }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { lock?.takeIf { it.isHeld }?.release() }
        lock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
