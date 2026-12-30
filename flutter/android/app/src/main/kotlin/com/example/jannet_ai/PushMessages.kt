package com.example.jannet_ai

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/**
 * Messages on the phone while the app is closed (Firebase Cloud Messaging),
 * channel "jannet/push", called from lib/core/push/push_messages.dart.
 *
 *  - start({appId, apiKey, projectId, senderId}): asks for the notification
 *    permission (Android 13+) and answers this phone's token for our server.
 *    The values come from our own server, so the app needs no
 *    google-services.json and works without Firebase.
 *  - stop(): the token stops working, for signing out.
 */
class PushMessages(private val activity: Activity) : MethodChannel.MethodCallHandler {

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        try {
            when (call.method) {
                "start" -> {
                    val options = keys.associateWith { call.argument<String>(it).orEmpty() }
                    if (options.values.any { it.isEmpty() }) return result.success(null)
                    activity.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().apply {
                        options.forEach { (key, value) -> putString(key, value) }
                    }.apply()
                    if (!connect(activity)) return result.success(null)
                    makeChannel(activity)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), PERMISSION_REQUEST)
                    }
                    FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                        result.success(if (task.isSuccessful) task.result else null)
                    }
                }
                "stop" -> {
                    if (!connect(activity)) return result.success(null)
                    FirebaseMessaging.getInstance().deleteToken().addOnCompleteListener { result.success(null) }
                }
                else -> result.notImplemented()
            }
        } catch (e: Exception) {
            // A phone without Google services, for example: the app works, only without these messages.
            result.success(null)
        }
    }

    companion object {
        const val CHANNEL = "messages"
        const val SOS = "sos"
        private const val STORE = "push"
        private const val PERMISSION_REQUEST = 4713
        private val keys = listOf("appId", "apiKey", "projectId", "senderId")

        /** Starts Firebase with the values of the last start(); false when there are none yet. */
        fun connect(context: Context): Boolean {
            if (FirebaseApp.getApps(context).isNotEmpty()) return true
            val stored = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            val value = keys.associateWith { stored.getString(it, null) ?: return false }
            FirebaseApp.initializeApp(
                context.applicationContext,
                FirebaseOptions.Builder()
                    .setApplicationId(value.getValue("appId"))
                    .setApiKey(value.getValue("apiKey"))
                    .setProjectId(value.getValue("projectId"))
                    .setGcmSenderId(value.getValue("senderId"))
                    .build()
            )
            return true
        }

        fun makeChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "MyNivjan", NotificationManager.IMPORTANCE_HIGH))
            // Rings with the alarm sound and the alarm volume, also while the app is closed.
            val sos = NotificationChannel(SOS, "SOS", NotificationManager.IMPORTANCE_HIGH)
            sos.enableVibration(true)
            sos.vibrationPattern = longArrayOf(0, 700, 400, 700, 400, 700, 400, 700)
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let {
                sos.setSound(it, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
            manager.createNotificationChannel(sos)
        }
    }
}

/** While the app is closed Android shows the message itself; while it is open this class does. */
class PushService : FirebaseMessagingService() {

    override fun onCreate() {
        super.onCreate()
        PushMessages.connect(this)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val content = message.notification ?: return
        PushMessages.makeChannel(this)
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, if (content.channelId == PushMessages.SOS) PushMessages.SOS else PushMessages.CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setPriority(Notification.PRIORITY_HIGH)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_message)
            .setContentTitle(content.title)
            .setContentText(content.body)
            .setStyle(Notification.BigTextStyle().bigText(content.body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(message.messageId.hashCode(), notification)
    }
}
