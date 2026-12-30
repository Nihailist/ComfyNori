package com.fly.comfymobile

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fly.comfymobile.model.Field
import com.fly.comfymobile.model.BatchPlan
import com.fly.comfymobile.model.FormData
import com.fly.comfymobile.model.WorkflowItem
import com.fly.comfymobile.net.Api
import com.fly.comfymobile.net.JobMonitor
import com.fly.comfymobile.ui.AppShell
import com.fly.comfymobile.ui.AsyncThumb
import com.fly.comfymobile.ui.BackendScreen
import com.fly.comfymobile.ui.ComfyTheme
import com.fly.comfymobile.ui.DrawerGroup
import com.fly.comfymobile.ui.DrawerHeader
import com.fly.comfymobile.ui.DrawerIcons
import com.fly.comfymobile.ui.DrawerRow
import com.fly.comfymobile.ui.EmptyState
import com.fly.comfymobile.ui.FullImageViewer
import com.fly.comfymobile.ui.InspirationScreen
import com.fly.comfymobile.ui.OutputItem
import com.fly.comfymobile.ui.Palette
import com.fly.comfymobile.ui.ParamsScreen
import com.fly.comfymobile.ui.ResultsGrid
import com.fly.comfymobile.ui.StatusBadge
import com.fly.comfymobile.ui.Tab
import com.fly.comfymobile.ui.TagItem
import com.fly.comfymobile.ui.ConnectScreen
import com.fly.comfymobile.ui.HomeScreen
import com.fly.comfymobile.ui.OnboardingScreen
import com.fly.comfymobile.ui.SavedServer
import com.fly.comfymobile.ui.TagPickerSheet
import com.fly.comfymobile.ui.parseConnectCode
import com.fly.comfymobile.ui.WorkflowPickerSheet
import com.fly.comfymobile.ui.WorkflowsScreen
import com.fly.comfymobile.ui.pressScale
import com.fly.comfymobile.ui.sheetScrollGuard
import com.fly.comfymobile.ui.tagKindOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private val deepLinkState = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        intent?.dataString?.takeIf { it.startsWith("comfy://", ignoreCase = true) }?.let {
            deepLinkState.value = it
        }
        val prefs = getSharedPreferences("comfy", Context.MODE_PRIVATE)
        setContent {
            var themeMode by remember {
                mutableStateOf(prefs.getString("theme", "system") ?: "system")
            }
            val dark = when (themeMode) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val act = view.context as? android.app.Activity
                    val w = act?.window
                    if (w != null) {
                        WindowCompat.getInsetsController(w, view)
                            .isAppearanceLightStatusBars = !dark
                        WindowCompat.getInsetsController(w, view)
                            .isAppearanceLightNavigationBars = !dark
                    }
                }
            }
            ComfyTheme(dark) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppRoot(
                        prefs = prefs,
                        initialBase = prefs.getString("base", "") ?: "",
                        initialToken = prefs.getString("token", "") ?: "",
                        pendingDeepLink = deepLinkState.value,
                        onConsumeDeepLink = { deepLinkState.value = "" },
                        themeMode = themeMode,
                        onTheme = { mode ->
                            themeMode = mode
                            prefs.edit().putString("theme", mode).apply()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.dataString?.takeIf { it.startsWith("comfy://", ignoreCase = true) }?.let {
            deepLinkState.value = it
        }
    }
}

private class Session(var base: String, var token: String, var insecure: Boolean)

