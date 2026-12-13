package com.soundstage.dsp.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * QR code of a preset (compact JSON) with a quiet zone, for another head unit's camera or a photo. [light] and [dark] are the
 * module colours: in Night the light modules are L 0.88, not a pure white block on the dark dialog (COL-37); the contrast
 * stays far above what a reader needs.
 */
fun qrBitmap(text: String, size: Int = 560, light: Int = 0xFFFFFFFF.toInt(), dark: Int = 0xFF000000.toInt()): ImageBitmap? = runCatching {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 2))
    val px = IntArray(size * size) { if (m.get(it % size, it / size)) dark else light }
    Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}.getOrNull()

/** Reads a QR code from a picture, or null. */
fun decodeQr(bmp: Bitmap): String? = runCatching {
    val w = bmp.width; val h = bmp.height; val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
    MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, h, px))), mapOf(DecodeHintType.TRY_HARDER to true)).text
}.getOrNull()

/** A colour as an ARGB int, for a bitmap. */
fun androidx.compose.ui.graphics.Color.toArgbInt(): Int = (alpha * 255 + 0.5f).toInt() shl 24 or ((red * 255 + 0.5f).toInt() shl 16) or ((green * 255 + 0.5f).toInt() shl 8) or (blue * 255 + 0.5f).toInt()
