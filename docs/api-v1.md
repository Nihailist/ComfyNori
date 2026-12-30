# ComfyUI 网关 · App API 契约（v1）

App 与网关之间的接口。全部走 JSON，除了图片端点。

- **Base**：`https://<你的域名>:<端口>`（本地调试 `http://127.0.0.1:8090`）
- **鉴权**：`Authorization: Bearer <token>`，token 在 `gateway/.api_token`
- 响应统一带 `"ok": true|false`；失败带 `"msg"` 或 `"error"`
- 时间戳均为 Unix 秒

---

## 连接与状态

### `GET /api/v1/ping`
健康检查。`{"ok": true}`

### `GET /api/v1/session`
当前会话信息（工作流数、队列等）。

### `GET /api/v1/system`
主机状态。

```json
{
  "ok": true, "comfy": "online", "version": "0.39.2",
  "torch": "2.9.1+rocm7.2.1", "device": "cuda:0 AMD Radeon RX 7700 XT : native",
  "vram_total": 12868124672, "vram_free": 12233408512,
  "ram_total": 33945473024, "ram_free": 22092206080,
  "queue_running": 0, "queue_pending": 0
}
```

### `GET /api/v1/queue`
队列明细。

```json
{"ok": true, "running": [], "pending": [], "running_n": 0, "pending_n": 0}
```

---

## 工作流

### `GET /api/v1/workflows`
可用工作流列表（按结构去重，按最近使用排序）。

```json
{
  "ok": true,
  "items": [
    {"id": "a23e180ece81ef4f", "name": "miaomiaoHarem · hakurei reimu · 1 LoRA · 18 节点",
     "source": "preset", "nodes": 18, "usable": true, "time": 1794850000}
  ]
}
```

`?raw=1` 时额外列出 ComfyUI `user/default/workflows` 里没跑过的文件（`usable:false`）。

### `GET /api/v1/workflows/{id}`
工作流详情（表单结构）。

```json
{
  "ok": true, "id": "a23e...", "title": "...", "nodes": 18,
  "loaders": [{"node": "120", "key": "unet_name", "label": "UNet", "value": "...", "options": [""]}],
  "loras":   [{"node": "367", "title": "LoRA 槽 1", "lora_name": "...", "key": "lora_01",
               "strength_key": "strength_01", "strength_model": 0.8, "options": [""], "stack": true}],
  "texts":   [{"node": "298", "key": "character_tags", "group": "正面提示词 · Anima 提示词",
               "label": "角色", "value": "hakurei reimu", "derived": false}],
  "groups":  [{"title": "K采样器 1", "kind": "sampler",
               "items": [{"node": "297", "key": "steps", "label": "步数", "value": 28,
                          "options": null, "numeric": true}]}]
}
```

- `derived: true` 表示派生字段（长段落），App 不从快照继承
- `options` 非空 → 下拉；`value` 为布尔 → 开关；数字 → 步进器

### `GET /api/v1/graph?preset=<id>`
工作流结构（节点 + 连线 + 分层）。

```json
{
  "ok": true, "levels": 8,
  "nodes": [{"id": "298", "cls": "AnimaPromptPlus", "title": "Anima 提示词",
             "kind": "text", "level": 0, "order": 3}],
  "edges": [{"from": "298", "to": "423", "input": "string_a"}]
}
```

`kind` ∈ `loader / lora / text / latent / sampler / decode / upscale / save / view / other`

### `GET /api/v1/progress`
当前执行状态（来自 ComfyUI WebSocket）。

```json
{"ok": true, "running": true, "node": "297", "value": 12, "max": 28,
 "executed": ["294", "298"], "prompt_id": "...", "updated": 1794850000.1}
```

---

## 提交与任务

### `POST /api/v1/jobs`
提交生成任务。

```json
{
  "preset": "a23e180ece81ef4f",
  "edits": {"298": {"character_tags": "hakurei reimu"}, "297": {"steps": 24}},
  "random_seed": true,
  "dry": false
}
```

- `edits` 是 `节点id → {输入键: 值}`；App 会把**表单里所有字段**都发过来（全量覆盖）
- `random_seed` 默认 true，会自动改 `seed`/`noise_seed`
- `dry: true` 只做校验不提交

成功：`{"ok": true, "prompt_id": "5c45c07e-...", "changed": ["298.character_tags"]}`

字段错误：`{"ok": false, "field_errors": [{"node": "298", "key": "clothing_tags", "msg": "模型缺失"}], "msg": "有字段需要确认"}`

### `GET /api/v1/jobs`
历史任务列表。

### `GET /api/v1/job/{id}`
单个任务状态。

```json
{"ok": true, "state": "queued|running|done|failed", "ahead": 0,
 "images": [{"filename": "Anima_4x_00001_.png", "subfolder": "26_11_16", "type": "output"}]}
```

`images` 只含 `type=output`（临时预览图被过滤）。

### `POST /api/v1/job/{id}/cancel`
取消任务。

