package com.soundstage.dsp.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.soundstage.dsp.MainActivity
import com.soundstage.dsp.R
import com.soundstage.dsp.SoundstageApp

/**
 * Keeps the process, the IPC binding and the direct chip re-writes alive while the car runs
 * (APP_INTEGRATION §7). It also owns the MediaProjection for the media spectrum, which Android 14 ties to a
 * foreground service of type mediaProjection.
 */
class DspService : Service() {
    private var projection: MediaProjection? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Sound settings", NotificationManager.IMPORTANCE_MIN))
        foreground(if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        (application as SoundstageApp).controller   // starts the controller
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PROJECTION) {
            val code = intent.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED)
            val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_DATA, Intent::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_DATA)
            val c = (application as SoundstageApp).controller
            if (code == Activity.RESULT_OK && data != null) {
                try {
                    foreground((if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0) or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                    projection?.stop()
                    projection = getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, data)?.also { p ->
                        p.registerCallback(object : MediaProjection.Callback() { override fun onStop() { c.onProjection(null) } }, null)
                    }
                    c.onProjection(projection)
                } catch (e: Exception) {
                    Log.w("DspService", "projection failed", e); c.onProjection(null)
                }
            } else c.onProjection(null)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        (application as SoundstageApp).controller.returnToA()
        projection?.stop(); projection = null
        super.onDestroy()
    }

    private fun foreground(types: Int) {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle("Soundstage DSP")
            .setContentText("Keeps your sound settings applied").setContentIntent(open).setOngoing(true).build()
        if (types == 0) startForeground(1, n) else startForeground(1, n, types)
    }

    companion object {
        const val CHANNEL = "dsp"
        const val ACTION_PROJECTION = "com.soundstage.dsp.PROJECTION"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, DspService::class.java))
    }
}

/** Starts the service after boot, so the exact filters come back without opening the app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) runCatching { DspService.start(context) }
    }
}
