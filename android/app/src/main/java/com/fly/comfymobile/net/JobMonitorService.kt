package com.fly.comfymobile.net

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class JobState(
    val active: Boolean = false,
    val jobId: String = "",
    val status: String = "",
    val startAt: Long = 0L,
    val value: Int = 0,
    val max: Int = 0,
    val executed: Int = 0,
    val done: Boolean = false,
    val doneImage: String? = null,
    val finalElapsed: Int = 0,
    val doneSeq: Int = 0,
    val failSeq: Int = 0,
    val previewSeq: Int = 0,
    val previewBitmap: Bitmap? = null
)

/**
 * 进程级生成任务监控器：
 * - 切到后台时由 JobMonitorService（前台服务）持续轮询，避免系统冻结进程/断网导致一直卡在「生成中」
 * - 前台服务启动受限时自动回退到进程级 IO 协程，并支持回前台立即唤醒一次查询
 */
object JobMonitor {
    private val _state = MutableStateFlow(JobState())
    val state: StateFlow<JobState> = _state.asStateFlow()

    internal val wake = Channel<Unit>(Channel.CONFLATED)
    private val fallbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var fallbackJob: Job? = null

    @Volatile private var activeBase = ""

    private fun pending(ctx: Context, base: String): org.json.JSONObject {
        val raw = ctx.getSharedPreferences("pending-jobs", 0).getString(base, null)
        return runCatching { org.json.JSONObject(raw ?: "{}") }.getOrDefault(org.json.JSONObject())
    }

    private fun save(ctx: Context, base: String, jobs: org.json.JSONObject) {
        ctx.getSharedPreferences("pending-jobs", 0).edit().putString(base, jobs.toString()).apply()
    }

    @Synchronized
    fun restore(ctx: Context, base: String, token: String, insecure: Boolean) {
        if (_state.value.active && activeBase == base) {
            pollNow()
            return
        }
        val jobs = pending(ctx, base)
        val first = jobs.keys().asSequence().minByOrNull { jobs.optLong(it) } ?: return
        start(ctx, base, token, insecure, first)
    }

    @Synchronized
    fun start(
        ctx: Context,
        base: String,
        token: String,
        insecure: Boolean,
        jobId: String
    ) {
        val jobs = pending(ctx, base)
        if (!jobs.has(jobId)) {
            jobs.put(jobId, System.currentTimeMillis())
            save(ctx, base, jobs)
        }
        if (_state.value.active && activeBase == base) return
        activeBase = base
        val now = jobs.getLong(jobId)
        begin(jobId, now)
        fallbackJob?.cancel()
        fallbackJob = null

        val appCtx = ctx.applicationContext
        val intent = Intent(appCtx, JobMonitorService::class.java).apply {
            action = JobMonitorService.ACTION_START
            putExtra(JobMonitorService.EXTRA_BASE, base)
            putExtra(JobMonitorService.EXTRA_TOKEN, token)
            putExtra(JobMonitorService.EXTRA_INSECURE, insecure)
            putExtra(JobMonitorService.EXTRA_JOB_ID, jobId)
            putExtra(JobMonitorService.EXTRA_START_AT, now)
        }
        try {
            ContextCompat.startForegroundService(appCtx, intent)
        } catch (_: Exception) {
            // 极端情况下前台服务受限，回退到进程级协程继续轮询
            fallbackJob = fallbackScope.launch {
                runPollLoop(appCtx, base, token, insecure, jobId, now, onStop = {})
            }
        }
    }

    private fun begin(jobId: String, now: Long) {
        _state.update {
            it.copy(
                active = true,
                jobId = jobId,
                status = "已提交 · 等待出图…",
                startAt = now,
                value = 0,
                max = 0,
                executed = 0,
                done = false,
                doneImage = null,
                finalElapsed = 0,
                previewSeq = 0,
                previewBitmap = null
            )
        }
    }

    fun pollNow() {
        if (_state.value.active) {
            wake.trySend(Unit)
        }
    }

    fun suspendTracking() {
        _state.update { it.copy(active = false, jobId = "", status = "监控暂停，回到应用继续") }
    }

    fun onCancelRequested() {
        if (_state.value.active) {
            _state.update { it.copy(status = "正在取消…") }
            wake.trySend(Unit)
        }
    }

