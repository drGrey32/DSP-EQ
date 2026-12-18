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
    private var micInUse = false
    private var locationUse = false
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Sound settings", NotificationManager.IMPORTANCE_MIN))
        foreground()
        // Android 14 lets a service record only while it holds the microphone type: add it for each measurement
        val c = (application as SoundstageApp).controller
        c.onMicInUse = { on -> main.post { if (micInUse != on) { micInUse = on; foreground() } } }
        // Android 14 gives a closed app the GPS speed only while this service holds the location type (DESIGN.md 10.33)
        c.onLocationUse = { on -> main.post { if (locationUse != on) { locationUse = on; foreground() } } }
        c.refreshLocation()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // the Mute key through the key entry (DESIGN.md 10.35): the service is already running, so the fade starts at once
        if (intent?.action == ACTION_MUTE_TOGGLE) (application as SoundstageApp).controller.muteToggle(intent.getLongExtra(EXTRA_PRESS_AT, android.os.SystemClock.elapsedRealtime()))
        if (intent?.action == ACTION_PROJECTION) {
            val code = intent.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED)
            val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_DATA, Intent::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_DATA)
            val c = (application as SoundstageApp).controller
            if (code == Activity.RESULT_OK && data != null) {
                try {
                    val old = projection; projection = null; old?.stop()
                    foreground(withProjection = true)
                    projection = getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, data)?.also { p ->
                        // only the current token may clear the spectrum: the stop of an older one arrives late
                        p.registerCallback(object : MediaProjection.Callback() { override fun onStop() { if (projection === p) { projection = null; c.onProjection(null); foreground() } } }, main)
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
        val c = (application as SoundstageApp).controller
        c.onMicInUse = null
        c.onLocationUse = null
        c.stop()                                        // ends runs, returns to A, stops the spectrum
        val p = projection; projection = null; p?.stop()
        super.onDestroy()
    }

    private fun foreground(withProjection: Boolean = projection != null) {
        if (Build.VERSION.SDK_INT < 34) return foreground(0)
        var t = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        if (withProjection) t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (micInUse) t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (locationUse) t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        try { foreground(t) } catch (e: Exception) {
            Log.w("DspService", "foreground type $t refused", e)
            // started in the background with the location allowed only while the app is open: keep the rest (the app says so)
            if (locationUse) runCatching { foreground(t and ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION.inv()) }
        }
    }

    private fun foreground(types: Int) {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle("Soundstage DSP")
            .setContentText("Keeps your preset on the head unit").setContentIntent(open).setOngoing(true).build()
        if (types == 0) startForeground(1, n) else startForeground(1, n, types)
    }

    companion object {
        const val CHANNEL = "dsp"
        const val ACTION_PROJECTION = "com.soundstage.dsp.PROJECTION"
        const val ACTION_MUTE_TOGGLE = "com.soundstage.dsp.MUTE_TOGGLE"
        const val EXTRA_PRESS_AT = "pressAt"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, DspService::class.java))
    }
}

/** Starts the service after a boot, a quick boot or an app update, so the tune comes back without opening the app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in START_ACTIONS) { runCatching { com.soundstage.dsp.data.Settings(context).autoStartAt = System.currentTimeMillis() }; runCatching { DspService.start(context) } }
    }
    companion object {
        val START_ACTIONS = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON", "com.htc.intent.action.QUICKBOOT_POWERON")
    }
}
