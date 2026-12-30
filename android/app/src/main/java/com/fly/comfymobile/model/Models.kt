package com.fly.comfymobile.model

import org.json.JSONArray
import org.json.JSONObject

/** 工作流条目 */
data class WorkflowItem(
    val id: String,
    val name: String,
    val source: String,
    val usable: Boolean,
    val nodes: Int,
    val model: String = "",
    val workflowName: String = "",
    val alias: String = "",
    val loraCount: Int = 0
) {
    /** 简短 ID（方便对照 ComfyUI 预设） */
    val shortId: String
        get() = id.removePrefix("userdata/").take(6)

    companion object {
        fun list(arr: JSONArray?): List<WorkflowItem> {
            if (arr == null) return emptyList()
            val out = ArrayList<WorkflowItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    WorkflowItem(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        source = o.optString("source"),
                        usable = o.optBoolean("usable", true),
                        nodes = o.optInt("nodes", 0),
                        model = o.optString("model"),
                        workflowName = o.optString("workflow_name"),
                        alias = o.optString("alias"),
                        loraCount = o.optInt("lora_count", 0)
                    )
                )
            }
            return out
        }
    }
}

/** 一个可编辑字段 */
data class Field(
    val node: String,
    val key: String,
    val label: String,
    val group: String,
    val value: String,
    val options: List<String>?,
    val numeric: Boolean,
    val derived: Boolean = false,
    val isBool: Boolean = false
) {
    companion object {
        fun from(o: JSONObject, group: String, keyOverride: String? = null): Field? {
            val node = o.optString("node")
            val key = keyOverride ?: o.optString("key")
            if (node.isEmpty() || key.isEmpty()) return null
            val raw = o.opt("value")
            val numeric = raw is Number
            val text = when (raw) {
                null, JSONObject.NULL -> ""
                is Number -> trimNumber(raw.toString())
                is Boolean -> raw.toString()
                else -> raw.toString()
            }
            val opts = o.optJSONArray("options")
            val list = if (opts == null) null else (0 until opts.length()).map { opts.optString(it) }
            val label = o.optString("label").ifBlank { key }
            return Field(node, key, label, group, text, list, numeric,
                o.optBoolean("derived", false),
                isBool = raw is Boolean)
        }

        private fun trimNumber(s: String): String =
            if (s.endsWith(".0")) s.dropLast(2) else s
    }
}

