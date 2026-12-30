package com.fly.comfymobile.net

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 通知栏里的「取消任务」：用 goAsync() 保证后台请求完成，并立即唤醒任务监控 */
class CancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val base = intent.getStringExtra("base") ?: return
        val token = intent.getStringExtra("token") ?: return
        val insecure = intent.getBooleanExtra("insecure", true)
        val jobId = intent.getStringExtra("jobId")?.ifBlank { "current" } ?: "current"
        val pending = goAsync()
        Thread {
            try {
                Api.post(base, "/api/v1/job/$jobId/cancel", token, "{}", 15000, insecure)
                JobMonitor.onCancelRequested()
            } finally {
                pending.finish()
            }
        }.start()
    }
}
