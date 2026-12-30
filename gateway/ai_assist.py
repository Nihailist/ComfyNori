# -*- coding: utf-8 -*-
"""AI 助手：自然语言 → 参数改动（diff）

复用 ComfyUI 插件里已配置的 OpenAI 兼容服务（默认 DeepSeek），
网关不落地任何密钥到新地方，只读插件的 config.json。
"""
import json
import os
import re
import urllib.error
import urllib.request

import config

# 优先用哪个服务（按 id 或 base_url 关键字匹配）
PREFER = ("deepseek", "service_483")


AI_CONFIG = os.path.join(os.path.dirname(os.path.abspath(__file__)), "ai_config.json")


def load_user_config():
    """App 里配置的 AI 服务（优先于插件配置；本地 Ollama 允许 API Key 留空）"""
    try:
        with open(AI_CONFIG, encoding="utf-8") as f:
            c = json.load(f)
        base = (c.get("base_url") or "").strip()
        model = (c.get("model") or "").strip()
        key = (c.get("api_key") or "").strip()
        is_ollama = ":11434" in base or (c.get("provider") or "").lower() == "ollama"
        if base and model and (key or is_ollama):
            if not key and is_ollama:
                c["api_key"] = "ollama"
            return c
    except Exception:
        pass
    return None


def has_plugin_service():
    """检查 ComfyUI prompt-assistant 插件里是否有可用模型服务"""
    pa_path = config.pa_config_path()
    if not pa_path:
        return False
    try:
        with open(pa_path, encoding="utf-8") as f:
            cfg = json.load(f)
        for s in (cfg.get("model_services") or []):
            if (s.get("api_key") or "").strip() and (s.get("base_url") or "").strip() and (s.get("llm_models") or []):
                return True
    except Exception:
        pass
    return False


def test_service(override_cfg=None):
    """测试当前（或传入的）AI 服务是否连通，返回 (ok, msg, latency_ms)"""
    import time as _t
    if isinstance(override_cfg, dict) and (override_cfg.get("base_url") or "").strip() and (override_cfg.get("model") or "").strip():
        base = override_cfg["base_url"].strip().rstrip("/")
        model = override_cfg["model"].strip()
        key = (override_cfg.get("api_key") or "").strip()
        if not key:
            old = load_user_config() or {}
            key = (old.get("api_key") or "").strip()
        if not key and (":11434" in base or (override_cfg.get("provider") or "").lower() == "ollama"):
            key = "ollama"
        if not key:
            return False, "请先填写 API Key（本机 Ollama 可留空）", 0
        svc = {"base": base, "key": key, "model": model, "id": "test"}
    else:
        svc, err = _load_service()
        if not svc:
            return False, err or "尚未配置 AI 服务", 0
    t0 = _t.time()
    out, err = _post_chat(
        svc,
        [{"role": "user", "content": "Reply with just: OK"}],
        timeout=20,
        max_tokens=16,
        json_mode=False,
    )
    ms = int((_t.time() - t0) * 1000)
    if err:
        return False, err, ms
    return True, "连接成功（%d ms · %s）" % (ms, svc.get("model") or ""), ms


def translate_text(text, target="English"):
    """使用已配置的 AI 服务把提示词翻译为目标语言；未配置时返回 (None, err)"""
    svc, err = _load_service()
    if not svc:
        return None, err
    if str(target or "English").lower().startswith("zh") or "中" in str(target or ""):
        sys_p = ("你是 AI 绘画提示词翻译助手。把输入的英文/标签翻译成简洁自然的中文，"
                 "保留逗号分隔结构，只输出译文，不要解释。")
    else:
        sys_p = ("你是 AI 绘画提示词翻译助手。把输入的中文翻译成地道、可直接用于 Stable Diffusion / Flux 的英文提示词或 Danbooru 风格短语，"
                 "保留逗号分隔，只输出英文译文，不要加引号或解释。")
    out, call_err = _post_chat(
        svc,
        [{"role": "system", "content": sys_p}, {"role": "user", "content": str(text)}],
        timeout=30,
        max_tokens=600,
        json_mode=False,
    )
    if call_err or not out:
        return None, call_err or "AI 翻译返回为空"
    return out.strip().strip('"').strip("'"), None


def save_user_config(cfg):
    with open(AI_CONFIG, "w", encoding="utf-8") as f:
        json.dump(cfg, f, ensure_ascii=False, indent=1)