/** 参数页的全部数据 */
data class FormData(
    val id: String,
    val loaders: List<Field>,
    val loras: List<LoraField>,
    val texts: List<Field>,
    val groups: List<Group>,
    val title: String,
    val loraOptions: List<String> = emptyList(),
    val loraManagers: List<LoraManagerField> = emptyList()
) {
    data class LoraManagerItem(
        val name: String,
        val strength: Float = 1f,
        val clipStrength: Float = 1f,
        val active: Boolean = true
    )

    data class LoraManagerField(
        val node: String,
        val title: String,
        val key: String = "__lm_loras",
        val items: List<LoraManagerItem> = emptyList()
    ) {
        fun initialJson(): String = encodeLoraManagerItems(items)
    }

    data class LoraField(
        val node: String,
        val title: String,
        val name: String,
        val options: List<String>?,
        val strength: String,
        val key: String = "lora_name",
        val strengthKey: String = "strength_model"
    )

    data class Group(val title: String, val kind: String, val items: List<Field>)

    companion object {
        fun parse(o: JSONObject): FormData {
            val loaders = ArrayList<Field>()
            o.optJSONArray("loaders")?.let { a ->
                for (i in 0 until a.length()) {
                    a.optJSONObject(i)?.let { Field.from(it, "模型") }?.let { loaders.add(it) }
                }
            }
            val loras = ArrayList<LoraField>()
            o.optJSONArray("loras")?.let { a ->
                for (i in 0 until a.length()) {
                    val x = a.optJSONObject(i) ?: continue
                    val opts = x.optJSONArray("options")
                    loras.add(
                        LoraField(
                            node = x.optString("node"),
                            title = x.optString("title").ifBlank { "LoRA" },
                            name = x.optString("lora_name"),
                            options = if (opts == null) null
                            else (0 until opts.length()).map { opts.optString(it) },
                            strength = trimNum(x.opt("strength_model")),
                            key = x.optString("key").ifBlank { "lora_name" },
                            strengthKey = x.optString("strength_key").ifBlank { "strength_model" }
                        )
                    )
                }
            }
            val texts = ArrayList<Field>()
            o.optJSONArray("texts")?.let { a ->
                for (i in 0 until a.length()) {
                    val x = a.optJSONObject(i) ?: continue
                    val g = x.optString("group").ifBlank { "提示词" }
                    Field.from(x, g)?.let { texts.add(it) }
                }
            }
            val groups = ArrayList<Group>()
            o.optJSONArray("groups")?.let { a ->
                for (i in 0 until a.length()) {
                    val g = a.optJSONObject(i) ?: continue
                    val items = ArrayList<Field>()
                    val title = g.optString("title")
                    g.optJSONArray("items")?.let { ia ->
                        for (j in 0 until ia.length()) {
                            ia.optJSONObject(j)?.let { Field.from(it, title) }?.let { items.add(it) }
                        }
                    }
                    groups.add(Group(title, g.optString("kind"), items))
                }
            }
            val loraOpts = o.optJSONArray("lora_options")?.let { a ->
                (0 until a.length()).map { a.optString(it) }
            } ?: emptyList()
            val loraManagers = ArrayList<LoraManagerField>()
            o.optJSONArray("lora_managers")?.let { a ->
                for (i in 0 until a.length()) {
                    val x = a.optJSONObject(i) ?: continue
                    val items = ArrayList<LoraManagerItem>()
                    x.optJSONArray("items")?.let { ia ->
                        for (j in 0 until ia.length()) {
                            val itObj = ia.optJSONObject(j) ?: continue
                            val nm = itObj.optString("name").trim()
                            if (nm.isEmpty()) continue
                            val st = itObj.optDouble("strength", 1.0).toFloat()
                            val cs = itObj.optDouble("clipStrength", st.toDouble()).toFloat()
                            items.add(
                                LoraManagerItem(
                                    name = nm,
                                    strength = st,
                                    clipStrength = cs,
                                    active = itObj.optBoolean("active", true)
                                )
                            )
                        }
                    }
                    loraManagers.add(
                        LoraManagerField(
                            node = x.optString("node"),
                            title = x.optString("title").ifBlank { "LoRA 管理" },
                            key = x.optString("key").ifBlank { "__lm_loras" },
                            items = items
                        )
                    )
                }
            }
            return FormData(
                loraOptions = loraOpts,
                loraManagers = loraManagers,
                id = o.optString("id"),
                loaders = loaders,
                loras = loras,
                texts = texts,
                groups = groups,
                title = o.optString("title")
            )
        }

        private fun trimNum(v: Any?): String = when (v) {
            null, JSONObject.NULL -> "1.0"
            is Number -> if (v.toString().endsWith(".0")) v.toString().dropLast(2) else v.toString()
            else -> v.toString()
        }
    }
}

fun encodeLoraManagerItems(items: List<FormData.LoraManagerItem>): String {
    val arr = JSONArray()
    items.forEach { it ->
        val obj = JSONObject()
        obj.put("name", it.name)
        obj.put("strength", it.strength.toDouble())
        obj.put("clipStrength", it.clipStrength.toDouble())
        obj.put("active", it.active)
        arr.put(obj)
    }
    return arr.toString()
}

fun decodeLoraManagerItems(raw: String?): List<FormData.LoraManagerItem>? {
    if (raw.isNullOrBlank()) return null
    return try {
        val arr = JSONArray(raw)
        val out = ArrayList<FormData.LoraManagerItem>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val nm = obj.optString("name").trim()
            if (nm.isEmpty()) continue
            val st = obj.optDouble("strength", 1.0).toFloat()
            val cs = obj.optDouble("clipStrength", st.toDouble()).toFloat()
            out.add(
                FormData.LoraManagerItem(
                    name = nm,
                    strength = st,
                    clipStrength = cs,
                    active = obj.optBoolean("active", true)
                )
            )
        }
        out
    } catch (_: Throwable) {
        null
    }
}
