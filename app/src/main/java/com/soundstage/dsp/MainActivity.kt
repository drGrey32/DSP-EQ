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
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundstage.dsp.audio.SpectrumKind
import com.soundstage.dsp.service.DspService
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.ui.AppRoot
import com.soundstage.dsp.ui.Host

class MainActivity : ComponentActivity(), Host {
    private val controller get() = (application as SoundstageApp).controller
    private var captureAsked = false
    private var afterMic: (() -> Unit)? = null

    private val openPreset = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { readText(it)?.let(controller::importJson) } }
    private val openCalibration = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { u -> readText(u)?.let { controller.loadCalibration(displayName(u), it) } } }
    private val capture = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        startForegroundService(Intent(this, DspService::class.java).setAction(DspService.ACTION_PROJECTION)
            .putExtra(DspService.EXTRA_CODE, r.resultCode).putExtra(DspService.EXTRA_DATA, r.data))
    }
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) afterMic?.invoke(); afterMic = null }
    private var afterLocation: (() -> Unit)? = null
    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) afterLocation?.invoke() else controller.setRoad(on = true).also { controller.startSpeed() }; afterLocation = null }
    private val openQr = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        val bmp = runCatching { contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }) } }.getOrNull()
        val text = bmp?.let { com.soundstage.dsp.ui.decodeQr(it) }
        if (text != null) controller.importJson(text) else controller.importJson("{\"format\":\"no-qr\"}")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DspService.start(this)
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            val s by controller.state.collectAsStateWithLifecycle()
            // Media spectrum: ask for the capture consent once, when Tune shows the media spectrum
            LaunchedEffect(s.spectrum, s.screen) {
                if (s.screen == Screen.TUNE && s.spectrum == SpectrumKind.MEDIA && controller.needsProjection && !captureAsked) askCapture()
                else if (s.screen == Screen.TUNE && s.spectrum == SpectrumKind.MIC) askMicPermission { controller.restartSpectrum() }
                else if (s.screen == Screen.TUNE) controller.restartSpectrum() else controller.stopSpectrum()
            }
            AppRoot(controller, s, this)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); updateLights(newConfig) }
    override fun onResume() { super.onResume(); updateLights(resources.configuration) }
    override fun onStop() { super.onStop(); controller.stopSpectrum(); controller.returnToA() }

    /** "Automatic" theme: the head unit switches the system to night mode with the dash lights (verify: ADB_NEXT S9). */
    private fun updateLights(cfg: Configuration) {
        val night = (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_NO
        controller.setLights(night)
    }

    override fun pickPresetFile() = openPreset.launch(arrayOf("application/json", "text/plain", "*/*"))
    override fun pickCalibrationFile() = openCalibration.launch(arrayOf("text/plain", "*/*"))
    override fun sharePreset(name: String, json: String) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json")
            .putExtra(Intent.EXTRA_SUBJECT, "$name.soundstage.json").putExtra(Intent.EXTRA_TEXT, json), "Share preset"))
    }
    override fun askCapture() {
        captureAsked = true
        capture.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }
    override fun askMicPermission(then: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) then()
        else { afterMic = then; micPermission.launch(Manifest.permission.RECORD_AUDIO) }
    }

    override fun askLocationPermission(then: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) then()
        else { afterLocation = then; locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
    }
    override fun pickQrImage() = openQr.launch(arrayOf("image/*"))

    private fun readText(uri: Uri): String? = runCatching {
        contentResolver.openInputStream(uri)?.use { s -> s.readBytes().takeIf { it.size < 1_000_000 }?.toString(Charsets.UTF_8) }
    }.getOrNull()

    private fun displayName(uri: Uri): String = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: "Calibration file"
}