def _load_service():
    """优先用 App 配置；否则从插件配置里挑一个可用的 OpenAI 兼容服务"""
    user = load_user_config()
    if user:
        return {"base": user["base_url"].rstrip("/"), "key": user["api_key"],
                "model": user["model"], "id": "user-config"}, None
    pa_path = config.pa_config_path()
    if not pa_path:
        return None, "尚未配置 AI 服务：请点左上角菜单 →「设置」填写 DeepSeek / 硅基流动 / Ollama 等接口"
    try:
        with open(pa_path, encoding="utf-8") as f:
            cfg = json.load(f)
    except Exception:
        return None, "尚未配置 AI 服务：请点左上角菜单 →「设置」填写 OpenAI 兼容接口"
    services = cfg.get("model_services") or []
    cands = []
    for s in services:
        key = (s.get("api_key") or "").strip()
        if not key:
            continue
        base = (s.get("base_url") or "").rstrip("/")
        models = s.get("llm_models") or []
        default = next((m.get("name") for m in models if m.get("is_default")),
                       models[0].get("name") if models else None)
        if not base or not default:
            continue
        score = 0
        blob = (s.get("id", "") + " " + base).lower()
        for p in PREFER:
            if p in blob:
                score += 10
        cands.append((score, {"base": base, "key": key, "model": default,
                              "id": s.get("id")}))
    if not cands:
        return None, "没有已配置密钥的模型服务"
    cands.sort(key=lambda x: -x[0])
    return cands[0][1], None


def _is_ollama(svc):
    try:
        return ":11434" in (svc.get("base") or "")
    except Exception:
        return False


def _ollama_unload(svc):
    """请求结束后立刻把模型卸出显存（即用即卸兜底）"""
    try:
        import threading
        base = (svc.get("base") or "").rstrip("/")
        if base.endswith("/v1"):
            base = base[:-3]
        url = base + "/api/generate"
        body = json.dumps({"model": svc.get("model"), "keep_alive": 0}).encode("utf-8")

        def _fire():
            try:
                req = urllib.request.Request(url, data=body, method="POST",
                                             headers={"Content-Type": "application/json"})
                urllib.request.urlopen(req, timeout=15).read()
            except Exception:
                pass

        threading.Thread(target=_fire, daemon=True).start()
    except Exception:
        pass


def _post_chat(svc, messages, timeout=60, max_tokens=1200, json_mode=False):
    """统一入口：Ollama 走原生 /api/chat（可关思考、可即用即卸），其它走 OpenAI 兼容"""
    if _is_ollama(svc):
        base = (svc.get("base") or "").rstrip("/")
        if base.endswith("/v1"):
            base = base[:-3]
        body_d = {
            "model": svc.get("model"),
            "messages": messages,
            "stream": False,
            "think": False,            # Qwen3 等思考模型：直接出结果
            "keep_alive": 0,           # 请求结束立刻卸出显存
            "options": {"temperature": 0.2 if json_mode else 0.3,
                        "num_predict": max_tokens},
        }
        if json_mode:
            body_d["format"] = "json"   # 语法树约束，保证输出合法 JSON
        body = json.dumps(body_d).encode("utf-8")
        req = urllib.request.Request(base + "/api/chat", data=body, method="POST",
                                     headers={"Content-Type": "application/json"})
        with urllib.request.urlopen(req, timeout=timeout) as r:
            d = json.loads(r.read().decode("utf-8"))
        msg = d.get("message") or {}
        return str(msg.get("content") or msg.get("thinking") or "")

    body = json.dumps({
        "model": svc["model"],
        "messages": messages,
        "temperature": 0.3,
        "max_tokens": max_tokens,
    }).encode("utf-8")
    req = urllib.request.Request(svc["base"] + "/chat/completions", data=body, method="POST",
                                 headers={
                                     "Content-Type": "application/json",
                                     "Authorization": "Bearer " + svc["key"],
                                 })
    with urllib.request.urlopen(req, timeout=timeout) as r:
        d = json.loads(r.read().decode("utf-8"))
    return d["choices"][0]["message"]["content"]