### `POST /api/v1/job/{id}/rerun`
用同一组参数重跑。

---

## 结果相册

### `GET /api/v1/outputs?n=60&o=0&mine=0`
出图列表（分页）。

- `mine=0`（默认）：分页扫描网关完整 `OUTPUT_DIR`（先按时间倒序切片，再只对当前页计算宽高与 NSFW），能看到网关端全部历史出图
- `mine=1`：只看本系统提交的（合并 ComfyUI 历史里 `client_id` 为 `gw`/`m-*`/`api-*` 的任务与本地 `.app_outputs.json` 持久化记录，重启 ComfyUI 后不丢失）

```json
{"ok": true, "total": 2657, "mine": false,
 "items": [{"path": "26_11_16/Anima_4x_00029_.png", "mtime": 1794850000,
            "size": 8123456, "video": false, "w": 4096, "h": 3072, "nsfw": false}]}
```

### `GET /api/v1/thumb?p=<路径>&s=300`
缩略图（JPEG）。

### `GET /api/v1/image?p=<路径>`
原图字节。

### `GET /api/v1/prompt?p=<路径>`
出图内嵌的提示词，按字段拆成可读分组（结果页「看标签」用）。

```json
{
  "ok": true, "name": "Anima_00029_.png",
  "texts": [{"label": "角色", "text": "hakurei reimu"}],
  "negative": "worst quality, lowres",
  "params": {"model": "xxx.safetensors", "loras": [{"n": "yyy.safetensors", "s": 0.8}],
             "steps": 28, "cfg": 5.5, "sampler": "euler", "scheduler": "normal"}
}
```

- 没有内嵌工作流（非 ComfyUI 直出 / 被压缩过）时返回 `{"ok": false, "msg": "..."}`
- 分组名取字段名（角色 / 服装 / 动作 / 背景 / 画质 / 画师），认不出的用节点标题
- 负面节点按标题里的「负面 / 反向 / negative」识别，单独放在 `negative`

### `POST /api/v1/delete`
删除一张出图。只允许删 `OUTPUT_DIR` 内的文件。

```json
{"p": "26_11_16/Anima_4x_00029_.png"}
→ {"ok": true, "deleted": "..."}
```

### `GET /api/v1/from-image?p=<路径>`
读取图片内嵌工作流并还原成可编辑表单。

### `POST /api/v1/upload`
上传图片（图生图用，App 未接）。

---

## 标签

### `GET /api/v1/tags?f=<类别>&q=<关键词>&n=60&o=0&cat=<分类>&trait=<特征>&fav=0&g=<收藏分组>`
标签列表。

- `f` ∈ `character / artist / clothing / pose / background / raven / qianteng / composition_style / my_tags / quality`
- 角色额外支持 `&gender=1girl|1boy&hair=<发色>&eye=<瞳色>&series=<作品>`（`cat` 仍作为 `series` 兼容别名）
- 不传 `q` 时按 Danbooru 热度降序；同一首标签最多连出 2 条
- 选了任意筛选条件时不再置顶收藏，`total` 返回当前筛选条件下的真实匹配总数

```json
{"ok": true, "total": 36489,
 "items": [{"t": "hakurei reimu", "d": "博丽灵梦", "x": ["hakurei reimu, touhou", "1girl"],
            "of": true}]}
```

`x`（仅角色）= 官方外观标签 + 用户绑定的默认服装。

### `GET /api/v1/facets?f=character`
筛选项与可用标签库列表。

- `cats`：兼容字段（扁平分类名列表）
- `groups`：结构化筛选组（角色返回 `series` / `gender` / `hair` / `eye`；服装/动作/背景/社区库返回 `cat` + `trait`；我的标签返回自定义分类与子分类）
- `favGroups`：插件收藏分组列表
- `kinds`：当前网关可用的标签库列表（含社区库与「我的标签」）

### `GET /api/v1/tag-thumb?t=<标签>&k=<类别>&s=large`
标签示例图（JPEG）。图源：

| 类别 | 来源 |
|---|---|
| artist | Anima Style Explorer（本地索引 `anima_styles.json`） |
| character | AnimaDex 官方渲染图 |
| 其他 | Danbooru（`SAFEBOORU_FALLBACK=1` 时才会回退 Safebooru） |
| quality | 直接 404（没有对应图） |

`s=large` 取 640px；否则 300px。**查不到会写负缓存**，再问立即 404。

### `GET /api/v1/tag-expand?t=<标签>`
角色外观自动补全（本地官方库；`ALLOW_REMOTE=0` 时不做联网兜底）。

```json
{"ok": true, "tags": ["1girl", "brown eyes"], "cached": true}
```

### `GET /api/v1/char-outfit?name=&cp=`
读角色默认服装。

### `POST /api/v1/char-outfit`
写角色默认服装。

```json
{"name": "hakurei reimu", "cp": "touhou", "tags": "red shirt, white skirt"}
```

### `POST /api/v1/translate`
中文标签 → 英文（走 ComfyUI 的翻译节点）。