private fun loadSavedServers(prefs: android.content.SharedPreferences): List<SavedServer> {
    val raw = prefs.getString("saved_servers", "") ?: return emptyList()
    if (raw.isBlank()) return emptyList()
    return try {
        val arr = org.json.JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val b = o.optString("base").trim()
            val t = o.optString("token").trim()
            if (b.isBlank()) null
            else SavedServer(b, t, o.optBoolean("insecure", true))
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveServerHistory(
    prefs: android.content.SharedPreferences,
    list: List<SavedServer>
) {
    val arr = org.json.JSONArray()
    list.take(3).forEach { s ->
        arr.put(
            JSONObject()
                .put("base", s.base)
                .put("token", s.token)
                .put("insecure", s.insecure)
        )
    }
    prefs.edit().putString("saved_servers", arr.toString()).apply()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppRoot(
    prefs: android.content.SharedPreferences,
    initialBase: String,
    initialToken: String,
    pendingDeepLink: String = "",
    onConsumeDeepLink: () -> Unit = {},
    themeMode: String = "system",
    onTheme: (String) -> Unit = {}
) {
    val session = remember {
        Session(initialBase, initialToken, prefs.getBoolean("insecure", true))
    }
    var connected by remember {
        mutableStateOf(
            initialBase.isNotBlank() && prefs.getBoolean("was_connected", initialToken.isNotBlank())
        )
    }
    var demoMode by remember { mutableStateOf(false) }
    var onboardingDone by remember {
        mutableStateOf(
            prefs.getBoolean(
                "onboarding_done",
                initialBase.isNotBlank() && prefs.getBoolean("was_connected", initialToken.isNotBlank())
            )
        )
    }
    var deepLinkNotice by remember { mutableStateOf("") }

    LaunchedEffect(pendingDeepLink) {
        if (pendingDeepLink.isNotBlank()) {
            val parsed = parseConnectCode(pendingDeepLink)
            if (parsed != null) {
                session.base = parsed.first
                session.token = parsed.second
                onboardingDone = true
                connected = false
                deepLinkNotice = "已从扫码连接码自动填入网关地址与令牌，点「连接网关」即可进入。"
            }
            onConsumeDeepLink()
        }
    }
    var tab by remember { mutableStateOf(Tab.Home) }
    var workflowPickerOpen by remember { mutableStateOf(false) }

    var workflows by remember { mutableStateOf<List<WorkflowItem>>(emptyList()) }
    var selectedId by remember { mutableStateOf("") }
    var loadingList by remember { mutableStateOf(false) }
    var listError by remember { mutableStateOf("") }

    var form by remember { mutableStateOf<FormData?>(null) }
    var loadingForm by remember { mutableStateOf(false) }
    val values = remember { mutableStateMapOf<String, String>() }

    var mineOnly by remember { mutableStateOf(prefs.getBoolean("mineOnly", false)) }
    var outputs by remember { mutableStateOf<List<OutputItem>>(emptyList()) }
    var loadingOutputs by remember { mutableStateOf(false) }
    // 结果列表分页：服务端 total 是全部张数，一次只取 60 张
    var outputsTotal by remember { mutableStateOf(0) }
    var outputsMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var outputsError by remember { mutableStateOf("") }
    var outputsGen by remember { mutableStateOf(0) }
    var lastHomeRefreshAt by remember { mutableStateOf(0L) }
    var viewing by remember { mutableStateOf<OutputItem?>(null) }
    var pressedItem by remember { mutableStateOf<OutputItem?>(null) }
    var aiOpen by remember { mutableStateOf(false) }
    var graphOpen by remember { mutableStateOf(false) }
    var charBind by remember { mutableStateOf<TagItem?>(null) }
    var confirmClearDraft by remember { mutableStateOf(false) }
    var revealNsfw by remember { mutableStateOf(prefs.getBoolean("revealNsfw", false)) }
    var backendOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var guideOverlayOpen by remember { mutableStateOf(false) }
    var previewZoomOpen by remember { mutableStateOf(false) }
    var savedServers by remember { mutableStateOf(loadSavedServers(prefs)) }
    var zoomApiPath by remember { mutableStateOf("") }

    var sys by remember { mutableStateOf<JSONObject?>(null) }
    var queueJson by remember { mutableStateOf<JSONObject?>(null) }
    var jobsJson by remember { mutableStateOf<JSONObject?>(null) }
    var loadingSys by remember { mutableStateOf(false) }

    var submitting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var tagTarget by remember { mutableStateOf<Field?>(null) }
    var loraPicker by remember { mutableStateOf(false) }
    var loraBusy by remember { mutableStateOf(false) }
    var translating by remember { mutableStateOf(false) }
    val jobState by JobMonitor.state.collectAsState()
    val jobActive = jobState.active
    val currentJobId = jobState.jobId
    val doneImage = jobState.doneImage
    val finalElapsed = jobState.finalElapsed
    val jobValue = jobState.value
    val jobMax = jobState.max
    val jobExecuted = jobState.executed
    var elapsed by remember { mutableStateOf(0) }
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                ctx, android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) permLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val scope = rememberCoroutineScope()
    val resultsGridState = rememberLazyGridState()
    val paramsListState = rememberLazyListState()
    val inspireStore = remember {
        com.fly.comfymobile.ui.InspireStore(
            initialOrder = prefs.getString("galleryOrder", "new") ?: "new",
            initialRating = prefs.getString("galleryRating", "general") ?: "general"
        )
    }
    LaunchedEffect(Unit) {
        com.fly.comfymobile.net.Images.cacheDir = ctx.cacheDir
    }

    fun buildDemoForm(id: String): FormData {
        val isFlux = id == "demo_flux"
        val json = if (isFlux) {
            """
            {
              "ok": true, "prompt_id": "demo_flux", "title": "Flux.1 自然语言写实（演示）",
              "lora_options": ["styles/cinematic_light.safetensors", "styles/anime_lineart.safetensors", "detail/skin_enhancer.safetensors"],
              "loaders": [
                {"node": "1", "key": "unet_name", "label": "模型", "value": "flux1-dev-fp8.safetensors", "options": ["flux1-dev-fp8.safetensors", "flux1-schnell.safetensors"]},
                {"node": "2", "key": "clip_name1", "label": "文本编码器 1", "value": "t5xxl_fp8.safetensors", "options": ["t5xxl_fp8.safetensors"]}
              ],
              "lora_managers": [
                {"node": "3", "title": "LoRA 管理", "key": "__rg_power_loras", "items": [
                  {"name": "styles/cinematic_light.safetensors", "strength": 0.75, "clipStrength": 0.75, "active": true},
                  {"name": "detail/skin_enhancer.safetensors", "strength": 0.4, "clipStrength": 0.4, "active": false}
                ]}
              ],
              "loras": [],
              "texts": [
                {"group": "正面提示词", "node": "4", "key": "t5xxl", "label": "T5-XXL 提示词", "value": "a delicate anime illustration of a silver-haired girl standing beside a sunlit classroom window, soft breeze, warm afternoon light, cinematic depth of field"}
              ],
              "groups": [
                {"title": "采样器", "kind": "sampler", "items": [
                  {"node": "9", "key": "steps", "label": "步数", "value": 24},
                  {"node": "5", "key": "guidance", "label": "引导", "value": 3.5},
                  {"node": "8", "key": "sampler_name", "label": "采样器", "value": "euler", "options": ["euler", "dpmpp_2m", "heun"]},
                  {"node": "9", "key": "scheduler", "label": "调度器", "value": "simple", "options": ["simple", "sgm_uniform", "normal"]},
                  {"node": "7", "key": "noise_seed", "label": "种子", "value": 20261219}
                ]},
                {"title": "分辨率", "kind": "resolution", "items": [
                  {"node": "10", "key": "width", "label": "宽", "value": 896},
                  {"node": "10", "key": "height", "label": "高", "value": 1152}
                ]},
                {"title": "批量", "kind": "batch", "items": [
                  {"node": "10", "key": "batch_size", "label": "生成数量", "value": 1}
                ]}
              ]
            }
            """.trimIndent()
        } else {
            """
            {
              "ok": true, "prompt_id": "demo_sdxl", "title": "SDXL 二次元插画（演示）",
              "lora_options": ["styles/pastel_watercolor.safetensors", "styles/cel_shading.safetensors", "char/silver_ribbon.safetensors"],
              "loaders": [
                {"node": "1", "key": "ckpt_name", "label": "检查点", "value": "illustrious_xl_v2.safetensors", "options": ["illustrious_xl_v2.safetensors", "noobai_xl_v1.safetensors", "pony_v6.safetensors"]}
              ],
              "lora_managers": [
                {"node": "2", "title": "LoRA 管理", "key": "__lm_loras", "items": [
                  {"name": "pastel_watercolor", "strength": 0.8, "clipStrength": 0.8, "active": true},
                  {"name": "cel_shading", "strength": 0.55, "clipStrength": 0.55, "active": false}
                ]}
              ],
              "loras": [],
              "texts": [
                {"group": "正面提示词", "node": "3", "key": "text", "label": "提示词", "value": "masterpiece, best quality, 1girl, solo, silver hair, twintails, blue ribbon, school uniform, blazer, soft smile, looking at viewer, sunlit classroom"},
                {"group": "负面提示词", "node": "4", "key": "text", "label": "提示词", "value": "worst quality, low quality, blurry, bad anatomy, watermark, text"}
              ],
              "groups": [
                {"title": "采样器", "kind": "sampler", "items": [
                  {"node": "5", "key": "steps", "label": "步数", "value": 28},
                  {"node": "5", "key": "cfg", "label": "CFG", "value": 5.5},
                  {"node": "5", "key": "sampler_name", "label": "采样器", "value": "euler_ancestral", "options": ["euler_ancestral", "euler", "dpmpp_2m_sde"]},
                  {"node": "5", "key": "scheduler", "label": "调度器", "value": "karras", "options": ["karras", "normal", "exponential"]},
                  {"node": "5", "key": "seed", "label": "种子", "value": 88481234}
                ]},
                {"title": "分辨率", "kind": "resolution", "items": [
                  {"node": "6", "key": "width", "label": "宽", "value": 832},
                  {"node": "6", "key": "height", "label": "高", "value": 1216}
                ]},
                {"title": "批量", "kind": "batch", "items": [
                  {"node": "6", "key": "batch_size", "label": "生成数量", "value": 1}
                ]}
              ]
            }
            """.trimIndent()
        }
        return FormData.parse(JSONObject(json))
    }

    fun enterDemoMode() {
        demoMode = true
        onboardingDone = true
        connected = true
        sys = JSONObject()
            .put("comfy", "online")
            .put("version", "演示环境")
            .put("device", "Demo GPU (离线预览)")
            .put("vram_free", 9L * 1024L * 1024L * 1024L)
            .put("vram_total", 16L * 1024L * 1024L * 1024L)
            .put("queue_running", 0)
            .put("queue_pending", 0)
        workflows = listOf(
            WorkflowItem(
                id = "demo_sdxl",
                name = "SDXL 二次元插画（演示）",
                source = "demo",
                usable = true,
                nodes = 12,
                model = "illustrious_xl_v2",
                loraCount = 1
            ),
            WorkflowItem(
                id = "demo_flux",
                name = "Flux.1 自然语言写实（演示）",
                source = "demo",
                usable = true,
                nodes = 14,
                model = "flux1-dev-fp8",
                loraCount = 1
            )
        )
        val df = buildDemoForm("demo_sdxl")
        selectedId = df.id
        form = df
        values.clear()
        df.loaders.forEach { values["${it.node}.${it.key}"] = it.value }
        df.texts.forEach { values["${it.node}.${it.key}"] = it.value }
        df.groups.forEach { g -> g.items.forEach { values["${it.node}.${it.key}"] = it.value } }
        df.loraManagers.forEach { lm -> values["${lm.node}.${lm.key}"] = lm.initialJson() }
        outputs = emptyList()
        outputsTotal = 0
        outputsMore = false
        inspireStore.disabled = true
        inspireStore.loadedOnce = true
        tab = Tab.Home
        status = "已进入体验模式，可自由试用全部界面"
    }

    fun exitDemoToConnect() {
        demoMode = false
        connected = false
        form = null
        workflows = emptyList()
        sys = null
        status = ""
    }

    fun loadWorkflows() {
        if (!connected || demoMode) return
        loadingList = true
        listError = ""
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                Api.get(session.base, "/api/v1/workflows", session.token, 20000, session.insecure)
            }
            loadingList = false
            if (r.ok) {
                val list = WorkflowItem.list(r.json()?.optJSONArray("items"))
                workflows = list.sortedByDescending { it.usable }
            } else {
                listError = "加载失败：${r.body.take(100)}"
            }
        }
    }

    fun renameWorkflow(wf: WorkflowItem, newName: String) {
        scope.launch {
            val payload = JSONObject()
                .put("id", wf.id)
                .put("name", newName)
                .toString()
            val r = withContext(Dispatchers.IO) {
                Api.post(session.base, "/api/v1/workflows/rename", session.token, payload, 20000, session.insecure)
            }
            val j = r.json()
            if (r.ok && j?.optBoolean("ok", false) == true) {
                val resolved = j.optString("name").ifBlank { newName.ifBlank { wf.name } }
                if (form?.id == wf.id) {
                    form = form?.copy(title = resolved)
                }
                status = if (newName.isBlank()) "已恢复自动名称" else "已重命名为「$resolved」"
                loadWorkflows()
            } else {
                status = "重命名失败：${(j?.optString("msg") ?: r.body).take(40)}"
            }
        }
    }

    fun deleteWorkflow(wf: WorkflowItem) {
        scope.launch {
            val payload = JSONObject().put("id", wf.id).toString()
            val r = withContext(Dispatchers.IO) {
                Api.post(session.base, "/api/v1/workflows/delete", session.token, payload, 20000, session.insecure)
            }
            val j = r.json()
            if (r.ok && j?.optBoolean("ok", false) == true) {
                if (selectedId == wf.id) {
                    selectedId = ""
                    form = null
                    values.clear()
                }
                prefs.edit().remove("draft|${wf.id}").apply()
                status = "已删除预设"
                loadWorkflows()
            } else {
                status = "删除失败：${(j?.optString("msg") ?: r.body).take(40)}"
            }
        }
    }

    fun loadSystem() {
        if (!connected || demoMode) return
        loadingSys = true
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                Api.get(session.base, "/api/v1/system", session.token, 15000, session.insecure)
            }
            loadingSys = false
            sys = r.json()
        }
    }

    var draftJob by remember { mutableStateOf<Job?>(null) }

    fun persistDraft() {
        val id = form?.id ?: return
        if (id.isBlank()) return
        draftJob?.cancel()
        val o = JSONObject(values.toMap())
        draftJob = scope.launch {
            delay(500)
            prefs.edit().putString("draft|$id", o.toString()).apply()
        }
    }

    fun restoreDraft(id: String, announce: Boolean = true) {
        val raw = prefs.getString("draft|$id", null) ?: return
        try {
            val o = JSONObject(raw)
            o.keys().forEach { k -> values[k] = o.optString(k) }
            if (announce) status = "已恢复上次修改"
        } catch (_: Exception) {
        }
    }

    fun loadBackend() {
        if (!connected || demoMode) return
        loadingSys = true
        scope.launch {
            val (a, b, c) = coroutineScope {
                val da = async(Dispatchers.IO) {
                    Api.get(session.base, "/api/v1/system", session.token, 15000, session.insecure)
                }
                val db = async(Dispatchers.IO) {
                    Api.get(session.base, "/api/v1/queue", session.token, 15000, session.insecure)
                }
                val dc = async(Dispatchers.IO) {
                    Api.get(session.base, "/api/v1/jobs", session.token, 25000, session.insecure)
                }
                Triple(da.await(), db.await(), dc.await())
            }
            loadingSys = false
            a.json()?.let { sys = it }
            b.json()?.let { queueJson = it }
            c.json()?.let { jobsJson = it }
        }
    }

    fun cancelJob(id: String) {
        scope.launch {
            val body = "{}"
            withContext(Dispatchers.IO) {
                Api.post(session.base, "/api/v1/job/$id/cancel", session.token, body, 15000, session.insecure)
            }
            JobMonitor.onCancelRequested()
            status = "已请求取消"
            loadBackend()
        }
    }

    var refreshAfterViewer by remember { mutableStateOf(false) }
    fun loadOutputs(reset: Boolean = true, mine: Boolean = mineOnly) {
        if (!connected || demoMode) return
        if (reset && viewing != null) {
            refreshAfterViewer = true
            return
        }
        if (reset) refreshAfterViewer = false
        val myGen = if (reset) {
            outputsError = ""
            loadingOutputs = true
            loadingMore = false
            ++outputsGen
        } else {
            // 上拉加载下一页：没有更多或正在加载就忽略
            if (loadingMore || !outputsMore) return
            loadingMore = true
            outputsGen
        }
        scope.launch {
            val off = if (reset) 0 else outputs.size
            val r = withContext(Dispatchers.IO) {
                Api.get(
                    session.base,
                    "/api/v1/outputs?n=60&o=$off&mine=${if (mine) 1 else 0}",
                    session.token, 30000, session.insecure
                )
            }
            // 切换「仅本App / 全部」时忽略已过期的慢请求回包
            if (myGen != outputsGen) return@launch
            if (reset) loadingOutputs = false else loadingMore = false
            if (r.ok) {
                val j = r.json()
                val got = OutputItem.list(j)
                val total = j?.optInt("total", 0) ?: 0
                outputs = if (reset) got else {
                    val seen = outputs.map { it.path }.toHashSet()
                    outputs + got.filter { it.path !in seen }
                }
                outputsTotal = if (total > 0) total else outputs.size
                outputsMore = outputs.size < outputsTotal && got.isNotEmpty()
                outputsError = ""
            } else {
                if (reset) {
                    outputsError = "加载失败（${r.code}）：${r.body.take(80)}"
                }
            }
        }
    }

    LaunchedEffect(viewing, refreshAfterViewer) {
        if (viewing == null && refreshAfterViewer) loadOutputs()
    }

    fun seedValues(f: FormData) {
        values.clear()
        fun put(field: Field) {
            values["${field.node}.${field.key}"] = field.value
        }
        f.loaders.forEach(::put)
        f.texts.forEach(::put)
        f.groups.forEach { g -> g.items.forEach(::put) }
        f.loras.forEach { l ->
            values["${l.node}.${l.key}"] = l.name
            values["${l.node}.${l.strengthKey}"] = l.strength
        }
    }

    fun openById(id: String, keepDraft: Boolean = true, switchToParams: Boolean = true) {
        if (demoMode) {
            val df = buildDemoForm(id)
            selectedId = df.id
            form = df
            seedValues(df)
            if (switchToParams) tab = Tab.Params
            return
        }
        selectedId = id
        loadingForm = true
        if (switchToParams) status = ""
        scope.launch {
            val encId = id.split("/").joinToString("/") {
                java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20")
            }
            val r = withContext(Dispatchers.IO) {
                Api.get(session.base, "/api/v1/workflows/$encId", session.token, 30000, session.insecure)
            }
            loadingForm = false
            val j = r.json()
            if (r.ok && j != null && j.optBoolean("ok", false)) {
                try {
                    val f = FormData.parse(j)
                    form = f
                    seedValues(f)
                    prefs.edit().putString("lastPresetId", id).apply()
                    if (keepDraft) {
                        restoreDraft(id, announce = switchToParams)
                    } else {
                        // 用此图参数：这张图是唯一来源。
                        // 预设按「图结构」去重，同结构共用一个草稿键，
                        // 不在这里清掉，之前存的草稿会把刚读出来的参数盖回去。
                        prefs.edit().remove("draft|" + id).apply()
                        status = "已套用这张图的参数"
                    }
                    if (switchToParams) tab = Tab.Params
                } catch (e: Exception) {
                    if (switchToParams) {
                        status = "工作流解析失败：${e.message?.take(60) ?: "未知错误"}"
                        listError = status
                    }
                }
            } else {
                if (switchToParams) {
                    status = (j?.optString("msg") ?: "").ifBlank { "打不开这个工作流" }
                    if (status.isNotBlank()) listError = status
                }
            }
        }
    }

    fun openWorkflow(w: WorkflowItem) = openById(w.id)

    fun useImageParams(item: OutputItem, after: () -> Unit) {
        status = "读取图片参数…"
        scope.launch {
            val payload = JSONObject().put("p", item.path).toString()
            val r = withContext(Dispatchers.IO) {
                Api.post(session.base, "/api/v1/from-image", session.token, payload, 60000, session.insecure)
            }
            val j = r.json()
            if (j?.optBoolean("ok", false) == true) {
                val h = j.optString("hash")
                after()
                if (h.isNotBlank()) openById(h, keepDraft = false)
            } else {
                status = j?.optString("msg") ?: "这张图没有工作流信息"
            }
        }
    }

    fun applyFormJson(obj: JSONObject?, newId: String, msg: String) {
        if (obj == null || !obj.optBoolean("ok", false)) return
        try {
            var f = FormData.parse(obj)
            // 老版本网关不回 form.id：用外层的新预设号兜底，
            // 否则 form.id 变空串，下一次增删会回落到「最近一条历史任务」
            if (f.id.isBlank() && newId.isNotBlank()) f = f.copy(id = newId)
            form = f
            seedValues(f)          // 回包已包含页面上的改动，以它为准
            status = msg
            tab = Tab.Params
            persistDraft()
        } catch (e: Exception) {
            status = "表单刷新失败：${e.message?.take(60) ?: "未知错误"}"
        }
    }

    fun addLora(name: String) {
        val f = form ?: return
        loraBusy = true
        status = "正在添加 LoRA…"
        scope.launch {
            // 带上页面上所有改动：服务端先写进 prompt 再插 LoRA，回包即最新状态
            val payload = try {
                JSONObject(buildPayload(f, values))
                    .put("name", name)
                    .put("strength_model", 1.0)
                    .toString()
            } catch (e: Exception) {
                loraBusy = false
                status = "构建参数失败：" + (e.message ?: "未知错误").take(40)
                return@launch
            }
            val r = withContext(Dispatchers.IO) {
                Api.post(session.base, "/api/v1/lora/add", session.token, payload, 60000, session.insecure)
            }
            loraBusy = false
            val j = r.json()
            if (j?.optBoolean("ok", false) == true) {
                applyFormJson(j.optJSONObject("form"), j.optString("id"), "已添加 LoRA")
            } else {
                status = "添加失败：${(j?.optString("msg") ?: r.body).take(50)}"
            }
        }
    }

    fun removeLora(node: String, slot: String = "lora_name") {
        val f = form ?: return
        loraBusy = true
        status = "正在删除 LoRA…"
        scope.launch {
            val payload = try {
                JSONObject(buildPayload(f, values))
                    .put("node", node)
                    .put("slot", slot)
                    .toString()
            } catch (e: Exception) {
                loraBusy = false
                status = "构建参数失败：" + (e.message ?: "未知错误").take(40)
                return@launch
            }
            val r = withContext(Dispatchers.IO) {
                Api.post(session.base, "/api/v1/lora/remove", session.token, payload, 60000, session.insecure)
            }
            loraBusy = false
            val j = r.json()
            if (j?.optBoolean("ok", false) == true) {
                applyFormJson(j.optJSONObject("form"), j.optString("id"), "已删除 LoRA")
            } else {
                status = "删除失败：${(j?.optString("msg") ?: r.body).take(50)}"
            }
        }
    }

    LaunchedEffect(jobActive, jobState.startAt) {
        if (jobActive) {
            val startAt = if (jobState.startAt > 0L) jobState.startAt else System.currentTimeMillis()
            while (jobActive) {
                elapsed = (((System.currentTimeMillis() - startAt).coerceAtLeast(0L)) / 1000L).toInt()
                delay(1000)
            }
        }
    }

    LaunchedEffect(jobState.doneSeq) {
        if (jobState.doneSeq > 0) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            status = ""
            loadOutputs(reset = true)
            loadBackend()
        }
    }

    LaunchedEffect(jobState.failSeq) {
        if (jobState.failSeq > 0) {
            status = jobState.status.ifBlank { "生成失败" }
            loadBackend()
        }
    }

    // 1. 首次启动（已有保存 Token）或刚连接成功时，自动拉取首页主机状态、队列、出图与工作流
    LaunchedEffect(connected) {
        if (connected) {
            if (!demoMode) JobMonitor.restore(ctx, session.base, session.token, session.insecure)
            lastHomeRefreshAt = System.currentTimeMillis()
            loadBackend()
            loadOutputs(reset = true)
            loadWorkflows()
        }
    }

    // 2. 自动预加载上次使用（或最新）的工作流，让首页/参数/画廊随时就绪
    LaunchedEffect(workflows, connected) {
        if (!connected || form != null || selectedId.isNotBlank() || loadingForm) return@LaunchedEffect
        val usableList = workflows.filter { it.usable }
        if (usableList.isEmpty()) return@LaunchedEffect
        val lastId = prefs.getString("lastPresetId", "") ?: ""
        val target = usableList.firstOrNull { it.id == lastId } ?: usableList.first()
        openById(target.id, keepDraft = true, switchToParams = false)
    }

    // 2b. 切回首页 / 结果页时自动补拉或按需刷新
    LaunchedEffect(tab, connected) {
        if (!connected) return@LaunchedEffect
        when (tab) {
            Tab.Home -> {
                val now = System.currentTimeMillis()
                if (workflows.isEmpty() && !loadingList) {
                    lastHomeRefreshAt = now
                    loadWorkflows()
                    loadBackend()
                } else if (now - lastHomeRefreshAt > 4000L) {
                    lastHomeRefreshAt = now
                    loadBackend()
                }
                if (outputs.isEmpty() && !loadingOutputs) loadOutputs(reset = true)
            }
            Tab.Results -> if (outputs.isEmpty() && !loadingOutputs) loadOutputs(reset = true)
            else -> {}
        }
    }

    // 3. 从后台切回 App（ON_RESUME）：立即唤醒任务轮询，并刷新后台状态与当前页数据
    DisposableEffect(lifecycleOwner, connected) {
        var wasPaused = false
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> wasPaused = true
                Lifecycle.Event.ON_RESUME -> {
                    if (wasPaused && connected) {
                        wasPaused = false
                        if (!demoMode) JobMonitor.restore(ctx, session.base, session.token, session.insecure)
                        lastHomeRefreshAt = System.currentTimeMillis()
                        loadBackend()
                        when (tab) {
                            Tab.Home -> {
                                loadWorkflows()
                                loadOutputs(reset = true)
                            }
                            Tab.Results -> loadOutputs(reset = true)
                            else -> {}
                        }
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    fun saveOutput(item: OutputItem) {
        scope.launch {
            status = "保存中…"
            val bmp = withContext(Dispatchers.IO) {
                com.fly.comfymobile.net.Images.load(
                    session.base, session.token, session.insecure, item.path, null
                )
            }
            if (bmp == null) {
                status = "保存失败：图片读取不到"
                return@launch
            }
            val msg = com.fly.comfymobile.ui.saveImage(
                ctx, bmp, item.path.substringAfterLast('/')
            )
            status = msg
        }
    }

    fun saveCharOutfit(item: TagItem, clear: Boolean) {
        scope.launch {
            val clothKey = form?.texts?.firstOrNull { it.key == "clothing_tags" }
            val cloth = if (clear) "" else (clothKey?.let {
                values["${it.node}.${it.key}"] ?: it.value
            } ?: "")
            val body = JSONObject()
                .put("name", item.t).put("cp", "").put("tags", cloth).toString()
            val r = withContext(Dispatchers.IO) {
                Api.post(session.base, "/api/v1/char-outfit", session.token, body, 20000, session.insecure)
            }
            status = if (r.json()?.optBoolean("ok", false) == true) {
                if (clear) "已清除「${item.t}」的默认服装" else "已保存「${item.t}」的默认服装"
            } else "保存失败"
        }
    }

    fun deleteOutput(item: OutputItem) {
        scope.launch {
            val payload = JSONObject().put("p", item.path).toString()
            val r = withContext(Dispatchers.IO) {
                Api.post(session.base, "/api/v1/delete", session.token, payload, 30000, session.insecure)
            }
            val j = r.json()
            if (j?.optBoolean("ok", false) == true) {
                if (doneImage == item.path) JobMonitor.dismissDone()
                viewing = null
                status = "已删除"
                loadOutputs()
            } else {
                status = "删除失败：${(j?.optString("msg") ?: r.body).take(40)}"
            }
        }
    }

    fun watchJob(id: String) {
        elapsed = 0
        JobMonitor.start(ctx, session.base, session.token, session.insecure, id)
    }

    fun rerunJob(id: String) {
        status = "重跑中…"
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                Api.post(session.base, "/api/v1/job/$id/rerun", session.token, "{}", 40000, session.insecure)
            }
            val j = r.json()
            if (j?.optBoolean("ok", false) == true) {
                status = "已提交重跑"
                val pid = j.optString("prompt_id")
                if (pid.isNotBlank()) {
                    tab = Tab.Params
                    watchJob(pid)
                }
            } else {
                status = "重跑失败：${(j?.optString("msg") ?: r.body).take(60)}"
            }
            loadBackend()
        }
    }

    var batchReport by remember { mutableStateOf("") }
    fun submit(plan: BatchPlan = BatchPlan()) {
        if (submitting) return
        if (demoMode) {
            status = "当前为体验模式，点顶部「连接电脑」即可真实出图"
            return
        }
        val f = form ?: return
        val base = session.base
        val token = session.token
        val insecure = session.insecure
        val snapshot = values.toMap()
        val seeds = f.groups.flatMap { it.items }.filter { it.key == "seed" || it.key == "noise_seed" }
            .map { "${it.node}.${it.key}" }
        submitting = true
        status = "提交中…"
        scope.launch {
            var sent = 0
            try {
                val variants = plan.variants(snapshot, seeds)
                for (variant in variants) {
                    if (base != session.base || token != session.token) break
                    status = "提交中 · ${sent + 1} / ${variants.size}"
                    val r = withContext(Dispatchers.IO) {
                        val payload = buildPayload(f, variant, plan.firstSeed == null)
                        Api.post(base, "/api/v1/jobs", token, payload, 60000, insecure)
                    }
                    val j = r.json()
                    val pid = j?.optString("prompt_id").orEmpty()
                    if (!r.ok || j?.optBoolean("ok") != true || pid.isBlank() || pid == "null") {
                        val error = j?.optJSONArray("field_errors")?.optJSONObject(0)
                        val reason = error?.let { "${it.optString("key")} ${it.optString("msg")}" }
                            ?: j?.optString("msg")?.takeIf { it.isNotBlank() }
                            ?: r.body.ifBlank { "未收到任务编号，请先检查队列" }
                        batchReport = "已确认 $sent / ${variants.size} 个任务，停止提交。\n" + reason.take(180)
                        status = "提交中断"
                        return@launch
                    }
                    sent++
                    JobMonitor.start(ctx, base, token, insecure, pid)
                }
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                status = "已提交 $sent 个任务"
                if (variants.size > 1) batchReport = "已确认 $sent / ${variants.size} 个任务，可在后台面板查看队列。"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                batchReport = "已确认 $sent 个任务，提交中断。" + (e.message ?: "").take(100)
            } finally {
                submitting = false
            }
        }
    }

    if (batchReport.isNotEmpty()) {
        androidx.compose.material3.AlertDialog(onDismissRequest = { batchReport = "" },
            text = { Text(batchReport) },
            confirmButton = { androidx.compose.material3.TextButton({ batchReport = "" }) { Text("知道了") } })
    }

    BackHandler(enabled = tab != Tab.Home) { tab = Tab.Home }

    if (!connected) {
        if (!onboardingDone) {
            OnboardingScreen(
                onFinish = {
                    onboardingDone = true
                    prefs.edit().putBoolean("onboarding_done", true).apply()
                },
                onSkipToDemo = { enterDemoMode() }
            )
            return
        }
        ConnectScreen(
            initialBase = session.base,
            initialToken = session.token,
            initialInsecure = session.insecure,
            initialNotice = deepLinkNotice,
            savedServers = savedServers,
            onRemoveSaved = { target ->
                val next = savedServers.filterNot { it.base == target.base }
                savedServers = next
                saveServerHistory(prefs, next)
            },
            onShowGuide = { onboardingDone = false },
            onSkipToDemo = { enterDemoMode() },
            onConnected = { b, t, ins ->
                demoMode = false
                session.base = b
                session.token = t
                session.insecure = ins
                prefs.edit().putString("base", b).putString("token", t)
                    .putBoolean("insecure", ins)
                    .putBoolean("was_connected", true)
                    .putBoolean("onboarding_done", true).apply()
                val next = (listOf(SavedServer(b, t, ins)) + savedServers.filterNot { it.base == b }).take(3)
                savedServers = next
                saveServerHistory(prefs, next)
                connected = true
            }
        )
        return
    }

    var toast by remember { mutableStateOf("") }
    // 提示条：status 和 jobActive 一起当 key。
    // 只监听 status 的老写法有个洞：提交成功后 status 立刻换成「已提交 · 等待出图…」，
    // 同一帧 jobActive 也变成 true，旧协程被取消却没清 toast，
    // 于是「提交中…」就永远挂在屏幕上了。
    LaunchedEffect(status, jobActive) {
        if (status.isBlank() || jobActive) {
            toast = ""
            return@LaunchedEffect
        }
        toast = status
        delay(2600)
        toast = ""
    }

    val activeWf = workflows.firstOrNull { it.id == selectedId }
    val activeWfTitle = form?.title?.ifBlank { null }
        ?: activeWf?.name?.ifBlank { null }
        ?: ""
    val title = when (tab) {
        Tab.Home -> BuildConfig.APP_NAME
        Tab.Params -> activeWfTitle.ifBlank { "参数" }
        Tab.Results -> "结果"
        Tab.Inspire -> "灵感画廊"
    }
    val subtitle = when (tab) {
        Tab.Home -> ""
        Tab.Params -> if (form == null) "点此选择工作流"
        else buildList {
            val sid = (form?.id ?: selectedId).removePrefix("userdata/").take(6)
            if (sid.isNotBlank()) add("#$sid")
            activeWf?.nodes?.takeIf { it > 0 }?.let { add("$it 节点") }
        }.joinToString(" · ")
        Tab.Results -> if (loadingOutputs) "加载中…"
        else "共 ${if (outputsTotal > 0) outputsTotal else outputs.size} 张" +
            (if (outputs.size < outputsTotal) " · 已加载 ${outputs.size}" else "") +
            (if (mineOnly) " · 仅本 App" else " · 全部")
        Tab.Inspire -> ""
    }

    val capField = form?.texts?.firstOrNull { it.group.contains("caption") }
    val capText = capField?.let { values["${it.node}.${it.key}"] ?: it.value } ?: ""
    val charField = form?.texts?.firstOrNull { it.key == "character_tags" }
    val charVal = charField?.let { values["${it.node}.${it.key}"] ?: it.value } ?: ""
    val clothField = form?.texts?.firstOrNull { it.key == "clothing_tags" }
    val clothVal = clothField?.let { values["${it.node}.${it.key}"] ?: it.value } ?: ""
    val sigKey = "capsig|" + (form?.id ?: "")
    val curSig = (charVal + "|" + clothVal).trim()
    val storedSig = prefs.getString(sigKey, null)
    val captionStale = capText.isNotBlank() && charVal.isNotBlank() && (
        (storedSig != null && storedSig != curSig) ||
            (storedSig == null && !capText.contains(charVal.substringBefore(" ").trim(), true))
        )

    val qRun = queueJson?.optInt("running_n") ?: (sys?.optInt("queue_running") ?: 0)
    val qPend = queueJson?.optInt("pending_n") ?: (sys?.optInt("queue_pending") ?: 0)
    val queueBadge = when {
        qRun > 0 && qPend > 0 -> "运行 $qRun · 等 $qPend"
        qRun > 0 -> "运行中 $qRun"
        qPend > 0 -> "排队 $qPend"
        sys?.optString("comfy") == "online" -> "空闲"
        else -> ""
    }
    val themeLabel = when (themeMode) {
        "dark" -> "深色"
        "light" -> "浅色"
        else -> "跟随系统"
    }
    val hostShort = session.base.removePrefix("https://").removePrefix("http://").trimEnd('/')

    AppShell(
        current = tab,
        onTab = { t ->
            tab = t
        },
        toast = toast,
        drawer = {
            DrawerHeader(
                online = sys?.optString("comfy") == "online",
                subtitle = sys?.let { "ComfyUI " + it.optString("version") } ?: "未连接",
                hostLabel = hostShort,
                versionLabel = "v" + BuildConfig.VERSION_NAME
            )

            DrawerGroup("快捷", first = true)
            val curNodes = workflows.firstOrNull { it.id == selectedId }?.nodes ?: 0
            DrawerRow(
                DrawerIcons.Switch, "切换工作流",
                trailing = if (workflows.isNotEmpty()) "${workflows.size} 套" else "",
                index = 0
            ) { workflowPickerOpen = true }
            DrawerRow(
                DrawerIcons.Structure, "工作流结构",
                enabled = form != null,
                trailing = if (curNodes > 0) "$curNodes 节点" else "",
                index = 1
            ) { graphOpen = true }
            DrawerRow(
                DrawerIcons.Backend, "队列与状态",
                trailing = queueBadge,
                trailingTint = if (qRun > 0) Palette.gold() else if (queueBadge == "空闲") Palette.foam() else null,
                index = 1
            ) { backendOpen = true; loadBackend() }
            DrawerRow(
                DrawerIcons.Web, "原生 ComfyUI",
                index = 2
            ) {
                val i = android.content.Intent(ctx, ComfyWebActivity::class.java)
                i.putExtra("base", session.base)
                i.putExtra("token", session.token)
                i.putExtra("insecure", session.insecure)
                ctx.startActivity(i)
            }

            DrawerGroup("偏好")
            DrawerRow(
                DrawerIcons.Theme, "深浅主题",
                trailing = themeLabel,
                trailingTint = MaterialTheme.colorScheme.primary,
                closeOnClick = false,
                index = 3
            ) {
                val next = when (themeMode) {
                    "system" -> "dark"
                    "dark" -> "light"
                    else -> "system"
                }
                onTheme(next)
            }
            DrawerRow(
                if (revealNsfw) DrawerIcons.Blur else DrawerIcons.BlurOff,
                "NSFW 模糊",
                trailing = if (revealNsfw) "已关闭" else "已开启",
                trailingTint = if (revealNsfw) null else MaterialTheme.colorScheme.primary,
                closeOnClick = false,
                index = 4
            ) {
                revealNsfw = !revealNsfw
                prefs.edit().putBoolean("revealNsfw", revealNsfw).apply()
            }
            DrawerRow(
                DrawerIcons.Settings, "更多设置",
                index = 5
            ) { settingsOpen = true }

            DrawerGroup("维护")
            DrawerRow(
                DrawerIcons.Reconnect, if (demoMode) "连接我的电脑" else "重新连接",
                index = 6
            ) {
                exitDemoToConnect()
            }
            DrawerRow(
                DrawerIcons.Clear, "清空当前草稿",
                enabled = form != null,
                tint = MaterialTheme.colorScheme.error,
                index = 7
            ) { confirmClearDraft = true }
        },
        topOverlay = {
            if (demoMode) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { exitDemoToConnect() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "离线体验模式 · 仅预览界面与交互",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            "去连接电脑 →",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        },
        statusBar = {
            if (jobActive || doneImage != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        ),
                        shadowElevation = 6.dp,
                        onClick = { graphOpen = true }
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val img = doneImage
                                if (img != null) {
                                    AsyncThumb(
                                        base = session.base, token = session.token,
                                        insecure = session.insecure, path = img,
                                        thumb = 300,
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                viewing = outputs.firstOrNull { it.path == img }
                                                    ?: OutputItem(img, 0, 0, false)
                                            }
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = Palette.foam(),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                "生成完成",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                        }
                                        Text(
                                            "用时 " + formatElapsed(finalElapsed) + " · 点缩略图查看",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    IconButton(onClick = { JobMonitor.dismissDone() }) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "关闭",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    val liveBmp = jobState.previewBitmap
                                    if (liveBmp != null) {
                                        androidx.compose.foundation.Image(
                                            bitmap = liveBmp.asImageBitmap(),
                                            contentDescription = "实时预览",
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { previewZoomOpen = true }
                                        )
                                    } else {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.5.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            "正在生成…",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        // 采样进度直接显示，不用点开拓扑图
                                        val stepHint = when {
                                            jobMax > 0 -> " · " + jobValue + "/" + jobMax
                                            jobExecuted > 0 -> " · 已完成 " + jobExecuted + " 个节点"
                                            else -> ""
                                        }
                                        Text(
                                            jobState.status.ifBlank { "等待中" } + stepHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    StatusBadge(
                                        text = if (jobMax > 0)
                                            (jobValue * 100 / jobMax).toString() + "% · " +
                                                formatElapsed(elapsed)
                                        else formatElapsed(elapsed),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    IconButton(
                                        onClick = {
                                            if (currentJobId.isNotBlank()) cancelJob(currentJobId)
                                        }
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "取消任务",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                            if (jobActive && doneImage == null) {
                                val frac by animateFloatAsState(
                                    targetValue = if (jobMax > 0)
                                        (jobValue.toFloat() / jobMax).coerceIn(0f, 1f) else 0f,
                                    animationSpec = tween(400),
                                    label = "jobBar"
                                )
                                if (jobMax > 0) {
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        modifier = Modifier.fillMaxWidth().height(3.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth().height(3.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        title = title,
        subtitle = subtitle,
        onTitleClick = if (tab == Tab.Params) ({ workflowPickerOpen = true }) else null,
        actions = {
            if (tab == Tab.Home) {
                val comfyOn = sys?.optString("comfy") == "online"
                val dotColor = when {
                    sys == null && loadingSys -> MaterialTheme.colorScheme.primary
                    !comfyOn -> MaterialTheme.colorScheme.error
                    qRun > 0 || jobActive -> Palette.gold()
                    else -> Palette.foam()
                }
                val chipLabel = when {
                    sys == null && loadingSys -> "连接中"
                    !comfyOn -> "离线"
                    qRun > 0 || jobActive -> "运行中"
                    else -> "在线"
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = Palette.cardBorder(alpha = 0.65f),
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            if (comfyOn) {
                                backendOpen = true
                                loadBackend()
                            } else {
                                loadBackend()
                                loadWorkflows()
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(dotColor, CircleShape)
                        )
                        Text(
                            chipLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (tab == Tab.Params && form != null) {
                IconButton(
                    onClick = {
                        val f = form ?: return@IconButton
                        seedValues(f)
                        f.id.takeIf { it.isNotBlank() }?.let {
                            prefs.edit().remove("draft|$it").apply()
                        }
                        status = "已恢复模板值"
                    }
                ) {
                    Icon(
                        Icons.Rounded.RestartAlt,
                        contentDescription = "重置参数",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (tab == Tab.Results) {
                FilterChip(
                    selected = mineOnly,
                    onClick = {
                        val next = !mineOnly
                        mineOnly = next
                        prefs.edit().putBoolean("mineOnly", next).apply()
                        outputs = emptyList()
                        outputsTotal = 0
                        outputsMore = false
                        outputsError = ""
                        scope.launch { resultsGridState.scrollToItem(0) }
                        loadOutputs(reset = true, mine = next)
                    },
                    label = {
                        Text(
                            if (mineOnly) "仅本App" else "全部来源",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.FilterList,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }
    ) { _ ->
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                val shift = if (forward) 24 else -24
                (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                    slideInHorizontally(tween(180, easing = FastOutSlowInEasing)) { shift }) togetherWith
                    (fadeOut(tween(120, easing = FastOutSlowInEasing)) +
                        slideOutHorizontally(tween(120, easing = FastOutSlowInEasing)) { -shift / 2 })
            },
            label = "tab"
        ) { current ->
            when (current) {
                Tab.Home -> HomeScreen(
                    sys = sys,
                    activeWf = activeWf,
                    activeTitle = activeWfTitle,
                    form = form,
                    workflowsCount = workflows.size,
                    outputs = outputs,
                    outputsTotal = outputsTotal,
                    loadingOutputs = loadingOutputs,
                    revealNsfw = revealNsfw,
                    jobActive = jobActive,
                    jobValue = jobValue,
                    jobMax = jobMax,
                    previewBitmap = jobState.previewBitmap,
                    base = session.base,
                    token = session.token,
                    insecure = session.insecure,
                    onContinueCreate = {
                        if (form != null) tab = Tab.Params
                        else workflowPickerOpen = true
                    },
                    onSwitchWorkflow = { workflowPickerOpen = true },
                    onViewOutput = { viewing = it },
                    onUseImageParams = { item -> useImageParams(item) {} },
                    onOpenResults = { tab = Tab.Results },
                    onOpenAi = {
                        if (form != null) {
                            tab = Tab.Params
                            aiOpen = true
                        } else {
                            workflowPickerOpen = true
                        }
                    },
                    onOpenInspire = { tab = Tab.Inspire },
                    onOpenGraph = { if (form != null) graphOpen = true },
                    onOpenBackend = { backendOpen = true; loadBackend() },
                    onOpenWeb = {
                        val i = android.content.Intent(ctx, ComfyWebActivity::class.java)
                        i.putExtra("base", session.base)
                        i.putExtra("token", session.token)
                        i.putExtra("insecure", session.insecure)
                        ctx.startActivity(i)
                    }
                )

                Tab.Params -> {
                    val f = form
                    if (f == null) {
                        EmptyState(
                            title = if (loadingForm) "正在载入参数…" else "还没有选择工作流",
                            subtitle = if (loadingForm) "正在从网关拉取节点与表单配置"
                            else "点击下方按钮或顶部标题挑选一套工作流即可开始创作",
                            icon = Icons.Rounded.Tune,
                            mascotRes = R.drawable.mascot_portrait,
                            actionLabel = if (loadingForm) "" else "选择工作流",
                            onAction = if (loadingForm) null else ({ workflowPickerOpen = true })
                        )
                    } else {
                        ParamsScreen(
                            server = if (demoMode) "demo" else session.base,
                            onBatch = { submit(it) },
                            onApply = { snapshot ->
                                seedValues(f)
                                val managers = f.loraManagers.map { "${it.node}.${it.key}" }
                                values.putAll(snapshot.filterKeys { it in values || it in managers })
                                persistDraft()
                                status = "已套用收藏"
                            },
                            form = f,
                            values = values,
                            onChange = { k, v -> values[k] = v; persistDraft() },
                            onAddLora = { loraPicker = true },
                            onRemoveLora = { node, slot -> removeLora(node, slot) },
                            captionStale = captionStale,
                            onRewriteCaption = { aiOpen = true },
                            onReset = {
                                seedValues(f)
                                f.id.takeIf { it.isNotBlank() }?.let {
                                    prefs.edit().remove("draft|$it").apply()
                                }
                                status = "已恢复模板值"
                            },
                            onPickTag = { fld ->
                                tagTarget = fld
                            },
                            onTranslate = { fld ->
                                val k = "${fld.node}.${fld.key}"
                                val cur = values[k] ?: ""
                                if (cur.isBlank()) {
                                    status = "内容为空"
                                } else {
                                    translating = true
                                    status = "翻译中…"
                                    scope.launch {
                                        val payload = JSONObject().put("text", cur).toString()
                                        val r = withContext(Dispatchers.IO) {
                                            Api.post(session.base, "/api/v1/translate", session.token, payload, 60000, session.insecure)
                                        }
                                        translating = false
                                        val j = r.json()
                                        if (j?.optBoolean("ok", false) == true) {
                                            values[k] = j.optString("text")
                                            persistDraft()
                                            status = "已翻译"
                                        } else {
                                            status = "翻译失败：${(j?.optString("msg") ?: r.body).take(60)}"
                                        }
                                    }
                                }
                            },
                            onAiWrite = { aiOpen = true },
                            onGenerate = { submit() },
                            onGallery = { loadOutputs(); tab = Tab.Results },
                            submitting = submitting,
                            status = status,
                            listState = paramsListState
                        )
                    }
                }

                Tab.Results -> {
                    if (outputs.isEmpty() && !loadingOutputs && outputsError.isBlank()) {
                        EmptyState(
                            title = if (mineOnly) "本 App 还没有出图记录" else "还没有出图记录",
                            subtitle = if (mineOnly) "点右上角切到「全部来源」可查看网关端所有图片，或去参数页生成"
                            else "去「参数」页提交生成后，作品会自动出现在这里",
                            icon = Icons.Rounded.PhotoLibrary,
                            mascotRes = R.drawable.mascot_portrait,
                            actionLabel = if (mineOnly) "查看全部来源" else "刷新",
                            onAction = {
                                if (mineOnly) {
                                    mineOnly = false
                                    prefs.edit().putBoolean("mineOnly", false).apply()
                                    loadOutputs(reset = true, mine = false)
                                } else {
                                    loadOutputs(reset = true)
                                }
                            }
                        )
                    } else {
                        ResultsGrid(
                            base = session.base,
                            token = session.token,
                            insecure = session.insecure,
                            outputs = outputs,
                            refreshing = loadingOutputs,
                            hasMore = outputsMore,
                            loadingMore = loadingMore,
                            error = outputsError,
                            onLoadMore = { loadOutputs(false) },
                            onRefresh = { loadOutputs(reset = true) },
                            onOpen = { viewing = it },
                            onLongPress = { pressedItem = it },
                            revealNsfw = revealNsfw,
                            gridState = resultsGridState
                        )
                    }
                }

                Tab.Inspire -> InspirationScreen(
                    base = session.base,
                    token = session.token,
                    insecure = session.insecure,
                    onApplyFields = { fields, append ->
                        val applied = ArrayList<String>()
                        fields.forEach { (k, v) ->
                            val fld = form?.texts?.firstOrNull { it.key == k }
                            if (fld != null && v.isNotBlank()) {
                                val fk = "${fld.node}.${fld.key}"
                                val cur = values[fk] ?: fld.value
                                values[fk] = mergeTagText(cur, v, append)
                                applied.add(fld.label)
                            }
                        }
                        if (applied.isEmpty()) {
                            val fallback = form?.texts?.firstOrNull {
                                !it.group.contains("负面") && !it.group.contains("negative", true) && !it.derived
                            } ?: form?.texts?.firstOrNull {
                                !it.group.contains("负面") && !it.group.contains("negative", true)
                            }
                            val order = listOf(
                                "quality_prompt", "artist_tags", "character_tags",
                                "clothing_tags", "pose_tags", "background_tags", "extra_prompt"
                            )
                            val merged = order.mapNotNull { key -> fields[key]?.trim()?.takeIf { it.isNotEmpty() } }
                                .joinToString(", ")
                            if (fallback != null && merged.isNotBlank()) {
                                val fk = "${fallback.node}.${fallback.key}"
                                val cur = values[fk] ?: fallback.value
                                values[fk] = mergeTagText(cur, merged, append)
                                applied.add(fallback.label)
                                status = if (append) "已合并追加到「${fallback.label}」"
                                else "已合并套用到「${fallback.label}」"
                            } else {
                                status = "当前工作流没有可填充的字段"
                            }
                        } else {
                            val verb = if (append) "已追加" else "已套用"
                            status = "$verb：" + applied.joinToString("、") + "（${applied.size} 项）"
                        }
                        persistDraft()
                        tab = Tab.Params
                    },
                    onOpenImage = { zoomApiPath = it },
                    revealNsfw = revealNsfw,
                    tagSources = run {
                        val out = ArrayList<Pair<String, String>>()
                        form?.texts?.forEach { t ->
                            val group = t.group
                            if (group.contains("负面") || group.contains("negative")) return@forEach
                            if (group.contains("caption")) return@forEach
                            val v = (values["${t.node}.${t.key}"] ?: t.value).trim()
                            if (v.isBlank()) return@forEach
                            out.add(group to v)
                        }
                        out
                    },
                    history = (prefs.getString("galleryHistory", "") ?: "")
                        .split('\n').filter { it.isNotBlank() },
                    onHistoryChange = { list ->
                        prefs.edit().putString("galleryHistory", list.joinToString("\n")).apply()
                    },
                    initialOrder = prefs.getString("galleryOrder", "new") ?: "new",
                    initialRating = prefs.getString("galleryRating", "general") ?: "general",
                    onOrderChange = { v -> prefs.edit().putString("galleryOrder", v).apply() },
                    onRatingChange = { v -> prefs.edit().putString("galleryRating", v).apply() },
                    onOpenSettings = { settingsOpen = true },
                    store = inspireStore
                )
            }
        }
    }

    if (workflowPickerOpen) {
        WorkflowPickerSheet(
            items = workflows,
            selectedId = selectedId,
            loading = loadingList,
            error = listError,
            onOpen = { openWorkflow(it) },
            onRefresh = { loadWorkflows() },
            onRename = { wf, newName -> renameWorkflow(wf, newName) },
            onDelete = { wf -> deleteWorkflow(wf) },
            onDismiss = { workflowPickerOpen = false }
        )
    }

    tagTarget?.let { fld ->
        val mappedKind = tagKindOf(fld.key)
        val k = "${fld.node}.${fld.key}"
        TagPickerSheet(
            kind = mappedKind ?: "character",
            current = values[k] ?: "",
            base = session.base,
            token = session.token,
            insecure = session.insecure,
            onCharLongPress = { item -> charBind = item },
            onApply = { text ->
                values[k] = text
                persistDraft()
            },
            onDismiss = { tagTarget = null },
            allowKindSwitch = true
        )
    }

    charBind?.let { item ->
        AlertDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { charBind = null },
            title = { Text(item.t, style = MaterialTheme.typography.titleSmall, maxLines = 1) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "把「服装」栏当前内容存为该角色的默认服装，以后选中它时自动带上。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    MenuRow("保存当前服装", icon = Icons.Rounded.Checkroom) {
                        charBind = null
                        saveCharOutfit(item, false)
                    }
                    MenuRow("清除默认服装", icon = Icons.Rounded.DeleteOutline, danger = true) {
                        charBind = null
                        saveCharOutfit(item, true)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { charBind = null }) { Text("取消") }
            }
        )
    }

    if (confirmClearDraft) {
        AlertDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { confirmClearDraft = false },
            title = { Text("清空本地草稿？", style = MaterialTheme.typography.titleSmall) },
            text = { Text("当前工作流里你在 App 上做的修改会被重置为预设值。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearDraft = false
                    form?.id?.takeIf { it.isNotBlank() }?.let {
                        prefs.edit().remove("draft|$it").apply()
                        seedValues(form!!)
                        status = "草稿已清空"
                    }
                }) { Text("清空", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearDraft = false }) { Text("取消") }
            }
        )
    }

    if (zoomApiPath.isNotBlank()) {
        com.fly.comfymobile.ui.ApiImageOverlay(
            base = session.base,
            token = session.token,
            insecure = session.insecure,
            apiPath = zoomApiPath,
            onClose = { zoomApiPath = "" }
        )
    }

    AnimatedVisibility(
        visible = settingsOpen,
        enter = slideInHorizontally(
            initialOffsetX = { it }, animationSpec = tween(260)
        ) + fadeIn(),
        exit = slideOutHorizontally(
            targetOffsetX = { it }, animationSpec = tween(220)
        ) + fadeOut()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize().safeDrawingPadding()
        ) {
            com.fly.comfymobile.ui.SettingsScreen(
                base = session.base,
                token = session.token,
                insecure = session.insecure,
                themeMode = themeMode,
                onTheme = { onTheme(it) },
                revealNsfw = revealNsfw,
                onRevealNsfw = { v ->
                    revealNsfw = v
                    prefs.edit().putBoolean("revealNsfw", v).apply()
                },
                baseUrlLabel = if (demoMode) "离线体验模式（未连接电脑）" else session.base,
                onSwitchDomain = {
                    settingsOpen = false
                    exitDemoToConnect()
                },
                onOpenGuide = {
                    settingsOpen = false
                    guideOverlayOpen = true
                },
                onInspireSourceChanged = {
                    inspireStore.disabled = false
                    inspireStore.loadedOnce = false
                    inspireStore.reloadKey++
                },
                galleryRating = prefs.getString("galleryRating", "general") ?: "general",
                onGalleryRating = { v ->
                    prefs.edit().putString("galleryRating", v).apply()
                    inspireStore.rating = v
                },
                galleryOrder = prefs.getString("galleryOrder", "new") ?: "new",
                onGalleryOrder = { v ->
                    prefs.edit().putString("galleryOrder", v).apply()
                    inspireStore.order = v
                },
                onClose = { settingsOpen = false }
            )
        }
    }

    if (guideOverlayOpen) {
        BackHandler { guideOverlayOpen = false }
        OnboardingScreen(onFinish = { guideOverlayOpen = false })
    }

    val liveZoomBmp = jobState.previewBitmap
    if (previewZoomOpen && liveZoomBmp != null && jobActive) {
        BackHandler { previewZoomOpen = false }
        AlertDialog(
            onDismissRequest = { previewZoomOpen = false },
            confirmButton = {
                TextButton(onClick = { previewZoomOpen = false }) { Text("收起") }
            },
            title = {
                Text(
                    if (jobMax > 0) "实时预览 · $jobValue/$jobMax (${jobValue * 100 / jobMax}%)"
                    else "实时预览",
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                androidx.compose.foundation.Image(
                    bitmap = liveZoomBmp.asImageBitmap(),
                    contentDescription = "实时生成预览",
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            }
        )
    } else if (previewZoomOpen && !jobActive) {
        previewZoomOpen = false
    }

    BackHandler(enabled = backendOpen) { backendOpen = false }
    BackHandler(enabled = settingsOpen) { settingsOpen = false }
    BackHandler(enabled = graphOpen) { graphOpen = false }

    AnimatedVisibility(
        visible = backendOpen,
        enter = slideInHorizontally(
            initialOffsetX = { it }, animationSpec = tween(260)
        ) + fadeIn(),
        exit = slideOutHorizontally(
            targetOffsetX = { it }, animationSpec = tween(220)
        ) + fadeOut()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize().safeDrawingPadding()
        ) {
            BackendScreen(
                sys = sys,
                queue = queueJson,
                jobs = jobsJson,
                loading = loadingSys,
                onOpenWeb = {
                    val i = android.content.Intent(ctx, ComfyWebActivity::class.java)
                    i.putExtra("base", session.base)
                    i.putExtra("token", session.token)
                    i.putExtra("insecure", session.insecure)
                    ctx.startActivity(i)
                },
                onRefresh = { loadBackend() },
                onCancel = { cancelJob(it) },
                onRerun = { rerunJob(it) },
                onClose = { backendOpen = false }
            )
        }
    }

    if (graphOpen) {
        com.fly.comfymobile.ui.WorkflowGraphDialog(
            base = session.base,
            token = session.token,
            insecure = session.insecure,
            presetId = form?.id.orEmpty(),
            onDismiss = { graphOpen = false }
        )
    }

    if (aiOpen) {
        val f = form
        val targets = ArrayList<com.fly.comfymobile.ui.FillTarget>()
        f?.texts?.forEach { t ->
            val v = values["${t.node}.${t.key}"] ?: t.value
            val isNegative = t.group.contains("负面") || t.group.contains("negative")
            val isProse = !isNegative && (
                t.group.contains("caption") || t.group.contains("描述") || v.length > 120
                )
            if (isProse) {
                targets.add(
                    com.fly.comfymobile.ui.FillTarget(
                        "${t.group} · ${t.label}", t.node, t.key
                    )
                )
            }
        }
        f?.groups?.forEach { g ->
            g.items.forEach { it2 ->
                val v = values["${it2.node}.${it2.key}"] ?: it2.value
                if (it2.options == null && !it2.numeric && v.length >= 60) {
                    targets.add(
                        com.fly.comfymobile.ui.FillTarget(
                            "${g.title} · ${it2.label}", it2.node, it2.key
                        )
                    )
                }
            }
        }
        val tagKeys = listOf(
            "quality_prompt", "artist_tags", "character_tags",
            "clothing_tags", "pose_tags", "background_tags", "extra_prompt"
        )
        val hasSegmentedTags = f?.texts?.any { it.key in tagKeys } == true
        if (targets.isEmpty()) {
            f?.texts?.forEach { t ->
                val isNegative = t.group.contains("负面") || t.group.contains("negative", true)
                if (!isNegative) {
                    targets.add(
                        com.fly.comfymobile.ui.FillTarget(
                            "${t.group} · ${t.label}", t.node, t.key
                        )
                    )
                }
            }
        }
        val curTags = if (hasSegmentedTags) {
            values.filterKeys { k -> tagKeys.any { k.endsWith(".$it") } }
                .values.filter { it.isNotBlank() }
                .joinToString(", ")
        } else {
            f?.texts.orEmpty()
                .filter { !it.group.contains("负面") && !it.group.contains("negative", true) }
                .mapNotNull { t -> (values["${t.node}.${t.key}"] ?: t.value).trim().takeIf { it.isNotBlank() } }
                .joinToString(", ")
        }
        com.fly.comfymobile.ui.AiPromptDialog(
            base = session.base,
            token = session.token,
            insecure = session.insecure,
            presetId = f?.id.orEmpty(),
            currentTags = curTags,
            hasSegmentedTags = hasSegmentedTags,
            fieldsNow = tagKeys.associateWith { k ->
                val t = form?.texts?.firstOrNull { it.key == k }
                if (t == null) "" else (values["${t.node}.${t.key}"] ?: t.value)
            },
            targets = targets,
            recentKeys = (prefs.getString("ai_targets", "") ?: "")
                .split(",").filter { it.isNotBlank() },
            onFill = { t, text ->
                values["${t.node}.${t.key}"] = text
                val tid = "${t.node}.${t.key}"
                val prev = (prefs.getString("ai_targets", "") ?: "")
                    .split(",").filter { it.isNotBlank() && it != tid }
                val merged = (listOf(tid) + prev).take(5).joinToString(",")
                prefs.edit().putString("ai_targets", merged).apply()
                if (form?.texts?.firstOrNull { it.group.contains("caption") }?.let {
                        it.node == t.node && it.key == t.key
                    } == true) {
                    val cf = form?.texts?.firstOrNull { it.key == "character_tags" }
                    val clf = form?.texts?.firstOrNull { it.key == "clothing_tags" }
                    val cv = cf?.let { values["${it.node}.${it.key}"] ?: it.value } ?: ""
                    val clv = clf?.let { values["${it.node}.${it.key}"] ?: it.value } ?: ""
                    prefs.edit().putString("capsig|" + (form?.id ?: ""), (cv + "|" + clv).trim()).apply()
                }
                persistDraft()
                status = "已写入「${t.label}」"
            },
            onApplyAlign = { payload ->
                val changed = ArrayList<String>()
                payload.forEach { (k, v) ->
                    val t = form?.texts?.firstOrNull { it.key == k } ?: return@forEach
                    values["${t.node}.${t.key}"] = v
                    changed.add(t.label)
                    val clf = form?.texts?.firstOrNull { it.key == "clothing_tags" }
                    val cf = form?.texts?.firstOrNull { it.key == "character_tags" }
                    if (clf != null && cf != null) {
                        val cv = values["${cf.node}.${cf.key}"] ?: cf.value
                        val clv = values["${clf.node}.${clf.key}"] ?: clf.value
                        prefs.edit()
                            .putString("capsig|" + (form?.id ?: ""), (cv + "|" + clv).trim())
                            .apply()
                    }
                }
                persistDraft()
                status = if (changed.isEmpty()) "没有需要替换的字段"
                else "已替换：" + changed.joinToString("、")
            },
            onDismiss = { aiOpen = false }
        )
    }

    pressedItem?.let { item ->
        ModalBottomSheet(
            onDismissRequest = { pressedItem = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    item.path.substringAfterLast('/'),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                )
                MenuRow("查看大图", icon = Icons.Rounded.ZoomIn) {
                    pressedItem = null
                    viewing = item
                }
                MenuRow("用此图参数", icon = Icons.Rounded.Tune) {
                    pressedItem = null
                    useImageParams(item) { }
                }
                MenuRow("保存到相册", icon = Icons.Rounded.Download) {
                    pressedItem = null
                    saveOutput(item)
                }
                MenuRow("删除这张图", icon = Icons.Rounded.DeleteOutline, danger = true) {
                    pressedItem = null
                    deleteOutput(item)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (loraPicker) {
        val opts = form?.loraOptions ?: emptyList()
        var lq by remember { mutableStateOf("") }
        val shown = if (lq.isBlank()) opts else opts.filter { it.contains(lq, true) }
        // 直接全展开：半展开状态下上滑会走 Material3 的 fling 关层逻辑
        val loraSheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { loraPicker = false },
            sheetState = loraSheet,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .sheetScrollGuard()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("添加 LoRA", style = MaterialTheme.typography.titleMedium)
                    StatusBadge(
                        text = "${shown.size} 个可用",
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedTextField(
                    value = lq,
                    onValueChange = { lq = it },
                    placeholder = { Text("搜索 LoRA 名称…", style = MaterialTheme.typography.bodySmall) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (lq.isNotBlank()) {
                            IconButton(onClick = { lq = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "清除")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(shown.size) { i ->
                        val name = shown[i]
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = Palette.cardBorder(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    loraPicker = false
                                    addLora(name)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.AutoFixHigh,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = "添加",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    viewing?.let { it2 ->
        FullImageViewer(
            base = session.base,
            token = session.token,
            insecure = session.insecure,
            initial = it2,
            outputs = outputs,
            total = outputsTotal,
            onMore = { loadOutputs(reset = false) },
            revealNsfw = revealNsfw,
            onUseParams = { useImageParams(it) { viewing = null } },
            onDelete = { deleteOutput(it) },
            onClose = { viewing = null }
        )
    }
}

private fun mergeTagText(existing: String, incoming: String, append: Boolean): String {
    if (!append || existing.isBlank()) return incoming
    val seen = HashSet<String>()
    val out = ArrayList<String>()
    fun addFrom(raw: String) {
        raw.split(',', '，').forEach { part ->
            val t = part.trim()
            if (t.isNotEmpty()) {
                val key = t.lowercase()
                if (seen.add(key)) out.add(t)
            }
        }
    }
    addFrom(existing)
    addFrom(incoming)
    return out.joinToString(", ")
}

private fun buildPayload(form: FormData, values: Map<String, String>, randomSeed: Boolean = true): String {
    val numeric = HashSet<String>()
    fun mark(f: Field) {
        if (f.numeric) numeric.add("${f.node}.${f.key}")
    }
    form.groups.forEach { g -> g.items.forEach(::mark) }
    form.loaders.forEach(::mark)
    form.loras.forEach { l -> numeric.add("${l.node}.${l.strengthKey}") }

    val edits = JSONObject()
    values.forEach { (k, v) ->
        val idx = k.indexOf('.')
        if (idx <= 0) return@forEach
        val node = k.substring(0, idx)
        val key = k.substring(idx + 1)
        val obj = edits.optJSONObject(node) ?: JSONObject().also { edits.put(node, it) }
        when {
            numeric.contains(k) && v.toLongOrNull() != null -> obj.put(key, v.toLong())
            numeric.contains(k) -> {
                val d = v.toDoubleOrNull()
                if (d != null) obj.put(key, if (d % 1.0 == 0.0) d.toLong() else d)
                else obj.put(key, v)
            }
            v == "true" || v == "false" -> obj.put(key, v == "true")
            else -> obj.put(key, v)
        }
    }
    val body = JSONObject()
    body.put("preset", form.id.ifBlank { JSONObject.NULL })
    body.put("edits", edits)
    body.put("random_seed", randomSeed)
    return body.toString()
}

/** 秒数 → mm:ss */
private fun formatElapsed(sec: Int): String {
    val m = sec / 60
    val s = sec % 60
    return String.format("%02d:%02d", m, s)
}

@Composable
private fun MenuRow(
    text: String,
    icon: ImageVector? = null,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val contentColor = if (danger) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor
            )
        }
    }
}