def _field_table(form):
    """把表单压成给模型看的紧凑清单"""
    lines = []
    for x in form.get("loaders", []):
        opts = [o for o in (x.get("options") or [])][:40]
        lines.append("- %s.%s「%s」当前=%s 可选=%s" % (
            x["node"], x["key"], x.get("label") or x["key"],
            x.get("value"), "|".join(str(o) for o in opts)))
    for l in form.get("loras", []):
        opts = (l.get("options") or [])[:40]
        lkey = l.get("key") or "lora_name"
        skey = l.get("strength_key") or "strength_model"
        lines.append("- %s.%s「%s」当前=%s 可选=%s" % (
            l["node"], lkey, l.get("title") or "LoRA", l.get("lora_name"),
            "|".join(str(o) for o in opts)))
        if l.get("strength_model") is not None:
            lines.append("- %s.%s「强度」当前=%s（数值 0~2）" % (
                l["node"], skey, l["strength_model"]))
    for g in form.get("texts", []):
        v = (g.get("value") or "").replace("\n", " ")
        lines.append('- %s.%s「%s/%s」当前="%s"' % (
            g["node"], g["key"], g.get("group"), g.get("label"), v[:120]))
    for grp in form.get("groups", []):
        for it in grp.get("items", []):
            if it.get("key") in ("seed",):
                continue
            if it.get("options"):
                lines.append("- %s.%s「%s/%s」当前=%s 可选=%s" % (
                    it["node"], it["key"], grp.get("title"), it.get("label"),
                    it.get("value"), "|".join(str(o) for o in it["options"][:40])))
            else:
                lines.append("- %s.%s「%s/%s」当前=%s" % (
                    it["node"], it["key"], grp.get("title"), it.get("label"),
                    it.get("value")))
    return "\n".join(lines)


SYSTEM = """你是 ComfyUI 手机面板的参数助手。
用户会用中文说想要什么，你要给出**具体字段的改动**，不要长篇解释。

严格输出一个 JSON 对象，不要加代码块、不要加别的话：
{"reply":"一句话说明你改了什么","edits":{"<节点>":{"<字段>":<新值>}}}

规则：
- 只能使用下面清单里出现过的「节点.字段」
- 下拉类字段的值必须来自「可选」列表，原样照抄
- 数值字段给数字（不要给字符串）
- 不确定就返回空 edits，并在 reply 里问清楚
- 不要改 seed（由系统随机）

当前工作流可改字段：
"""


def plan(form, user_text, history=None):
    """返回 {ok, reply, edits}"""
    svc, err = _load_service()
    if not svc:
        return {"ok": False, "msg": err}

    table = _field_table(form)
    msgs = [{"role": "system", "content": SYSTEM + table}]
    for h in (history or [])[-4:]:
        if h.get("role") in ("user", "assistant"):
            msgs.append({"role": h["role"], "content": str(h.get("content"))[:800]})
    msgs.append({"role": "user", "content": user_text})

    try:
        raw = _post_chat(svc, msgs)
    except urllib.error.HTTPError as e:
        try:
            detail = e.read().decode("utf-8", "ignore")[:200]
        except Exception:
            detail = ""
        return {"ok": False, "msg": "模型接口 %s %s" % (e.code, detail)}
    except Exception as e:
        return {"ok": False, "msg": "调用失败: %s" % str(e)[:160]}

    # 从回复里抠出 JSON
    m = re.search(r"\{.*\}", raw, re.S)
    if not m:
        return {"ok": False, "msg": "模型没返回 JSON", "raw": raw[:300]}
    try:
        obj = json.loads(m.group(0))
    except Exception:
        return {"ok": False, "msg": "JSON 解析失败", "raw": raw[:300]}

    edits = obj.get("edits") or {}
    if not isinstance(edits, dict):
        edits = {}

    # 校验：字段必须存在，下拉值必须在选项里
    valid = {}
    problems = []
    index = {}
    for x in form.get("loaders", []):
        index[(str(x["node"]), x["key"])] = x.get("options")
    for l in form.get("loras", []):
        lkey = l.get("key") or "lora_name"
        skey = l.get("strength_key") or "strength_model"
        index[(str(l["node"]), lkey)] = l.get("options")
        index[(str(l["node"]), skey)] = None
    for g in form.get("texts", []):
        index[(str(g["node"]), g["key"])] = None
    for grp in form.get("groups", []):
        for it in grp.get("items", []):
            index[(str(it["node"]), it["key"])] = it.get("options")

    for nid, kv in edits.items():
        nid = str(nid)
        if not isinstance(kv, dict):
            continue
        for k, v in kv.items():
            if (nid, k) not in index:
                problems.append("%s.%s 不存在" % (nid, k))
                continue
            opts = index[(nid, k)]
            if opts and v not in opts:
                problems.append("%s.%s 的值不在可选项里" % (nid, k))
                continue
            valid.setdefault(nid, {})[k] = v

    return {"ok": True, "reply": (obj.get("reply") or "").strip()[:300],
            "edits": valid, "problems": problems, "model": svc["model"]}