```json
{"text": "银发少女"} → {"ok": true, "text": "silver hair, 1girl"}
```

---

## 灵感画廊（Danbooru）

### `GET /api/v1/inspire?q=&page=1&order=new&rating=general&min_score=0&before=0`
搜索图片，并按 7 个提示词字段切好。

- `q` 支持中文（本地词典 325 条 → 标签库 → 角色库 → AI 兜底）
- `order` ∈ `new`（最新，游标分页）/ `hot`（`score:>=300` + 本地排序）/ `random`
- `rating` ∈ `general`（默认）/ `all` / `g,s` / `explicit`
- `before`：上一页返回的 `next_before`，用于无限下滑

```json
{
  "ok": true, "page": 1, "has_more": true,
  "query": "1girl smile", "query_raw": "女孩 微笑", "order": "new", "rating": "general",
  "next_before": 12562774,
  "items": [{
    "id": 12558874, "rating": "g", "score": 12, "fav": 3,
    "thumb": "https://cdn.donmai.us/180x180/....jpg",
    "sample": "https://cdn.donmai.us/sample/....jpg",
    "big":    "https://cdn.donmai.us/sample/....jpg",
    "full":   "https://cdn.donmai.us/original/....jpg",
    "fields": {
      "quality_prompt": "score_7, newest, masterpiece, ...",
      "artist_tags": "@sincos", "character_tags": "hakurei reimu, touhou",
      "clothing_tags": "kimono, hakama", "pose_tags": "standing",
      "background_tags": "shrine", "extra_prompt": "1girl, solo"
    }
  }]
}
```

### `GET /api/v1/inspire/thumb?u=<图片URL>&w=400&big=0&raw=0`
图片代理（默认输出 **WebP**，`raw=1` 直出原图字节）。

- 只允许白名单域名：`cdn.donmai.us`、`safebooru.org`、`animadex.net`、`cdn.mooshieblob.com` 等
- `w` 默认：格子 400、大图 900

### `POST /api/v1/inspire/classify`
把一串标签分成 服装 / 动作 / 背景 / 补充。

```json
{"text": "1girl, hakama, shrine, looking at viewer", "use_ai": true}
→ {"ok": true, "source": "local+rule+ai",
   "fields": {"clothing_tags": "hakama", "pose_tags": "looking at viewer",
              "background_tags": "shrine", "extra_prompt": "1girl"},
   "dropped": ["watermark"], "leftover": 0}
```

`source` 取值：`local+rule` / `local+rule+ai`。

### `GET /api/v1/inspire/favs`
收藏列表（服务端存 `inspire_favs.json`）。

```json
{"ok": true, "ids": [12558874], "items": [{"id": 12558874, "thumb": "...", "fields": {}}]}
```

### `POST /api/v1/inspire/fav`
加 / 取消收藏。

```json
{"item": {"id": 1, "thumb": "https://...", "big": "https://...", "rating": "g",
          "score": 10, "fav": 2, "fields": {}}}
```

取消：`{"id": 12558874, "remove": true}`

---

## LoRA

### `POST /api/v1/lora/add`
```json
{"preset": "a23e...", "name": "anima_x.safetensors", "strength": 0.8}
```
若工作流用的是 rgthree 堆栈节点，会自动塞进第一个空槽。

### `POST /api/v1/lora/remove`
```json
{"preset": "a23e...", "node": "367", "slot": "lora_02"}
```
`slot` 省略时按独立 `LoraLoader` 节点处理（整节点摘除）。

---

## AI

### `GET /api/v1/ai/config`
读配置（Key 只回显末四位）。

```json
{"ok": true, "provider": "deepseek", "base_url": "https://api.deepseek.com/v1",
 "model": "deepseek-chat", "api_key_set": true, "api_key_hint": "****abcd",
 "using": "app"}
```

`using`：`app` = 用 App 配的服务，`plugin` = 用 ComfyUI 插件里的配置。

### `POST /api/v1/ai/config`
写配置。`api_key` 留空表示沿用旧值。

```json
{"provider": "deepseek", "base_url": "https://api.deepseek.com/v1",
 "model": "deepseek-chat", "api_key": "sk-..."}
```

### `POST /api/v1/ai/prompt`
生成英文自然语言描述。

```json
{"desc": "银发少女在屋顶看夕阳", "tags": "1girl, silver hair", "from_tags": false}
→ {"ok": true, "text": "A young girl with long silver-white hair stands ..."}
```

### `POST /api/v1/ai/chat`
参数助手（服务端已实现，App 尚未接入）。

---

## 错误约定

| 情况 | 返回 |
|---|---|
| 未带/带错 Token | `401 {"ok": false, "msg": "unauthorized"}` |
| 参数缺失 | `400 {"ok": false, "msg": "..."}` |
| 目标不存在 | `404 {"ok": false, "msg": "not found"}` |
| 上游（ComfyUI / Danbooru）失败 | `502 {"ok": false, "msg": "..."}` |
| 图片端点无图 | `404`（且写入负缓存） |
