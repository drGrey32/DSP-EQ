package com.soundstage.dsp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.toArgb
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundstage.dsp.audio.SpectrumKind
import com.soundstage.dsp.service.DspService
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.ui.AppRoot
import com.soundstage.dsp.ui.Host

class MainActivity : ComponentActivity(), Host {
    private val controller get() = (application as SoundstageApp).controller
    private var captureAsked = false
    private var afterMic: (() -> Unit)? = null
    /** True while a system picker or prompt covers the app: onStop then is not a real leave. */
    private var hostBusy = false

    private val openPreset = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> hostBusy = false
        // a file that cannot be read is said at the Import button, never dropped (audit N1)
        uri?.let { readText(it)?.let(controller::importJson) ?: controller.importRefused("the file cannot be read or is larger than 1 MB. Share it again from the other head unit") } }
    private val openCalibration = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> hostBusy = false
        uri?.let { u -> readText(u)?.let { controller.loadCalibration(displayName(u), it) } ?: controller.calibrationRefused() } }
    private val capture = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> hostBusy = false
        startForegroundService(Intent(this, DspService::class.java).setAction(DspService.ACTION_PROJECTION)
            .putExtra(DspService.EXTRA_CODE, r.resultCode).putExtra(DspService.EXTRA_DATA, r.data))
    }
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> hostBusy = false
        // a refusal is said at the cause, with the way to ask again (PLAT-26)
        if (ok) { controller.micAllowed(); afterMic?.invoke() } else controller.micRefused(); afterMic = null }
    private var afterLocation: (() -> Unit)? = null
    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> hostBusy = false
        if (ok) { afterLocation?.invoke(); controller.driveLockAllowed() } else controller.roadRefused(); afterLocation = null }
    private val openQr = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> hostBusy = false
        uri ?: return@registerForActivityResult
        val bmp = runCatching { contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }) } }.getOrNull()
        val text = bmp?.let { com.soundstage.dsp.ui.decodeQr(it) }
        if (text != null) controller.importJson(text) else controller.importJson("{\"format\":\"no-qr\"}")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // the window and the system bars in the saved theme's page colour before the first frame (COL-13); edge to edge, the
        // content keeps to the safe area (PLAT-18)
        val saved = com.soundstage.dsp.data.Settings(this).theme
        val sysNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_NO
        windowTheme(when (saved) { "night" -> true; "day" -> false; else -> sysNight })
        super.onCreate(savedInstanceState)
        DspService.start(this)
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            val s by controller.state.collectAsStateWithLifecycle()
            // Media spectrum: ask for the capture consent once, when Tune shows the media spectrum.
            // The prompt waits for the start-up (the service and the chip come first); playback capture
            // also needs RECORD_AUDIO, so that is asked first.
            val ready = s.start is Start.Ready
            // no permission or consent when a screen opens: only from "Allow capture" or the Mic segment (NAV-26, A11Y-20)
            LaunchedEffect(s.spectrum, s.screen, ready) {
                if (s.screen == Screen.TUNE) controller.restartSpectrum() else controller.stopSpectrum()
            }
            LaunchedEffect(s.night) { windowTheme(s.night) }
            AppRoot(controller, s, this)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); updateLights(newConfig) }
    override fun onResume() { super.onResume(); updateLights(resources.configuration); controller.refreshMotion() }
    override fun onStart() { super.onStart(); if (controller.state.value.screen == Screen.TUNE) controller.restartSpectrum() }
    override fun onStop() {
        super.onStop()
        controller.stopSpectrum()
        // a picker or a permission prompt is not a leave: keep B and the running measurement
        if (!hostBusy && !isChangingConfigurations) { controller.stopRun(); controller.returnToA() }
    }

    /** "Automatic" theme: the head unit switches the system to night mode with the dash lights (verify: ADB_NEXT S9). */
    private fun updateLights(cfg: Configuration) {
        val night = (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_NO
        controller.setLights(night)
    }

    /** Page colour on the window and light or dark system bar icons for [night] (COL-13). */
    private fun windowTheme(night: Boolean) {
        val page = (if (night) com.soundstage.dsp.ui.NightPal else com.soundstage.dsp.ui.DayPal).bg.toArgb()
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(page))
        val bar = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(if (night) SystemBarStyle.dark(bar) else SystemBarStyle.light(bar, bar), if (night) SystemBarStyle.dark(bar) else SystemBarStyle.light(bar, bar))
    }

    override fun openNotificationSettings() {
        runCatching { startActivity(Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, DspService.CHANNEL)) }
    }
    override fun openSoundSettings() { runCatching { startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) } }
    override fun locationAllowed() = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun pickPresetFile() { hostBusy = true; openPreset.launch(arrayOf("application/json", "text/plain", "*/*")) }
    override fun pickCalibrationFile() { hostBusy = true; openCalibration.launch(arrayOf("text/plain", "*/*")) }
    override fun sharePreset(name: String, json: String) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json")
            .putExtra(Intent.EXTRA_SUBJECT, "$name.soundstage.json").putExtra(Intent.EXTRA_TEXT, json), "Share preset"))
    }
    override fun askCapture() {
        // playback capture needs RECORD_AUDIO first; both come from the "Allow capture" tap
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { askMicPermission { askCapture() }; return }
        captureAsked = true; hostBusy = true
        capture.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }
    override fun askMicPermission(then: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) then()
        else { afterMic = then; hostBusy = true; micPermission.launch(Manifest.permission.RECORD_AUDIO) }
    }

    override fun askLocationPermission(then: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) then()
        else { afterLocation = then; hostBusy = true; locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
    }
    override fun openAppSettings() {
        runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
    }
    override fun pickQrImage() { hostBusy = true; openQr.launch(arrayOf("image/*")) }
    override fun closeApp() { finish() }

    private fun readText(uri: Uri): String? = runCatching {
        contentResolver.openInputStream(uri)?.use { s -> s.readBytes().takeIf { it.size < 1_000_000 }?.toString(Charsets.UTF_8) }
    }.getOrNull()

    private fun displayName(uri: Uri): String = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: "Calibration file"
}
