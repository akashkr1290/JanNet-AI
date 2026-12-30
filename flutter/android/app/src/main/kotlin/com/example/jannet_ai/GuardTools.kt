package com.example.jannet_ai

import android.app.Activity
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/**
 * For the guard, channel "jannet/guard", called from lib/core/guard_device.dart.
 *
 *  - alarmOn() / alarmOff(): the alarm sound of the phone and vibration, for an
 *    SOS, until it is switched off. Uses the alarm volume, so it also rings
 *    when the ringer is silent.
 *  - scan(): reads one QR code with the scanner of Google Play services (needs
 *    no camera permission) and answers its text, or null when cancelled. A
 *    phone without Play services answers with an error: type the code then.
 */
class GuardTools(private val activity: Activity) : MethodChannel.MethodCallHandler {

    private var player: MediaPlayer? = null

    @Suppress("DEPRECATION")
    private val vibrator get() = activity.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "alarmOn" -> {
                try {
                    alarmOn()
                } catch (e: Exception) {
                    // No alarm sound on this phone: the red page still shows.
                }
                result.success(null)
            }
            "alarmOff" -> {
                alarmOff()
                result.success(null)
            }
            "scan" -> scan(result)
            else -> result.notImplemented()
        }
    }

    @Suppress("DEPRECATION")
    private fun alarmOn() {
        if (player != null) return
        val pattern = longArrayOf(0, 700, 400)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        } else {
            vibrator?.vibrate(pattern, 0)
        }
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) ?: return
        val next = MediaPlayer()
        player = next
        next.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        )
        next.setDataSource(activity, sound)
        next.isLooping = true
        next.prepare()
        next.start()
    }

    fun alarmOff() {
        try {
            vibrator?.cancel()
            player?.release()
        } catch (e: Exception) {
            // Already stopped.
        }
        player = null
    }

    private fun scan(result: MethodChannel.Result) {
        try {
            val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
            GmsBarcodeScanning.getClient(activity, options).startScan()
                .addOnSuccessListener { result.success(it.rawValue) }
                .addOnCanceledListener { result.success(null) }
                .addOnFailureListener { result.error("SCAN", "The scanner is not available", null) }
        } catch (e: Exception) {
            result.error("SCAN", "The scanner is not available", null)
        }
    }
}