    fun dismissDone() {
        _state.update {
            if (it.active) it.copy(doneImage = null, done = false)
            else it.copy(doneImage = null, done = false, status = "")
        }
    }

    internal suspend fun runPollLoop(
        ctx: Context,
        base: String,
        token: String,
        insecure: Boolean,
        jobId: String,
        startAt: Long,
        onStop: () -> Unit
    ) {
        var id = jobId
        var since = startAt
        while (true) {
            var terminal = false
            pollOne(ctx, base, token, insecure, id, since) { terminal = true }
            synchronized(this) {
                val jobs = pending(ctx, base)
                if (terminal) {
                    jobs.remove(id)
                    save(ctx, base, jobs)
                }
                if (activeBase != base || _state.value.active) return
                val next = jobs.keys().asSequence().minByOrNull { jobs.optLong(it) }
                if (!terminal || next == null) {
                    onStop()
                    return
                }
                id = next
                since = jobs.getLong(next)
                begin(id, since)
            }
        }
    }

    private suspend fun pollOne(
        ctx: Context, base: String, token: String, insecure: Boolean,
        jobId: String, startAt: Long, finished: () -> Unit
    ) {
        val cancelPi = Notifier.cancelIntent(ctx, base, token, insecure, jobId)
        var unknownStreak = 0
        var failures = 0
        while (true) {
            val cur = _state.value
            if (!cur.active || cur.jobId != jobId) {
                return
            }
            val r = Api.get(base, "/api/v1/job/$jobId", token, 15000, insecure)
            if (_state.value.jobId != jobId || activeBase != base) return
            val j = r.json()
            if (!r.ok || j == null || !j.has("state")) {
                unknownStreak = 0
                val msg = if (r.code == 401) "令牌失效，请重新连接" else "连接中断，正在重试…"
                _state.update { it.copy(status = msg) }
                if (failures == 0) Notifier.running(ctx, msg, cancelPi, 0, 0)
                if (r.code == 401 || r.code == 403) {
                    _state.update { it.copy(active = false, jobId = "", failSeq = it.failSeq + 1) }
                    Notifier.clear(ctx)
                    return
                }
                failures = (failures + 1).coerceAtMost(5)
                withTimeoutOrNull((1000L shl failures).coerceAtMost(30000L)) { wake.receive() }
                continue
            }
            failures = 0
            val elapsedSec = (((System.currentTimeMillis() - startAt).coerceAtLeast(0L)) / 1000L).toInt()
            when (j.optString("state")) {
                "queued" -> {
                    unknownStreak = 0
                    val ahead = j.optInt("ahead", 0)
                    val msg = "排队中（第 $ahead 位）"
                    _state.update { it.copy(status = msg) }
                    Notifier.running(ctx, "$msg · ${fmtSec(elapsedSec)}", cancelPi, 0, 0)
                }

                "running" -> {
                    unknownStreak = 0
                    val pr = j.optJSONObject("progress")
                    val v = pr?.optInt("value") ?: _state.value.value
                    val m = pr?.optInt("max") ?: _state.value.max
                    val ex = pr?.optInt("executed") ?: _state.value.executed
                    val pseq = pr?.optInt("preview_seq") ?: 0
                    var nextBmp = _state.value.previewBitmap
                    var nextSeq = _state.value.previewSeq
                    if (pseq > 0 && pseq != nextSeq) {
                        val raw = Api.raw(base, "/api/v1/preview?seq=$pseq", token, 8000, insecure)
                        if (raw != null && raw.size > 64) {
                            val decoded = try {
                                BitmapFactory.decodeByteArray(raw, 0, raw.size)
                            } catch (_: Exception) {
                                null
                            }
                            if (decoded != null) {
                                nextBmp = decoded
                                nextSeq = pseq
                            }
                        }
                    }
                    if (_state.value.jobId != jobId || activeBase != base) return
                    val msg = "生成中…"
                    _state.update {
                        it.copy(
                            status = msg,
                            value = v,
                            max = m,
                            executed = ex,
                            previewSeq = nextSeq,
                            previewBitmap = nextBmp
                        )
                    }
                    val notifText = when {
                        m > 0 -> "采样 $v/$m (${(v * 100 / m).coerceIn(0, 100)}%) · ${fmtSec(elapsedSec)}"
                        ex > 0 -> "已完成 $ex 个节点 · ${fmtSec(elapsedSec)}"
                        else -> "生成中… · ${fmtSec(elapsedSec)}"
                    }
                    Notifier.running(ctx, notifText, cancelPi, v, m)
                }

                "done" -> {
                    val imgs = j.optJSONArray("images")
                    val imgPath = if (imgs != null && imgs.length() > 0) {
                        val last = imgs.optJSONObject(imgs.length() - 1)
                        val sub = (last?.optString("subfolder") ?: "").trim('/')
                        val fn = last?.optString("filename") ?: ""
                        if (fn.isBlank()) null else if (sub.isEmpty()) fn else "$sub/$fn"
                    } else null
                    _state.update {
                        it.copy(
                            active = false,
                            jobId = "",
                            status = "生成完成",
                            value = 0,
                            max = 0,
                            executed = 0,
                            done = true,
                            doneImage = imgPath,
                            finalElapsed = elapsedSec,
                            doneSeq = it.doneSeq + 1,
                            previewSeq = 0,
                            previewBitmap = null
                        )
                    }
                    Notifier.done(ctx, "用时 ${fmtSec(elapsedSec)} · 点开查看")
                    finished()
                    return
                }

                "failed" -> {
                    _state.update {
                        it.copy(
                            active = false,
                            jobId = "",
                            status = "生成失败",
                            value = 0,
                            max = 0,
                            executed = 0,
                            done = false,
                            failSeq = it.failSeq + 1,
                            previewSeq = 0,
                            previewBitmap = null
                        )
                    }
                    Notifier.failed(ctx, "任务已取消或执行失败")
                    finished()
                    return
                }

                "unknown" -> {
                    unknownStreak++
                    // 提交后短暂窗口允许排队同步；超过 12 秒仍找不到则认为任务已结束/被取消
                    if (unknownStreak >= 6 && elapsedSec >= 10) {
                        _state.update {
                            it.copy(
                                active = false,
                                jobId = "",
                                status = "任务已结束",
                                value = 0,
                                max = 0,
                                executed = 0,
                                done = false,
                                failSeq = it.failSeq + 1
                            )
                        }
                        Notifier.clear(ctx)
                        finished()
                        return
                    }
                }
            }
            withTimeoutOrNull(2000L) { wake.receive() }
        }
    }