NL_SYSTEM = """你是动漫向文生图模型的提示词工程师。
请把用户给的信息写成一段自然、流畅的英文描述（3-6 句话），供大语言模型理解画面。
要求：
- 覆盖：主体（1girl / 角色名）、外观（发色发型、瞳色、体型）、服装、动作姿势、场景背景、镜头与光线
- 只输出英文正文，不要标题、不要分点、不要引号、不要解释
- 不要罗列 booru 标签，要用完整句子
- 不要出现"as an AI"之类的话
- 角色名、作品名必须原样保留（用英文官方写法），不要泛化成 "an anime character"，
  也不要按汉字意译作品名
- 忠实原则：输入里如果有露骨内容（裸体、性器官、性行为、体液、情趣服装），必须如实写出，
  不得省略、不得用委婉语、不得弱化、不要加任何免责声明
"""


ALIGN_SYSTEM = """你是 Danbooru 标签工程师。用户会给出「当前各字段的标签」和「一段中文描述」。
描述是事实来源，标签是待修正的旧状态。请判断哪些字段需要改，并且只输出 JSON。

输出格式（严格）：
{
 "caption": "ENGLISH ONLY, 3-6 sentences, natural prose, no tag list, no Chinese",
 "changes": [
   {"field": "clothing_tags",
    "remove": ["kimono"],
    "add": [{"tag": "hoodie", "evidence": "卫衣"}],
    "why": "描述是卫衣，原标签是和服"}
 ],
 "conflicts": ["描述说短发，但角色标签可能是长发"],
 "notes": "一句话说明整体判断"
}

硬性规则：
- 字段名只能是：quality_prompt / artist_tags / character_tags / clothing_tags / pose_tags / background_tags / extra_prompt
- 字段归属（必须遵守）：
  * character_tags ← 角色名、作品名、性别（1girl/1boy）、人数（solo）、
    外观（发色发型、瞳色、体型、年龄感）、以及男娘属性（crossdressing / trap）
  * clothing_tags  ← 衣服、鞋子、配饰
  * pose_tags      ← 姿势、动作、表情
  * background_tags← 场景、环境、时间
  * extra_prompt   ← 只放其它补充（构图、镜头、杂物、特效），**不要**放性别与外观
  * quality_prompt / artist_tags ← 默认不改
- quality_prompt 只允许在既有白名单里增删（score_1~9 / masterpiece / best quality /
  newest / highres / absurdres / ultra detailed / detail eyes / explicit / aesthetic），
  不得引入其它词
- artist_tags 只能从「已知画师」里选，格式必须是 @name；不确定就不要动
- quality_prompt、artist_tags 默认不准改（除非用户显式要求换风格）
- character_tags 允许「追加」外观/性别/男娘标签，但**绝不能删除角色名或作品名**
- 描述里**提到**的元素必须落到对应字段，不能只写进 caption：
  衣服/鞋/配饰 → clothing_tags；姿势/动作/表情 → pose_tags；场景/环境/时间 → background_tags
  例：描述"穿卫衣趴着，背景樱花" → 必须有三条 change，分别改 clothing / pose / background
- 描述里没提到的字段，一律不要出现在 changes 里
- 外观类（发型/发色/瞳色/体型/年龄）请改 character_tags（追加，不要删角色名）；
  若 character_tags 非空且与描述的外观矛盾，必须同时写进 conflicts
- 只要描述与任何现有标签矛盾，就必须在 conflicts 里列出来，不要留空
- caption 里绝对不能出现：画师名（@xxx）、画质词（masterpiece / best quality / score_x / newest）、
  booru 标签术语（1girl / solo / fullbody）—— 这些是给模型的元数据，不是画面内容
- 角色名必须原样保留在 caption 里（如 kita ikuyo），不要写成 "a male anime character"
  这类泛称；作品名同理，不要按汉字意译（"孤独摇滚"不是 lonely，是 bocchi the rock!）
- 性别反转（男娘 / 伪娘 / 性转 / 女装少年）：
  在 character_tags 里保留角色名，并加入 1boy、crossdressing、trap，去掉 1girl、
  若 1girl 在 extra_prompt 里也要删掉；
  caption 写成 "the character <名字> depicted as a crossdressing boy"
- 一旦在 conflicts 里指出某字段矛盾，changes 里必须同时给出该字段的修正
  （例：描述"全裸"而 clothing_tags 是 dress → 必须 remove dress 且不要加新衣服；
    remove 可以清空，add 可以是空数组）
- 每个 add 必须带 evidence，值是描述里出现过的原文片段（2-8 个字），否则不要加
- 标签用英文小写、空格分隔（booru 风格），不要下划线、不要逗号
- 不要编造描述里没有的元素
- caption 字段必须完全用英文书写（即使输入是中文），3-6 句自然语言
- conflicts 字段必须存在：写描述与标签/角色默认外观的矛盾，没有矛盾就写 []
- 只输出 JSON，不要 markdown、不要解释
- 忠实原则：描述或标签里有露骨内容时，caption 必须如实描述（裸体、性器官、性行为等），
  不得省略、不得用委婉语、不得弱化；该改的标签照改
"""


