package com.fly.comfymobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.fly.comfymobile.BuildConfig
import com.fly.comfymobile.net.Api
import com.fly.comfymobile.net.Images
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private data class AiPreset(val label: String, val base: String, val model: String)

private val AI_PRESETS = listOf(
    AiPreset("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
    AiPreset("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
    AiPreset("Ollama", "http://127.0.0.1:11434/v1", "qwen2.5:7b"),
    AiPreset("硅基流动", "https://api.siliconflow.cn/v1", "Qwen/Qwen2.5-7B-Instruct"),
)

/** 设置：后端连接与自检 / 外观与隐私 / 灵感画廊 / 标签偏好 / AI 提示词服务 / 存储与关于 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    base: String,
    token: String,
    insecure: Boolean,
    themeMode: String,
    onTheme: (String) -> Unit,
    revealNsfw: Boolean,
    onRevealNsfw: (Boolean) -> Unit,
    galleryRating: String,
    onGalleryRating: (String) -> Unit,
    galleryOrder: String,
    onGalleryOrder: (String) -> Unit,
    baseUrlLabel: String = "",
    onSwitchDomain: (() -> Unit)? = null,
    onOpenGuide: (() -> Unit)? = null,
    onInspireSourceChanged: () -> Unit = {},
    onClose: () -> Unit
) {
    androidx.activity.compose.BackHandler { onClose() }
    val scope = rememberCoroutineScope()

    // --- 网关通用设置 & 自检 ---
    var loadingGw by remember { mutableStateOf(true) }
    var inspireSource by remember { mutableStateOf("off") }
    var httpProxy by remember { mutableStateOf("") }
    var artistPrefix by remember { mutableStateOf("auto") }
    var danbooruLogin by remember { mutableStateOf("") }
    var danbooruKey by remember { mutableStateOf("") }
    var showDanbooruKey by remember { mutableStateOf(false) }
    var danbooruKeySet by remember { mutableStateOf(false) }
    var danbooruKeyHint by remember { mutableStateOf("") }
    var savingInspire by remember { mutableStateOf(false) }
    var inspireMsg by remember { mutableStateOf("") }
    var artistMsg by remember { mutableStateOf("") }

    var diagOnline by remember { mutableStateOf(false) }
    var diagVer by remember { mutableStateOf("") }
    var diagOutOk by remember { mutableStateOf(false) }
    var diagTagMode by remember { mutableStateOf("builtin") }

    // --- AI 提示词服务 ---
    var provider by remember { mutableStateOf("custom") }
    var baseUrl by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf("") }
    var apiKeySet by remember { mutableStateOf(false) }
    var keyHint by remember { mutableStateOf("") }
    var using by remember { mutableStateOf("none") }
    var loadingAi by remember { mutableStateOf(true) }
    var savingAi by remember { mutableStateOf(false) }
    var testingAi by remember { mutableStateOf(false) }
    var aiMsg by remember { mutableStateOf("") }
    var aiMsgOk by remember { mutableStateOf(true) }

    // --- 缓存 ---
    var cacheBytes by remember { mutableStateOf(0L) }
    var cacheMsg by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        cacheBytes = withContext(Dispatchers.IO) { Images.diskCacheBytes() }
        launch {
            val r = withContext(Dispatchers.IO) {
                Api.get(base, "/api/v1/settings", token, 15000, insecure)
            }
            val j = r.json()
            if (j?.optBoolean("ok", false) == true) {
                inspireSource = j.optString("inspire_source").ifBlank { "off" }
                httpProxy = j.optString("http_proxy")
                artistPrefix = j.optString("artist_prefix").ifBlank { "auto" }
                danbooruLogin = j.optString("danbooru_login")
                danbooruKeySet = j.optBoolean("danbooru_key_set", false)
                danbooruKeyHint = j.optString("danbooru_key_hint")
                val diag = j.optJSONObject("diagnostics")
                if (diag != null) {
                    diagOnline = diag.optBoolean("comfy_online", false)
                    diagVer = diag.optString("comfy_version")
                    diagOutOk = diag.optBoolean("output_dir_ok", false)
                    diagTagMode = diag.optString("tag_mode").ifBlank { "builtin" }
                }
            }
            loadingGw = false
        }
        launch {
            val r = withContext(Dispatchers.IO) {
                Api.get(base, "/api/v1/ai/config", token, 15000, insecure)
            }
            val j = r.json()
            if (j?.optBoolean("ok", false) == true) {
                provider = j.optString("provider").ifBlank { "custom" }
                baseUrl = j.optString("base_url")
                model = j.optString("model")
                apiKeySet = j.optBoolean("api_key_set", false)
                keyHint = j.optString("api_key_hint")
                using = j.optString("using").ifBlank { "none" }
            }
            loadingAi = false
        }
    }

    fun saveInspireConfig(nextSource: String = inspireSource) {
        savingInspire = true
        inspireMsg = ""
        scope.launch {
            val body = JSONObject()
                .put("inspire_source", nextSource)
                .put("http_proxy", httpProxy.trim())
                .put("danbooru_login", danbooruLogin.trim())
                .apply {
                    if (danbooruKey.isNotBlank()) put("danbooru_api_key", danbooruKey.trim())
                }
                .toString()
            val r = withContext(Dispatchers.IO) {
                Api.post(base, "/api/v1/settings", token, body, 15000, insecure)
            }
            savingInspire = false
            val ok = r.json()?.optBoolean("ok", false) == true
            if (ok) {
                inspireSource = nextSource
                if (danbooruKey.isNotBlank()) {
                    danbooruKeySet = true
                    danbooruKey = ""
                }
                inspireMsg = "已保存图源设置"
                onInspireSourceChanged()
            } else {
                inspireMsg = "保存失败：${r.body.take(50)}"
            }
        }
    }

    fun saveArtistPrefix(next: String) {
        artistPrefix = next
        artistMsg = ""
        scope.launch {
            val body = JSONObject().put("artist_prefix", next).toString()
            val r = withContext(Dispatchers.IO) {
                Api.post(base, "/api/v1/settings", token, body, 12000, insecure)
            }
            artistMsg = if (r.json()?.optBoolean("ok", false) == true) "已生效"
            else "保存失败"
        }
    }

    fun saveAi() {
        if (baseUrl.isBlank() || model.isBlank()) {
            aiMsgOk = false
            aiMsg = "接口地址和模型名必填"
            return
        }
        savingAi = true
        aiMsg = ""
        scope.launch {
            val body = JSONObject()
                .put("provider", provider)
                .put("base_url", baseUrl.trim())
                .put("api_key", apiKey.trim())
                .put("model", model.trim())
                .toString()
            val r = withContext(Dispatchers.IO) {
                Api.post(base, "/api/v1/ai/config", token, body, 20000, insecure)
            }
            savingAi = false
            if (r.json()?.optBoolean("ok", false) == true) {
                apiKeySet = apiKeySet || apiKey.isNotBlank() || baseUrl.contains(":11434")
                apiKey = ""
                using = "app"
                aiMsgOk = true
                aiMsg = "已保存（AI 写词与翻译已就绪）"
            } else {
                aiMsgOk = false
                aiMsg = "保存失败：${r.body.take(50)}"
            }
        }
    }

    fun testAi() {
        testingAi = true
        aiMsg = ""
        scope.launch {
            val body = JSONObject().apply {
                if (baseUrl.isNotBlank() && model.isNotBlank()) {
                    put("provider", provider)
                    put("base_url", baseUrl.trim())
                    put("api_key", apiKey.trim())
                    put("model", model.trim())
                }
            }.toString()
            val r = withContext(Dispatchers.IO) {
                Api.post(base, "/api/v1/ai/test", token, body, 25000, insecure)
            }
            testingAi = false
            val j = r.json()
            aiMsgOk = j?.optBoolean("ok", false) == true
            aiMsg = j?.optString("msg")?.ifBlank { null }
                ?: if (aiMsgOk) "连接成功" else "测试失败：${r.body.take(80)}"
        }
    }

    ScreenScaffold(title = "设置", onBack = onClose) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            // ---------- 1. 后端连接与自检 ----------
            SectionCard(
                title = "后端连接",
                icon = Icons.Rounded.Dns
            ) {
                Text(
                    baseUrlLabel.ifBlank { "未连接" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!loadingGw) {
                    val diagParts = buildList {
                        add(if (diagOnline) "ComfyUI ${diagVer.ifBlank { "在线" }}" else "ComfyUI 离线")
                        add(if (diagOutOk) "输出目录已识别" else "输出目录未识别")
                        add(if (diagTagMode == "plugin") "完整标签库" else "内置精简标签库")
                    }.joinToString(" · ")
                    Text(
                        diagParts,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (diagOnline && diagOutOk) Palette.foam()
                        else MaterialTheme.colorScheme.error
                    )
                    if (!diagOutOk) {
                        Text(
                            "提示：若相册不显示历史图片，请在电脑端 gateway/.env 填写 COMFY_DIR 后重启网关。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (onSwitchDomain != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSwitchDomain() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.SyncAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "切换或重新连接网关",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // ---------- 2. 外观与隐私 ----------
            SectionCard(
                title = "外观与隐私",
                icon = Icons.Rounded.Palette
            ) {
                SegmentRow(
                    listOf("自动" to "system", "浅色" to "light", "深色" to "dark"),
                    themeMode, onTheme
                )
                ToggleRow("敏感图默认模糊", !revealNsfw) { onRevealNsfw(!it) }
            }

            // ---------- 3. 灵感画廊（默认关闭，自主选源） ----------
            SectionCard(
                title = "灵感画廊",
                subtitle = when (inspireSource) {
                    "safebooru" -> "当前图源：Safebooru（全年龄免账号）"
                    "danbooru" -> "当前图源：Danbooru"
                    else -> "当前状态：已关闭（不发外网请求）"
                },
                icon = Icons.Rounded.Collections
            ) {
                Text(
                    "图源选择",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SegmentRow(
                    listOf("关闭" to "off", "Safebooru" to "safebooru", "Danbooru" to "danbooru"),
                    inspireSource
                ) { picked ->
                    inspireSource = picked
                    if (picked == "off") {
                        saveInspireConfig("off")
                    }
                }

                if (inspireSource != "off") {
                    if (inspireSource == "danbooru") {
                        OutlinedTextField(
                            value = danbooruLogin,
                            onValueChange = { danbooruLogin = it },
                            label = { Text("Danbooru 用户名（可选）") },
                            placeholder = { Text("不填也能用，填后放宽限速与标签上限") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = danbooruKey,
                            onValueChange = { danbooruKey = it },
                            label = { Text("Danbooru API Key（可选）") },
                            placeholder = {
                                Text(if (danbooruKeySet) "已保存 $danbooruKeyHint，留空不改" else "选填")
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            visualTransformation = if (showDanbooruKey) VisualTransformation.None
                            else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showDanbooruKey = !showDanbooruKey }) {
                                    Icon(
                                        if (showDanbooruKey) Icons.Rounded.VisibilityOff
                                        else Icons.Rounded.Visibility,
                                        contentDescription = null
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = httpProxy,
                        onValueChange = { httpProxy = it },
                        label = { Text("电脑端外网代理（可选）") },
                        placeholder = { Text("如 http://127.0.0.1:7897，留空直连") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { saveInspireConfig(inspireSource) },
                        enabled = !savingInspire,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        if (savingInspire) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text("保存图源与代理设置", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    if (inspireSource == "danbooru") {
                        Text(
                            "默认分级",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SegmentRow(
                            listOf("仅全年龄" to "general", "包含 NSFW" to "all"),
                            galleryRating, onGalleryRating
                        )
                    }
                    Text(
                        "默认排序",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SegmentRow(
                        listOf("最新" to "new", "热门" to "hot", "随机" to "random"),
                        galleryOrder, onGalleryOrder
                    )
                }

                if (inspireMsg.isNotBlank()) {
                    Text(
                        inspireMsg,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (inspireMsg.startsWith("已")) Palette.foam()
                        else MaterialTheme.colorScheme.error
                    )
                }
            }

            // ---------- 4. 标签偏好 ----------
            SectionCard(
                title = "标签与提示词",
                subtitle = artistMsg.ifBlank { "控制从标签库插入画师标签时的格式" },
                icon = Icons.Rounded.LocalOffer
            ) {
                Text(
                    "画师标签前缀",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "自动" to "auto",
                        "无前缀" to "none",
                        "@画师" to "@",
                        "artist:" to "artist:"
                    ).forEach { (lbl, value) ->
                        SegmentChip(lbl, artistPrefix == value) { saveArtistPrefix(value) }
                    }
                }
            }

            // ---------- 5. AI 提示词服务 ----------
            SectionCard(
                title = "AI 提示词服务",
                subtitle = when (using) {
                    "app" -> "已启用：App 配置（支持 AI 写词与提示词翻译）"
                    "plugin" -> "已启用：ComfyUI 插件配置"
                    else -> "未配置（选填；配置后解锁 AI 写词与提示词翻译）"
                },
                icon = Icons.Rounded.AutoAwesome
            ) {
                if (loadingAi) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AI_PRESETS.forEach { p ->
                            SegmentChip(p.label, provider == p.label) {
                                provider = p.label
                                baseUrl = p.base
                                model = p.model
                            }
                        }
                    }

                    val isOllama = baseUrl.contains(":11434") || provider.equals("Ollama", ignoreCase = true)
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("接口地址") },
                        placeholder = { Text("https://api.deepseek.com/v1") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(if (isOllama) "API Key（本机 Ollama 可留空）" else "API Key") },
                        placeholder = {
                            Text(
                                when {
                                    isOllama -> "本机 Ollama 无需填写"
                                    apiKeySet -> "已保存 $keyHint，留空不改"
                                    else -> "sk-..."
                                }
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = if (showApiKey) VisualTransformation.None
                        else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    if (showApiKey) Icons.Rounded.VisibilityOff
                                    else Icons.Rounded.Visibility,
                                    contentDescription = if (showApiKey) "隐藏 API Key" else "显示 API Key"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("模型名") },
                        placeholder = { Text("deepseek-chat") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { testAi() },
                            enabled = !testingAi && !savingAi,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            if (testingAi) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("测试连接", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Button(
                            onClick = { saveAi() },
                            enabled = !savingAi && !testingAi,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            if (savingAi) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Text("保存", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    if (aiMsg.isNotBlank()) {
                        Text(
                            aiMsg,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (aiMsgOk) Palette.foam() else MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        "密钥仅保存在你电脑的 gateway/ai_config.json 中；同时用于 AI 写词与提示词中英互译。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ---------- 6. 存储与关于 ----------
            SectionCard(
                title = "存储与关于",
                icon = Icons.Rounded.Info
            ) {
                val sizeLabel = remember(cacheBytes) {
                    val mb = cacheBytes / (1024.0 * 1024.0)
                    if (mb < 0.1) "当前约 0 MB" else String.format("当前约 %.1f MB", mb)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("本地图片缓存", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            cacheMsg.ifBlank { sizeLabel },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (cacheMsg.isNotBlank()) Palette.foam()
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { Images.clearAllCaches() }
                                cacheBytes = 0L
                                cacheMsg = "已清理缓存"
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("清理", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (onOpenGuide != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenGuide() }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("查看 3 步新手引导", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "打开",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "版本",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "${BuildConfig.APP_NAME} v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SegmentRow(
    options: List<Pair<String, String>>,
    current: String,
    onPick: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (label, value) ->
            SegmentChip(label, current == value) { onPick(value) }
        }
    }
}

@Composable
private fun SegmentChip(label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (active) Palette.selectedBorder(alpha = 0.65f, width = 1.dp)
        else Palette.cardBorder(alpha = 0.5f),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