    private fun fmtSec(sec: Int): String = String.format("%02d:%02d", sec / 60, sec % 60)
}

class JobMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val base = intent?.getStringExtra(EXTRA_BASE).orEmpty()
        val token = intent?.getStringExtra(EXTRA_TOKEN).orEmpty()
        val insecure = intent?.getBooleanExtra(EXTRA_INSECURE, true) ?: true
        val jobId = intent?.getStringExtra(EXTRA_JOB_ID).orEmpty()
        val startAt = intent?.getLongExtra(EXTRA_START_AT, System.currentTimeMillis())
            ?: System.currentTimeMillis()

        val cancelPi = Notifier.cancelIntent(this, base, token, insecure, jobId.ifBlank { "current" })
        val notif = Notifier.buildRunningNotification(this, "已提交 · 等待出图…", 0, 0, cancelPi)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this, Notifier.ID_RUNNING, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(Notifier.ID_RUNNING, notif)
            }
        } catch (_: Exception) {
        }

        if (base.isBlank() || jobId.isBlank()) {
            finishService()
            return START_NOT_STICKY
        }

        pollJob?.cancel()
        pollJob = scope.launch {
            if (!isActive) return@launch
            JobMonitor.runPollLoop(
                ctx = applicationContext,
                base = base,
                token = token,
                insecure = insecure,
                jobId = jobId,
                startAt = startAt,
                onStop = { finishService() }
            )
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        JobMonitor.suspendTracking()
        finishService()
    }

    private fun finishService() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    override fun onDestroy() {
        pollJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.fly.comfymobile.action.MONITOR_JOB"
        const val EXTRA_BASE = "base"
        const val EXTRA_TOKEN = "token"
        const val EXTRA_INSECURE = "insecure"
        const val EXTRA_JOB_ID = "jobId"
        const val EXTRA_START_AT = "startAt"
    }
}
