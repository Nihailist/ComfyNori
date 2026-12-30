package com.fly.comfymobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fly.comfymobile.net.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 可写入的目标字段：label, node, key */
data class FillTarget(val label: String, val node: String, val key: String)

private val ALIGN_LABELS = mapOf(
    "clothing_tags" to "服装",
    "pose_tags" to "动作",
    "background_tags" to "背景",
    "extra_prompt" to "补充",
    "character_tags" to "角色",
    "artist_tags" to "画师",
    "quality_prompt" to "画质",
)

private data class FieldDiff(
    val key: String,
    val removed: List<String>,
    val added: List<String>,
    val why: String,
)

/**
 * AI 生成英文自然语言描述。
 * - 用当前标签 / 按我的描述
 * - 「描述 + 校准标签」：调用 /api/v1/ai/align，给出一键替换建议（可撤销）
 */
@Composable
fun AiPromptDialog(
    base: String,
    token: String,
    insecure: Boolean,
    presetId: String,
    currentTags: String = "",
    fieldsNow: Map<String, String> = emptyMap(),
    hasSegmentedTags: Boolean = true,
    targets: List<FillTarget>,
    recentKeys: List<String> = emptyList(),
    onFill: (FillTarget, String) -> Unit,
    onApplyAlign: (Map<String, String>) -> Unit = {},
    onDismiss: () -> Unit
) {
    var mode by remember { mutableStateOf("desc") }        // desc | tags
    var align by remember { mutableStateOf(hasSegmentedTags) } // 仅分段标签工作流默认校准
    var desc by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }

    var diffs by remember { mutableStateOf<List<FieldDiff>>(emptyList()) }
    var after by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var before by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var conflicts by remember { mutableStateOf<List<String>>(emptyList()) }
    var unverified by remember { mutableStateOf<List<String>>(emptyList()) }
    var applied by remember { mutableStateOf(false) }
    var appliedKeys by remember { mutableStateOf<List<String>>(emptyList()) }
    var costMs by remember { mutableStateOf(0) }

    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    fun clearResult() {
        diffs = emptyList(); after = emptyMap(); before = emptyMap()
        conflicts = emptyList(); unverified = emptyList()
        applied = false; appliedKeys = emptyList(); costMs = 0
    }

    fun generate() {
        busy = true
        err = ""
        clearResult()
        scope.launch {
            if (mode == "desc" && align) {
                val body = JSONObject()
                    .put("desc", desc.trim())
                    .put("fields", JSONObject(fieldsNow))
                if (presetId.isNotBlank()) body.put("preset", presetId)
                val r = withContext(Dispatchers.IO) {
                    Api.post(base, "/api/v1/ai/align", token, body.toString(), 120000, insecure)
                }
                busy = false
                val j = r.json()
                if (j?.optBoolean("ok", false) == true) {
                    result = j.optString("caption")
                    costMs = j.optInt("ms", 0)
                    val fa = j.optJSONObject("fields_after")
                    val fb = j.optJSONObject("fields_before")
                    val fAfter = LinkedHashMap<String, String>()
                    val fBefore = LinkedHashMap<String, String>()
                    fa?.keys()?.forEach { k -> fAfter[k] = fa.optString(k) }
                    fb?.keys()?.forEach { k -> fBefore[k] = fb.optString(k) }
                    after = fAfter
                    before = fBefore
                    val d = j.optJSONObject("diff")
                    val list = ArrayList<FieldDiff>()
                    d?.keys()?.forEach { k ->
                        val o = d.optJSONObject(k) ?: return@forEach
                        val rmArr = o.optJSONArray("removed")
                        val adArr = o.optJSONArray("added")
                        val rm = (0 until (rmArr?.length() ?: 0)).map { rmArr!!.optString(it) }
                        val ad = (0 until (adArr?.length() ?: 0)).map { adArr!!.optString(it) }
                        list.add(FieldDiff(k, rm, ad, o.optString("why")))
                    }
                    diffs = list
                    val cf = j.optJSONArray("conflicts")
                    conflicts = (0 until (cf?.length() ?: 0)).map { cf!!.optString(it) }
                    val uv = j.optJSONArray("unverified")
                    unverified = (0 until (uv?.length() ?: 0)).map { uv!!.optString(it) }
                } else {
                    err = (j?.optString("msg") ?: r.body).take(140)
                }
            } else {
                val body = JSONObject()
                if (mode == "tags") {
                    body.put("tags", currentTags)
                } else {
                    body.put("desc", desc)
                }
                body.put("from_tags", false)
                if (presetId.isNotBlank()) body.put("preset", presetId)
                val r = withContext(Dispatchers.IO) {
                    Api.post(base, "/api/v1/ai/prompt", token, body.toString(), 90000, insecure)
                }
                busy = false
                val j = r.json()
                if (j?.optBoolean("ok", false) == true) result = j.optString("text")
                else err = (j?.optString("msg") ?: r.body).take(120)
            }
        }
    }

    fun applyAll() {
        val payload = LinkedHashMap<String, String>()
        diffs.forEach { d -> after[d.key]?.let { payload[d.key] = it } }
        if (payload.isEmpty()) return
        onApplyAlign(payload)
        appliedKeys = diffs.map { it.key }
        applied = true
    }

    fun undo() {
        val payload = LinkedHashMap<String, String>()
        appliedKeys.forEach { k -> before[k]?.let { payload[k] = it } }
        if (payload.isNotEmpty()) onApplyAlign(payload)
        applied = false
        appliedKeys = emptyList()
    }

    AlertDialog(
        shape = RoundedCornerShape(24.dp),
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    if (hasSegmentedTags) "AI 生成 / 校准标签" else "AI 写提示词",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == "desc",
                        onClick = { mode = "desc"; clearResult() },
                        label = { Text("按我的描述", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = {
                            Icon(Icons.Rounded.EditNote, null, modifier = Modifier.size(16.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor =
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        )
                    )
                    FilterChip(
                        selected = mode == "tags",
                        onClick = { mode = "tags"; align = false; clearResult() },
                        label = { Text("用当前标签", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = {
                            Icon(Icons.Rounded.LocalOffer, null, modifier = Modifier.size(16.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor =
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        )
                    )
                }

                if (mode == "desc") {
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        placeholder = {
                            Text(
                                "例如：银发少女穿宽松卫衣在神社前，短发",
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        minLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    if (hasSegmentedTags) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("同时校准标签", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    "与描述冲突的标签会被替换；画质/画师/角色默认不动",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = align, onCheckedChange = { align = it; clearResult() })
                        }
                    }
                } else {
                    Text(
                        if (hasSegmentedTags) "会读取当前填写的画质/画师/角色/服装/动作/背景，合成一段英文（含未提交的修改）。"
                        else "会读取当前已填写的正面提示词，由 AI 扩写润色为一段英文提示词。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                val (genInteraction, genScaleMod) = rememberPressScaleInteraction()
                Button(
                    onClick = { generate() },
                    enabled = !busy && (mode == "tags" || desc.isNotBlank()),
                    interactionSource = genInteraction,
                    shape = RoundedCornerShape(14.dp),
                    modifier = genScaleMod.fillMaxWidth().padding(top = 10.dp).height(46.dp)
                ) {
                    if (busy) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Text(
                                "处理中…",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (mode == "desc" && align) "生成 + 校准" else "生成",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                if (err.isNotBlank()) {
                    Text(
                        err,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                if (result.isNotBlank()) {
                    OutlinedTextField(
                        value = result,
                        onValueChange = { result = it },
                        minLines = 4,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { clipboard.setText(AnnotatedString(result)) },
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("复制")
                        }
                        if (costMs > 0) {
                            Text(
                                "%.1fs".format(costMs / 1000.0),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (diffs.isNotEmpty()) {
                    Text(
                        "标签调整（以你的描述为准）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
                    )
                    diffs.forEach { d ->
                        val label = ALIGN_LABELS[d.key] ?: d.key
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (d.removed.isNotEmpty()) "− " + d.removed.joinToString(", ") else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (d.added.isNotEmpty()) {
                                Text(
                                    "+ " + d.added.joinToString(", "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 2.dp, top = 2.dp)
                                )
                            }
                            if (d.why.isNotBlank()) {
                                Text(
                                    d.why,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }

                    conflicts.forEach { c ->
                        Text(
                            "⚠ " + c,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    if (unverified.isNotEmpty()) {
                        Text(
                            "词库未收录（已保留，请核对）：" + unverified.joinToString(", "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!applied) {
                            Button(
                                onClick = { applyAll() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(44.dp)
                            ) { Text("一键替换") }
                        } else {
                            Text(
                                "✓ 已替换 " + appliedKeys.size + " 项",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { undo() }) { Text("撤销") }
                        }
                    }
                }

                if (result.isNotBlank()) {
                    Text(
                        "写入描述字段：",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)
                    )
                    val ordered = targets.sortedBy { t ->
                        val id = "${t.node}.${t.key}"
                        val idx = recentKeys.indexOf(id)
                        when {
                            idx >= 0 -> idx
                            t.label.contains("caption") || t.label.contains("描述") -> 50
                            else -> 100
                        }
                    }
                    if (ordered.isEmpty()) {
                        Text(
                            "当前工作流没有可写入的自然语言字段",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ordered.forEach { t ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressScaleClickable {
                                        onFill(t, result)
                                        onDismiss()
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    t.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    Icons.AutoMirrored.Rounded.Input,
                                    contentDescription = "写入",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    )
}
