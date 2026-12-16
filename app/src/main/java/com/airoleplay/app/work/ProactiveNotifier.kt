package com.airoleplay.app.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.airoleplay.app.MainActivity
import com.airoleplay.app.R
import com.airoleplay.app.data.PendingProactive
import com.airoleplay.app.domain.ProactivePlanner
import kotlinx.serialization.json.Json

/**
 * 主动消息的本地落盘与通知。
 *
 * 后台只往 SharedPreferences 里写一条待投递消息，不改存档 JSON：
 * 前台 Store 可能同时持有旧快照，后台直接写文件会把它覆盖掉。
 * App 打开/回到前台时再取出来插进会话。
 */
object ProactiveNotifier {

    private const val PREFS = "jing_v3_proactive"
    private const val KEY_PENDING = "pending_message"
    private const val KEY_COUNT_PREFIX = "count_"
    private const val CHANNEL_ID = "jing_proactive"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun putPending(context: Context, p: PendingProactive) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_PENDING, json.encodeToString(PendingProactive.serializer(), p)).apply()
    }

    fun takePending(context: Context): PendingProactive? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PENDING, null) ?: return null
        prefs.edit().remove(KEY_PENDING).apply()
        return runCatching { json.decodeFromString(PendingProactive.serializer(), raw) }.getOrNull()
    }

    fun sentToday(context: Context, nowMs: Long): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_COUNT_PREFIX + ProactivePlanner.dayKey(nowMs), 0)
    }

    fun bumpCount(context: Context, nowMs: Long) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = KEY_COUNT_PREFIX + ProactivePlanner.dayKey(nowMs)
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
    }

    fun notify(context: Context, title: String, text: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "主动消息", NotificationManager.IMPORTANCE_DEFAULT)
            channel.description = "她隔了一阵没聊到时主动发来的消息"
            manager.createNotificationChannel(channel)
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else PendingIntent.FLAG_UPDATE_CURRENT
        val pi = PendingIntent.getActivity(context, 9001, intent, flags)
        val preview = text.replace(Regex("\\s+"), " ").trim().let { if (it.length > 90) it.take(90) + "…" else it }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { manager.notify(9001, notification) }
    }
}
