package com.example.jannet_ai

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Updates this app from our own server, channel "jannet/update" (called from
 * lib/core/update/app_update.dart).
 *
 * install({abi: {url, sha256}}): downloads the APK for this phone's processor
 * (HTTPS only), checks its SHA-256 and gives it to Android's PackageInstaller.
 * Android itself refuses an APK that is not signed with the same key as the
 * installed app. The person confirms once; from Android 12 on, later updates
 * may install without asking.
 *
 * Answers "PERMISSION" (the settings page to allow installs is open),
 * "STARTED", "CANCELLED", or an error.
 */
class AppUpdater(private val activity: Activity, private val channel: MethodChannel) : MethodChannel.MethodCallHandler {
    private val statusAction = "${activity.packageName}.UPDATE_STATUS"
    private var pending: MethodChannel.Result? = null
    private var receiver: BroadcastReceiver? = null

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        if (call.method != "install") return result.notImplemented()
        if (pending != null) return result.error("BUSY", "An update is already running", null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}"))
            )
            return result.success("PERMISSION")
        }
        val abi = Build.SUPPORTED_ABIS.firstOrNull { call.hasArgument(it) }
        val file = abi?.let { call.argument<Map<String, String>>(it) }
        val url = file?.get("url")
        val sha256 = file?.get("sha256")
        if (url == null || sha256 == null || !url.startsWith("https://")) {
            return result.error("NO_FILE", "No app for this phone", null)
        }
        pending = result
        Thread {
            try {
                val apk = download(url, sha256)
                handOver(apk)
                apk.delete()
            } catch (e: Exception) {
                finish { it.error("FAILED", e.message, null) }
            }
        }.start()
    }

    private fun finish(answer: (MethodChannel.Result) -> Unit) = activity.runOnUiThread {
        pending?.let(answer)
        pending = null
    }

    private fun download(url: String, sha256: String): File {
        val target = File(activity.cacheDir, "update.apk")
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            check(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
            val total = connection.contentLength.toLong()
            var done = 0L
            var shown = -1L
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        val percent = if (total > 0) done * 100 / total else 0
                        if (percent != shown) {
                            shown = percent
                            activity.runOnUiThread { channel.invokeMethod("progress", percent / 100.0) }
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(sha256, ignoreCase = true)) {
            target.delete()
            throw IllegalStateException("The downloaded file is damaged")
        }
        return target
    }

    private fun handOver(apk: File) {
        val installer = activity.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(activity.packageName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("app", 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            listen()
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            // The installer adds the result to this intent, so it must be mutable; it only reaches this app.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags = flags or PendingIntent.FLAG_MUTABLE
            val status = PendingIntent.getBroadcast(
                activity, id, Intent(statusAction).setPackage(activity.packageName), flags
            )
            session.commit(status.intentSender)
        }
    }

    /** Android's answers: ask the person, installed (this app is then restarted by them), refused or failed. */
    private fun listen() {
        stop()
        val listener = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        @Suppress("DEPRECATION")
                        val ask = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        if (ask == null) finish { it.error("FAILED", "Android did not ask", null) }
                        else activity.startActivity(ask)
                    }
                    PackageInstaller.STATUS_SUCCESS -> finish { it.success("STARTED") }
                    PackageInstaller.STATUS_FAILURE_ABORTED -> finish { it.success("CANCELLED") }
                    else -> finish {
                        it.error("FAILED", intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), null)
                    }
                }
            }
        }
        val filter = IntentFilter(statusAction)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.registerReceiver(listener, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            activity.registerReceiver(listener, filter)
        }
        receiver = listener
    }

    fun stop() {
        receiver?.let { activity.unregisterReceiver(it) }
        receiver = null
    }
}