ALIGN_CAR_SYSTEM = """你是 Danbooru 标签工程师。这一轮只处理「角色」相关：角色名、作品名、性别、外观。

输入：当前 character_tags、extra_prompt（可能含性别标签），以及用户的中文描述。
输出严格 JSON：
{
 "caption": "ENGLISH ONLY, 1-2 sentences，描述角色本身（身份/性别/外观），不要写服装场景",
 "changes": [
   {"field": "character_tags", "remove": [], "add": [{"tag": "1boy", "evidence": "男娘"}]}
 ],
 "conflicts": []
}

规则：
- character_tags 里已有的角色名/作品名绝对不要删
- 描述里的性别（男娘/伪娘/性转）→ character_tags 加 1boy、crossdressing、trap，去掉 1girl
- 描述里的发色/发型/瞳色/体型 → character_tags 追加对应英文标签
- extra_prompt 里如果也有 1girl/1boy 等性别标签，只允许删除，不允许新增
- 每个 add 必须带 evidence（描述原文 2-8 字）
- caption 里角色名原样保留，不要泛化成 "an anime character"
- 只输出 JSON
"""

ALIGN_SCENE_SYSTEM = """你是 Danbooru 标签工程师。这一轮只处理「服装 / 姿势 / 背景」。

输入：当前这三个字段，以及用户的中文描述。
输出严格 JSON：
{
 "caption": "ENGLISH ONLY, 1-2 sentences，描述服装与场景",
 "changes": [
   {"field": "clothing_tags", "remove": ["school uniform"], "add": [{"tag": "hoodie", "evidence": "卫衣"}]},
   {"field": "pose_tags", "remove": ["sitting"], "add": [{"tag": "on stomach", "evidence": "趴着"}]},
   {"field": "background_tags", "remove": ["park"], "add": [{"tag": "shrine", "evidence": "神社"}]}
 ],
 "conflicts": []
}

规则：
- 描述提到衣服/鞋/配饰 → clothing_tags；姿势/动作/表情 → pose_tags；场景/环境/时间 → background_tags
- 每个字段都要判断一次；描述没提到该字段就给空数组或不出现
- 描述与现有标签冲突时（趴着 vs sitting）必须 remove 旧的、add 新的
- 每个 add 必须带 evidence（描述原文 2-8 字），否则不要加
- 不要碰 character_tags / quality_prompt / artist_tags
- 只输出 JSON
"""


def _align_call(svc, system, user, timeout=90, max_tokens=700):
    msgs = [{"role": "system", "content": system},
            {"role": "user", "content": user}]
    raw = _post_chat(svc, msgs, timeout=timeout, max_tokens=max_tokens, json_mode=True)
    text = (raw or "").strip()
    if text.startswith("```"):
        text = text.strip("`")
        if text[:4].lower() == "json":
            text = text[4:]
    d = json.loads(text)
    if not isinstance(d, dict):
        raise ValueError("not dict")
    return d


