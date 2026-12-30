package com.fly.comfymobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fly.comfymobile.model.*
import org.json.JSONObject

private val Field.id get() = "$node.$key"

private fun FormData.controls() = buildMap {
    (loaders + texts + groups.flatMap { it.items }).forEach {
        put(it.id, "＃${it.node}  ${it.group} · ${it.label}")
    }
    loras.forEach { put("${it.node}.${it.key}", "＃${it.node}  LoRA · ${it.name}") }
    loraManagers.forEach { put("${it.node}.${it.key}", "＃${it.node}  ${it.title}") }
}

internal fun FormData.visibleOnly(hidden: Set<String>): FormData {
    if (hidden.isEmpty()) return this
    return copy(
        loaders = loaders.filterNot { it.id in hidden },
        texts = texts.filterNot { it.id in hidden },
        groups = groups.mapNotNull { group ->
            val fields = group.items.filterNot { it.id in hidden }
            when {
                fields.isEmpty() -> null
                fields.size < group.items.size && group.kind == "resolution" ->
                    group.copy(kind = "custom", items = fields)
                else -> group.copy(items = fields)
            }
        },
        loras = loras.filterNot { "${it.node}.${it.key}" in hidden },
        loraManagers = loraManagers.filterNot { "${it.node}.${it.key}" in hidden }
    )
}

@Composable
internal fun WorkflowTools(
    storage: String, form: FormData, values: Map<String, String>,
    hidden: Set<String>, onHidden: (Set<String>) -> Unit,
    onApply: (Map<String, String>) -> Unit, onBatch: (BatchPlan) -> Unit,
    submitting: Boolean
) {
    val prefs = LocalContext.current.getSharedPreferences("workflow-tools", 0)
    var dialog by remember(storage) { mutableStateOf("") }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton({ dialog = "表单" }) { Text(if (hidden.isEmpty()) "自定义表单" else "已隐藏 ${hidden.size} 项") }
        TextButton({ dialog = "收藏" }) { Text("参数收藏") }
        TextButton({ dialog = "批量" }, enabled = !submitting) { Text("批量生成") }
    }
    if (dialog.isEmpty()) return
    val controls = remember(form) { form.controls() }
    val close = { dialog = "" }
    when (dialog) {
        "表单" -> {
            var excluded by remember { mutableStateOf(hidden) }
            AlertDialog(onDismissRequest = close, title = { Text("显示哪些参数？") },
                text = {
                    Column {
                        Text("隐藏只影响显示，生成时仍使用原值。")
                        TextButton({ excluded = emptySet() }) { Text("全部显示") }
                        LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            items(controls.keys.toList()) { key ->
                                Row(Modifier.fillMaxWidth().clickable {
                                    excluded = if (key in excluded) excluded - key else excluded + key
                                }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(key !in excluded, null)
                                    Text(controls.getValue(key), Modifier.padding(start = 10.dp))
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton({
                    onHidden(excluded.intersect(controls.keys))
                    close()
                }, enabled = controls.keys.any { it !in excluded }) { Text("保存") } },
                dismissButton = { TextButton(close) { Text("取消") } })
        }
        "收藏" -> {
            val key = "favorites|$storage"
            var raw by remember { mutableStateOf(prefs.getString(key, "{}") ?: "{}") }
            val saved = remember(raw) { runCatching { JSONObject(raw) }.getOrDefault(JSONObject()) }
            var name by remember { mutableStateOf("") }
            var removing by remember { mutableStateOf("") }
            fun update() {
                raw = saved.toString()
                prefs.edit().putString(key, raw).apply()
            }
            AlertDialog(onDismissRequest = close, title = { Text("参数收藏") },
                text = {
                    Column {
                        OutlinedTextField(name, { name = it.take(40) }, singleLine = true,
                            label = { Text("新收藏名称") }, isError = saved.has(name.trim()))
                        Text("点名称套用当前工作流的收藏", Modifier.padding(vertical = 10.dp))
                        LazyColumn(Modifier.heightIn(max = 280.dp)) {
                            items(saved.keys().asSequence().sorted().toList()) { entry ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton({
                                        val snapshot = saved.getJSONObject(entry)
                                        onApply(snapshot.keys().asSequence().associateWith { snapshot.getString(it) })
                                        close()
                                    }, Modifier.weight(1f)) { Text(entry) }
                                    TextButton({
                                        if (removing == entry) {
                                            saved.remove(entry)
                                            update()
                                            removing = ""
                                        } else removing = entry
                                    }) { Text(if (removing == entry) "确认删除" else "删除") }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton({
                    val snapshot = JSONObject(values.toMap())
                    form.loraManagers.forEach {
                        val id = "${it.node}.${it.key}"
                        if (!snapshot.has(id)) snapshot.put(id, it.initialJson())
                    }
                    saved.put(name.trim(), snapshot)
                    update()
                    close()
                }, enabled = name.isNotBlank() && !saved.has(name.trim())) { Text("收藏当前参数") } },
                dismissButton = { TextButton(close) { Text("关闭") } })
        }
        "批量" -> BatchDialog(form, close) { close(); onBatch(it) }
    }
}

@Composable
private fun BatchDialog(form: FormData, close: () -> Unit, submit: (BatchPlan) -> Unit) {
    val targets = form.texts.filterNot { it.derived }
    var target by remember { mutableStateOf(targets.firstOrNull { !it.group.contains("负面") } ?: targets.firstOrNull()) }
    var expanded by remember { mutableStateOf(false) }
    var lines by remember { mutableStateOf("") }
    var copies by remember { mutableStateOf(2) }
    var seed by remember { mutableStateOf("") }
    val plan = BatchPlan(target?.id.orEmpty(), lines.lines().map { it.trim() }.filter { it.isNotEmpty() },
        copies, seed.toLongOrNull())
    val valid = plan.count in 1..32 && (seed.isBlank() ||
        (plan.firstSeed != null && plan.validSeed))
    AlertDialog(onDismissRequest = close, title = { Text("批量生成") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (targets.isNotEmpty()) item {
                    Box {
                        TextButton({ expanded = true }) { Text("替换 ${target?.group} · ${target?.label} ▾") }
                        DropdownMenu(expanded, { expanded = false }) {
                            targets.forEach { f ->
                                DropdownMenuItem(text = { Text("#${f.node} ${f.group} · ${f.label}") },
                                    onClick = { target = f; expanded = false })
                            }
                        }
                    }
                    OutlinedTextField(lines, { lines = it }, label = { Text("每行一组，留空沿用当前词") },
                        minLines = 2, maxLines = 5)
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("每组 $copies 次", Modifier.weight(1f))
                        TextButton({ copies-- }, enabled = copies > 1) { Text("−") }
                        TextButton({ copies++ }, enabled = copies < 32) { Text("＋") }
                    }
                }
                if (form.groups.any { g -> g.items.any { it.key in listOf("seed", "noise_seed") } }) item {
                    OutlinedTextField(seed, { seed = it.trim() }, singleLine = true,
                        label = { Text("起始种子，留空随机") })
                    Text("指定后，每个任务的种子递增 1。")
                }
                item { Text(if (valid) "共 ${plan.count} 个任务，依次加入队列。" else "最多 32 个任务，请检查数量与种子。") }
            }
        },
        confirmButton = { TextButton({ submit(plan) }, enabled = valid) { Text("提交 ${plan.count} 个") } },
        dismissButton = { TextButton(close) { Text("取消") } })
}
