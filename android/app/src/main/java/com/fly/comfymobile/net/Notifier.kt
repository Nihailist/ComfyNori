package com.fly.comfymobile.net

import com.fly.comfymobile.BuildConfig
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.fly.comfymobile.MainActivity

/**
 * 生成进度通知：
 * - 提交后由前台服务保持常驻通知，切后台/锁屏仍可实时刷新进度
 * - 完成或失败时走独立提醒通道发出通知，并清除进行中通知
 */
object Notifier {

    const val CHANNEL_PROGRESS = "comfy_progress"
    const val CHANNEL_DONE = "comfy_done"
    const val ID_RUNNING = 1001
    const val ID_DONE = 1002

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (mgr.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            val ch = NotificationChannel(
                CHANNEL_PROGRESS, "生成进度", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "${BuildConfig.APP_NAME} 后台生成任务的实时进度"
                setShowBadge(false)
            }
            mgr.createNotificationChannel(ch)
        }
        if (mgr.getNotificationChannel(CHANNEL_DONE) == null) {
            val ch = NotificationChannel(
                CHANNEL_DONE, "出图完成提醒", NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "${BuildConfig.APP_NAME} 生成完成或失败提醒"
            }
            mgr.createNotificationChannel(ch)
        }
    }

    private fun tapIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getActivity(ctx, 0, i, flags)
    }

    private fun canPost(ctx: Context): Boolean =
        NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    fun cancelIntent(
        ctx: Context, base: String, token: String, insecure: Boolean, jobId: String = "current"
    ): PendingIntent {
        val i = Intent(ctx, CancelReceiver::class.java).apply {
            putExtra("base", base)
            putExtra("token", token)
            putExtra("insecure", insecure)
            putExtra("jobId", jobId.ifBlank { "current" })
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getBroadcast(ctx, 7, i, flags)
    }

    fun buildRunningNotification(
        ctx: Context,
        text: String,
        value: Int = 0,
        max: Int = 0,
        cancel: PendingIntent? = null
    ): Notification {
        ensureChannels(ctx)
        val builder = NotificationCompat.Builder(ctx, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("${BuildConfig.APP_NAME} 生成中")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(tapIntent(ctx))
            .apply {
                if (max > 0) setProgress(max, value.coerceIn(0, max), false)
                else setProgress(0, 0, true)
                if (cancel != null) addAction(0, "取消任务", cancel)
            }
        return builder.build()
    }

    fun running(
        ctx: Context,
        text: String,
        cancel: PendingIntent? = null,
        value: Int = 0,
        max: Int = 0
    ) {
        if (!canPost(ctx)) return
        val n = buildRunningNotification(ctx, text, value, max, cancel)
        try {
            NotificationManagerCompat.from(ctx).notify(ID_RUNNING, n)
        } catch (_: SecurityException) {
        }
    }

    fun done(ctx: Context, text: String) {
        val mgr = NotificationManagerCompat.from(ctx)
        mgr.cancel(ID_RUNNING)
        if (!canPost(ctx)) return
        ensureChannels(ctx)
        val n = NotificationCompat.Builder(ctx, CHANNEL_DONE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("${BuildConfig.APP_NAME} 生成完成")
            .setContentText(text)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(tapIntent(ctx))
            .build()
        try {
            mgr.notify(ID_DONE, n)
        } catch (_: SecurityException) {
        }
    }

    fun failed(ctx: Context, text: String) {
        val mgr = NotificationManagerCompat.from(ctx)
        mgr.cancel(ID_RUNNING)
        if (!canPost(ctx)) return
        ensureChannels(ctx)
        val n = NotificationCompat.Builder(ctx, CHANNEL_DONE)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("${BuildConfig.APP_NAME} 生成已停止")
            .setContentText(text)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(tapIntent(ctx))
            .build()
        try {
            mgr.notify(ID_DONE, n)
        } catch (_: SecurityException) {
        }
    }

    fun clear(ctx: Context) {
        NotificationManagerCompat.from(ctx).cancel(ID_RUNNING)
    }
}