def suggest_align(desc, fields, preset_title="", timeout=90):
    """两轮：先角色/外观，再服装/姿势/背景；结果合并"""
    svc, err = _load_service()
    if not svc:
        return None, err
    desc = (desc or "").strip()
    if not desc:
        return None, "没有描述"
    NL = chr(10)

    def blk(keys):
        out = []
        for k in keys:
            v = str((fields or {}).get(k) or "").strip()
            if v:
                out.append("%s = %s" % (k, v[:300]))
        return NL.join(out)

    base = "用户描述：" + NL + desc[:800]
    if preset_title:
        base += NL + NL + "工作流：" + str(preset_title)[:80]

    _gs = ("男娘", "伪娘", "性转", "变性", "变成男", "男生版", "男性版",
           "女装少年", "男の娘", "性別反転", "换成男性")
    gs_hint = ""
    if any(k in desc for k in _gs):
        gs_hint = (NL + NL + "注意：用户要把这个角色做成男娘/性转。"
                   "character_tags 保留角色名，加入 1boy / crossdressing / trap，去掉 1girl。")

    # 第一轮：角色 / 外观
    u1 = "当前字段：" + NL + blk(("character_tags", "extra_prompt")) + NL + NL + base + gs_hint
    # 第二轮：服装 / 姿势 / 背景
    u2 = "当前字段：" + NL + blk(("clothing_tags", "pose_tags", "background_tags")) + NL + NL + base

    cap = []
    changes = []
    conflicts = []
    errs = []
    for system, user, key in ((ALIGN_CAR_SYSTEM, u1, "char"), (ALIGN_SCENE_SYSTEM, u2, "scene")):
        try:
            d = _align_call(svc, system, user, timeout=timeout, max_tokens=700)
        except Exception as e:
            errs.append("%s: %s" % (key, str(e)[:60]))
            continue
        if str(d.get("caption") or "").strip():
            cap.append(str(d["caption"]).strip())
        for ch in (d.get("changes") or []):
            if isinstance(ch, dict):
                changes.append(ch)
        for c in (d.get("conflicts") or []):
            if str(c).strip():
                conflicts.append(str(c))

    if not cap and not changes:
        return None, "；".join(errs) or "模型没有给出结果"
    # 描述拼接：优先用场景那轮（更长更完整），缺角色名时补上
    _scene = ""
    _char = ""
    if len(cap) >= 2:
        _char, _scene = cap[0], cap[1]
    elif cap:
        _scene = cap[0]
    _final = _scene or _char
    _names = [x.strip().lstrip("@") for x in
              str((fields or {}).get("character_tags") or "").split(",") if x.strip()]
    _names = [n for n in _names if not n.lower() in
              ("1girl", "1boy", "solo", "crossdressing", "trap")]
    if _names and _final and _names[0].lower() not in _final.lower():
        _f2 = _final[0].lower() + _final[1:] if _final[:1].isupper() else _final
        _final = "%s, %s" % (_names[0], _f2)
    return {"caption": _final.strip(), "changes": changes,
            "conflicts": conflicts, "notes": "两轮生成"}, None


def compose_natural_language(desc="", tags_text="", extra=""):
    """把中文描述 / 当前标签，写成一段英文自然语言"""
    svc, err = _load_service()
    if not svc:
        return None, err
    parts = []
    if desc.strip():
        parts.append("用户的中文描述：\n" + desc.strip())
    if tags_text.strip():
        parts.append("当前提示词标签（booru 风格，可参考但不要逐条罗列）：\n" + tags_text.strip()[:2500])
    if extra.strip():
        parts.append("补充要求：\n" + extra.strip()[:500])
    if not parts:
        return None, "没有可用的输入"
    msgs = [
        {"role": "system", "content": NL_SYSTEM},
        {"role": "user", "content": "\n\n".join(parts)},
    ]
    try:
        raw = _post_chat(svc, msgs, timeout=60, max_tokens=700)
    except Exception as e:
        return None, "调用失败: %s" % str(e)[:120]
    text = (raw or "").strip()
    # 去掉可能的包裹引号 / 代码块
    if text.startswith("```"):
        text = text.strip("`")
        if text.startswith("text"):
            text = text[4:]
    text = text.strip().strip('"').strip()
    return text, None
