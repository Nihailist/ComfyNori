# -*- coding: utf-8 -*-
"""API v1 —— 给原生 App 的稳定接口（Bearer Token 认证）

设计要点：
- 与网页的 /m/* 完全解耦，共用底层实现（mobile / tags）
- 只做加法：字段不删，只新增
- 认证：Authorization: Bearer <token>；WS/下载类允许 ?token=
"""
import hmac
import json
import os
import re
import time
import urllib.error
import urllib.request
from urllib.parse import parse_qs, urlparse

import config

HERE = os.path.dirname(os.path.abspath(__file__))
TOKEN_FILE = os.path.join(HERE, ".api_token")
COMFY = config.COMFY_URL
VERSION = "1.0"


def _workflows_dir():
    return config.comfy_workflows_dir()


# ---------------- 认证 ----------------
def get_token():
    if os.path.isfile(TOKEN_FILE):
        with open(TOKEN_FILE, "r", encoding="utf-8") as f:
            return f.read().strip()
    tok = os.urandom(24).hex()
    with open(TOKEN_FILE, "w", encoding="utf-8") as f:
        f.write(tok)
    return tok


def reset_token():
    tok = os.urandom(24).hex()
    with open(TOKEN_FILE, "w", encoding="utf-8") as f:
        f.write(tok)
    return tok


def _client_token(h):
    auth = h.headers.get("Authorization") or ""
    if auth.lower().startswith("bearer "):
        return auth[7:].strip()
    hdr = h.headers.get("X-API-Token")
    if hdr:
        return hdr.strip()
    q = parse_qs(urlparse(h.path).query)
    return (q.get("token") or [""])[0]


def authed(h):
    tok = _client_token(h)
    if tok and hmac.compare_digest(tok, get_token()):
        return True
    if not tok and config.lan_no_auth() and config.is_direct_lan_request(h):
        return True
    return False


# ---------------- 工具 ----------------
def _json(h, obj, code=200):
    h._send(code, json.dumps(obj, ensure_ascii=False).encode("utf-8"),
            "application/json; charset=utf-8", {"Cache-Control": "no-store"})


def _err(h, msg, code=400, **extra):
    body = {"ok": False, "msg": msg}
    body.update(extra)
    _json(h, body, code)


def _read_json(h):
    """宽松读取请求体：编码异常也不炸，返回 {}"""
    try:
        n = int(h.headers.get("Content-Length") or 0)
    except ValueError:
        n = 0
    if not n:
        return {}
    try:
        raw = h.rfile.read(n)
    except Exception:
        return {}
    for enc in ("utf-8", "gbk", "latin-1"):
        try:
            return json.loads(raw.decode(enc) or "{}")
        except Exception:
            continue
    return {}


def _comfy(path, timeout=20):
    with urllib.request.urlopen(COMFY + path, timeout=timeout) as r:
        return json.loads(r.read().decode() or "{}")


# ---------------- 各端点 ----------------
def ep_ping(h, q):
    _json(h, {"ok": True, "version": VERSION, "server": "comfy-gateway",
              "time": int(time.time())})


def ep_session(h, q):
    _json(h, {"ok": True, "user": "app"})


def ep_auth_token(h, q):
    n = body = _read_json(h)
    pwd = (body.get("password") or "").strip()
    import gateway
    if pwd and hmac.compare_digest(pwd, gateway.PASSWORD):
        _json(h, {"ok": True, "token": get_token()})
    else:
        time.sleep(0.4)
        _err(h, "密码不正确", 401)


def ep_system(h, q):
    out = {"ok": True, "comfy": "offline"}
    try:
        st = _comfy("/system_stats")
        dev = (st.get("devices") or [{}])[0]
        out.update({
            "comfy": "online",
            "version": (st.get("system") or {}).get("comfyui_version"),
            "torch": (st.get("system") or {}).get("pytorch_version"),
            "device": dev.get("name"),
            "vram_total": dev.get("vram_total"),
            "vram_free": dev.get("vram_free"),
            "ram_total": (st.get("system") or {}).get("ram_total"),
            "ram_free": (st.get("system") or {}).get("ram_free"),
        })
        qd = _comfy("/queue")
        out["queue_running"] = len(qd.get("queue_running") or [])
        out["queue_pending"] = len(qd.get("queue_pending") or [])
    except Exception as e:
        out["msg"] = str(e)[:120]
    _json(h, out)


def ep_workflows(h, q):
    import mobile
    items = []
    for m in mobile.list_presets():
        items.append({"id": m["hash"], "name": m["name"], "source": "preset",
                      "nodes": m.get("nodes"), "usable": True,
                      "time": m.get("time"),
                      "model": m.get("model") or "",
                      "workflow_name": m.get("workflow_name") or "",
                      "alias": m.get("alias") or "",
                      "lora_count": m.get("lora_count") or 0})
    # 服务器上的工作流文件（尚未跑过 → 只能展示），默认不列出来免得干扰选择
    show_raw = (q.get("raw") or ["0"])[0] == "1"
    udir = _workflows_dir()
    if show_raw and udir and os.path.isdir(udir):
        for root, _dirs, files in os.walk(udir):
            for fn in files:
                if not fn.lower().endswith(".json") or ".bak-" in fn:
                    continue
                full = os.path.join(root, fn)
                rel = os.path.relpath(full, udir).replace("\\", "/")
                items.append({"id": "userdata/" + rel,
                              "name": os.path.splitext(fn)[0],
                              "source": "server", "usable": False})
    # 最近用过的排前面
    items.sort(key=lambda x: (0 if x.get("usable") else 1, -(x.get("time") or 0)))
    _json(h, {"ok": True, "items": items})


def ep_workflow_rename(h, q):
    """重命名一个已捕获的工作流预设（alias 为空则恢复自动识别名称）"""
    import mobile
    body = _read_json(h)
    wid = str(body.get("id") or "").strip()
    name = str(body.get("name") or "").strip()
    if not wid:
        return _err(h, "缺少 id")
    meta = mobile.rename_preset(wid, name)
    if not meta:
        return _err(h, "找不到该工作流预设", 404)
    _json(h, {"ok": True, "id": wid, "name": meta.get("name") or "",
              "alias": meta.get("alias") or ""})


def ep_workflow_delete(h, q):
    """删除一个已捕获的工作流预设"""
    import mobile
    body = _read_json(h)
    wid = str(body.get("id") or "").strip()
    if not wid:
        return _err(h, "缺少 id")
    if not mobile.delete_preset(wid):
        return _err(h, "删除失败或预设不存在", 404)
    _json(h, {"ok": True, "id": wid})


def _graph_kind(cls, title):
    c = (cls or "").lower()
    if "lora" in c:
        return "lora"
    if "ksampler" in c or "sampler" in c and "latent" not in c:
        return "sampler"
    if "latent" in c and "image" not in c:
        return "latent"
    if "vae" in c and "decode" in c:
        return "decode"
    if "vae" in c or "unet" in c or "clip" in c or "checkpoint" in c:
        return "loader"
    if "save" in c:
        return "save"
    if "upscale" in c:
        return "upscale"
    if "text" in c or "prompt" in c or "string" in c or "concat" in c:
        return "text"
    if "preview" in c or "compare" in c or "any" in c:
        return "view"
    return "other"


def ep_char_outfit(h, q):
    """读/写某个角色的默认服装"""
    import tags
    name = (q.get("name") or [""])[0]
    cp = (q.get("cp") or [""])[0]
    if name:
        _json(h, {"ok": True, "tags": tags.outfit_for(name, cp)})
        return
    body = _read_json(h)
    name = (body.get("name") or "").strip()
    cp = (body.get("cp") or "").strip()
    if not name:
        return _err(h, "缺少 name")
    saved = tags.set_outfit(name, cp, body.get("tags") or "")
    _json(h, {"ok": True, "tags": saved})


def ep_progress(h, q):
    """当前执行状态：正在跑哪个节点、进度、已完成的节点"""
    import monitor
    snap = monitor.snapshot()
    _json(h, {"ok": True, **snap})


def ep_graph(h, q):
    """返回简化的工作流拓扑（节点 + 连线 + 层级），供 App 画结构图"""
    preset = (q.get("preset") or [""])[0] or None
    if not preset:
        # 没传 preset 时取最近用过的那一个（保持旧客户端的兼容）
        try:
            import mobile as _mobile
            _ps = sorted(_mobile.list_presets(),
                         key=lambda x: x.get("time") or 0, reverse=True)
            if _ps:
                preset = _ps[0].get("hash")
        except Exception:
            preset = None
    prompt = _load_prompt_for_edit(preset)
    if not prompt:
        return _err(h, "找不到工作流", 404)

    edges = []
    upstream = {}
    for nid, node in prompt.items():
        if not isinstance(node, dict):
            continue
        for k, v in (node.get("inputs") or {}).items():
            if isinstance(v, list) and len(v) == 2 and str(v[0]) in prompt:
                edges.append({"from": str(v[0]), "to": str(nid), "input": k})
                upstream.setdefault(str(nid), []).append(str(v[0]))

    levels = {}
    def level_of(nid, seen):
        if nid in levels:
            return levels[nid]
        if nid in seen:
            return 0
        seen = set(seen)
        seen.add(nid)
        ups = upstream.get(nid) or []
        lv = 0 if not ups else max(level_of(u, seen) for u in ups) + 1
        levels[nid] = lv
        return lv

    for nid in prompt:
        level_of(str(nid), set())

    # 同层内排序：按类别重要性
    PRIORITY = {"loader": 0, "lora": 1, "text": 2, "latent": 3,
                "sampler": 4, "decode": 5, "upscale": 6, "save": 7, "view": 8, "other": 9}

    def _node_summary(cls, ins):
        if not isinstance(ins, dict):
            return ""
        c = (cls or "").lower()
        for mk in ("unet_name", "ckpt_name", "clip_name", "vae_name", "upscale_model_name", "model_name"):
            v = ins.get(mk)
            if isinstance(v, str) and v.strip():
                bn = v.replace("\\", "/").split("/")[-1]
                return re.sub(r"\.(safetensors|ckpt|pt|pth|gguf)$", "", bn, flags=re.I)[:32]
        if "lora" in c:
            if "stack" in c:
                active = [str(ins.get("lora_0%d" % i)).replace("\\", "/").split("/")[-1]
                          for i in range(1, 9)
                          if isinstance(ins.get("lora_0%d" % i), str) and ins.get("lora_0%d" % i) not in ("", "None")]
                if active:
                    return "%d 个 LoRA · %s" % (len(active), active[0][:20])
            ln = ins.get("lora_name")
            if isinstance(ln, str) and ln.strip():
                bn = re.sub(r"\.(safetensors|pt)$", "", ln.replace("\\", "/").split("/")[-1], flags=re.I)
                sm = ins.get("strength_model")
                return ("%s (%.2f)" % (bn[:22], float(sm))) if isinstance(sm, (int, float)) else bn[:28]
        if "sampler" in c:
            bits = []
            if isinstance(ins.get("steps"), (int, float)):
                bits.append("%d 步" % int(ins["steps"]))
            if isinstance(ins.get("cfg"), (int, float)):
                bits.append("CFG %g" % float(ins["cfg"]))
            if isinstance(ins.get("sampler_name"), str):
                bits.append(ins["sampler_name"])
            if isinstance(ins.get("denoise"), (int, float)) and float(ins["denoise"]) < 0.999:
                bits.append("降噪 %g" % float(ins["denoise"]))
            return " · ".join(bits)
        if isinstance(ins.get("width"), (int, float)) and isinstance(ins.get("height"), (int, float)):
            return "%d × %d" % (int(ins["width"]), int(ins["height"]))
        if isinstance(ins.get("resolution"), str) and ins.get("resolution").strip():
            return ins["resolution"].strip()[:24]
        for tk in ("character_tags", "text", "prompt", "user_prompt"):
            v = ins.get(tk)
            if isinstance(v, str) and v.strip():
                return " ".join(v.strip().split())[:36]
        return ""

    buckets = {}
    for nid, node in prompt.items():
        if not isinstance(node, dict):
            continue
        nid = str(nid)
        cls = node.get("class_type", "")
        title = ((node.get("_meta") or {}).get("title") or cls).replace(chr(10), " ").strip()
        kind = _graph_kind(cls, title)
        buckets.setdefault(levels.get(nid, 0), []).append({
            "id": nid, "cls": cls, "title": title[:28], "kind": kind,
            "summary": _node_summary(cls, node.get("inputs") or {}),
            "level": levels.get(nid, 0),
            "p": PRIORITY.get(kind, 9),
        })
    nodes = []
    for lv in sorted(buckets):
        items = sorted(buckets[lv], key=lambda x: (x["p"], x["id"].zfill(4)))
        for i, it in enumerate(items):
            it["order"] = i
            nodes.append(it)
    _json(h, {"ok": True, "nodes": nodes, "edges": edges,
              "levels": len(buckets)})


def ep_workflow_detail(h, wid, q):
    import mobile
    wid = wid.strip("/")
    if wid.startswith("userdata/"):
        rel = wid[len("userdata/"):]
        udir = _workflows_dir()
        if not udir or not os.path.isdir(udir):
            return _err(h, "未找到 ComfyUI 工作流目录", 404)
        base = os.path.realpath(udir)
        full = os.path.realpath(os.path.join(base, rel.replace("/", os.sep)))
        if not full.startswith(base + os.sep) or not os.path.isfile(full):
            return _err(h, "工作流文件不存在", 404)
        return _json(h, {"ok": True, "id": wid, "usable": False,
                         "msg": "该工作流在电脑上跑过一次后才能调参"})
    f = mobile._form(wid)
    if not f.get("ok"):
        return _err(h, f.get("msg") or "加载失败", 404)
    f["id"] = wid
    _json(h, f)


APP_OUTPUTS_FILE = os.path.join(HERE, ".app_outputs.json")
_APP_OUT_LOCK = __import__("threading").Lock()
_OUR_JOB_IDS = set()


def _load_app_outputs():
    """持久化记录本 App 提交生成的图片路径（ComfyUI 重启清空 /history 后仍保留）"""
    try:
        with open(APP_OUTPUTS_FILE, encoding="utf-8") as f:
            d = json.load(f)
        if isinstance(d, list):
            return [str(x) for x in d if isinstance(x, str) and x]
    except Exception:
        pass
    return []


def _save_app_outputs(paths):
    try:
        with open(APP_OUTPUTS_FILE, "w", encoding="utf-8") as f:
            json.dump(paths[:2000], f, ensure_ascii=False)
    except Exception:
        pass


def _record_app_outputs(new_paths):
    if not new_paths:
        return
    with _APP_OUT_LOCK:
        cur = _load_app_outputs()
        seen = set(cur)
        changed = False
        for p in new_paths:
            if p and p not in seen:
                cur.insert(0, p)
                seen.add(p)
                changed = True
        if changed:
            _save_app_outputs(cur)


def _forget_app_output(rel):
    if not rel:
        return
    with _APP_OUT_LOCK:
        cur = _load_app_outputs()
        nxt = [x for x in cur if x != rel]
        if len(nxt) != len(cur):
            _save_app_outputs(nxt)


def _our_images_from_history(only_ours=True):
    """从 ComfyUI 历史里取图片：一次任务只留最后一张成品
    only_ours=True 只看本系统提交的；False 看所有（含在电脑上跑的）"""
    import mobile
    try:
        hist = _comfy("/history?max_items=200", timeout=20)
    except Exception:
        return []
    root = mobile.output_dir()
    out = []
    for pid, item in hist.items():
        probe = item.get("prompt") or []
        meta = probe[3] if len(probe) > 3 else {}
        cid = str((meta or {}).get("client_id") or "")
        is_ours = cid.startswith("m-") or cid.startswith("api-") or cid == "gw" or (pid in _OUR_JOB_IDS)
        if only_ours and not is_ours:
            continue
        # 只取正式输出（跳过 temp 预览），并按文件时间最后一帧为准
        job_imgs = []
        for node_out in (item.get("outputs") or {}).values():
            for im in (node_out.get("images") or []):
                if (im.get("type") or "output") != "output":
                    continue
                name = im.get("filename") or ""
                sub = (im.get("subfolder") or "").strip("/")
                if not name:
                    continue
                rel = (sub + "/" + name) if sub else name
                full = os.path.join(root, rel.replace("/", os.sep))
                if not os.path.isfile(full):
                    continue
                try:
                    st = os.stat(full)
                    job_imgs.append((rel, full, int(st.st_mtime), st.st_size,
                                     os.path.splitext(name)[1].lower(), st))
                except Exception:
                    continue
        if not job_imgs:
            continue
        job_imgs.sort(key=lambda x: x[2])
        rel, full, mtime, size, ext, st = job_imgs[-1]
        out.append({"path": rel, "full": full, "mtime": mtime, "size": size,
                    "ext": ext, "st": st, "job": pid, "also": len(job_imgs) - 1})
    return out


def ep_delete_output(h, q):
    """删除一张出图（只允许 OUTPUT_DIR 内的文件）"""
    import mobile
    body = _read_json(h)
    rel = (body.get("p") or "").strip()
    if not rel:
        return _err(h, "缺少 p")
    src = mobile._safe(rel)
    if not src or not os.path.isfile(src):
        return _json(h, {"ok": False, "msg": "文件不存在"})
    root = os.path.realpath(mobile.output_dir())
    if not os.path.realpath(src).startswith(root + os.sep):
        return _err(h, "越权路径", 403)
    try:
        st = os.stat(src)
    except OSError:
        st = None
    try:
        os.remove(src)
    except Exception as e:
        return _err(h, "删除失败: %s" % str(e)[:100], 500)
    mobile.invalidate_scan_cache()
    _forget_app_output(rel)
    # 顺手清掉缩略图缓存
    try:
        mobile._remove_thumbs(rel, st)
    except Exception:
        pass
    _json(h, {"ok": True, "deleted": rel})


def ep_outputs(h, q):
    import mobile
    try:
        n = int((q.get("n") or ["48"])[0])
    except ValueError:
        n = 48
    try:
        o = int((q.get("o") or ["0"])[0])
    except ValueError:
        o = 0
    lim = min(max(n, 1), 200)
    off = max(o, 0)
    mine = (q.get("mine") or ["0"])[0] == "1"
    if not mine:
        # 全部来源：直接分页扫描网关完整输出目录（不限 ComfyUI 内存历史条数，先切片再读尺寸/NSFW）
        items, total = mobile._scan(lim, off)
        _json(h, {"ok": True, "items": items, "total": total, "mine": False})
        return
    # 仅本 App：合并 ComfyUI 历史里本系统提交的任务 + 本地持久化记录（重启 ComfyUI 后不丢）
    hist_items = _our_images_from_history(only_ours=True)
    if hist_items:
        _record_app_outputs([x["path"] for x in hist_items])
    root = mobile.output_dir()
    by_path = {}
    for x in hist_items:
        p = x["path"]
        if p not in by_path or x["mtime"] > by_path[p]["mtime"]:
            by_path[p] = x
    stale = []
    with _APP_OUT_LOCK:
        saved_paths = _load_app_outputs()
    for rel in saved_paths:
        if rel in by_path:
            continue
        full = os.path.join(root, rel.replace("/", os.sep))
        if not os.path.isfile(full):
            stale.append(rel)
            continue
        try:
            st = os.stat(full)
            ext = os.path.splitext(rel)[1].lower()
            by_path[rel] = {"path": rel, "full": full, "mtime": int(st.st_mtime),
                            "size": st.st_size, "ext": ext, "st": st}
        except OSError:
            continue
    if stale:
        with _APP_OUT_LOCK:
            cur = _load_app_outputs()
            sset = set(stale)
            _save_app_outputs([x for x in cur if x not in sset])
    ordered = sorted(by_path.values(), key=lambda x: x["mtime"], reverse=True)
    total = len(ordered)
    page = ordered[off:off + lim]
    items = []
    for x in page:
        is_vid = x["ext"] in mobile.VID_EXT
        w, h_dim = (0, 0) if is_vid else mobile._dims(x["full"], x["st"])
        row = {"path": x["path"], "mtime": x["mtime"], "size": x["size"],
               "video": is_vid, "w": w, "h": h_dim,
               "nsfw": (not is_vid) and mobile.is_nsfw_image(x["full"])}
        if "job" in x:
            row["job"] = x["job"]
            row["also"] = x.get("also", 0)
        items.append(row)
    _json(h, {"ok": True, "items": items, "total": total, "mine": True})


def ep_thumb(h, q):
    import mobile
    rel = (q.get("p") or [""])[0]
    src = mobile._safe(rel)
    if not src:
        return _err(h, "文件不存在", 404)
    try:
        size = int((q.get("s") or ["420"])[0])
    except ValueError:
        size = 420
    data = mobile._thumb(rel, src, size)
    if not data:
        return _err(h, "缩略图失败", 500)
    h._send(200, data, "image/jpeg", {"Cache-Control": "public, max-age=604800"})


def ep_image(h, q):
    import mimetypes
    import mobile
    rel = (q.get("p") or [""])[0]
    src = mobile._safe(rel)
    if not src:
        return _err(h, "文件不存在", 404)
    with open(src, "rb") as f:
        data = f.read()
    h._send(200, data, mimetypes.guess_type(src)[0] or "application/octet-stream",
            {"Cache-Control": "public, max-age=86400"})


def ep_from_image(h, q):
    """从出图 PNG 的元数据里恢复工作流，存成预设并返回 id"""
    import mobile
    body = _read_json(h) if (h.command or "").upper() == "POST" else {}
    rel = (body.get("p") or (q.get("p") or [""])[0] or "").strip()
    if not rel:
        return _err(h, "缺少 p")
    prompt = mobile.prompt_from_image(rel)
    if not prompt:
        return _json(h, {"ok": False, "msg": "这张图没有内嵌工作流信息"})
    hsh = mobile.capture_prompt(prompt)
    name = ""
    try:
        import os as _os
        with open(_os.path.join(mobile.PRESET_DIR, hsh + ".json"), encoding="utf-8") as f:
            name = json.load(f)["meta"]["name"]
    except Exception:
        pass
    _json(h, {"ok": True, "hash": hsh, "name": name})


def ep_prompt(h, q):
    """出图的标签 / 提示词（结果页「看标签」）"""
    import mobile
    rel = (q.get("p") or [""])[0].strip()
    if not rel:
        return _err(h, "缺少 p")
    try:
        data = mobile.prompt_texts(rel)
    except Exception as e:
        return _err(h, "读取失败: %s" % str(e)[:80], 500)
    if not data:
        return _json(h, {"ok": False,
                         "msg": "这张图没有内嵌提示词（不是 ComfyUI 直出，或被压缩过）"})
    out = {"ok": True, "name": rel.split("/")[-1]}
    out.update(data)
    _json(h, out)


THUMB_DIR = os.path.join(HERE, ".tagthumbs")
# 是否允许访问 Danbooru（默认关闭：网络受限，全部走本地数据）
ALLOW_REMOTE = os.environ.get("ALLOW_REMOTE", "1") == "1"
# 默认只用 Danbooru；设 SAFEBOORU_FALLBACK=1 才在 D 站失败时回退
SAFEBOORU_FALLBACK = os.environ.get("SAFEBOORU_FALLBACK", "0") == "1"
_last_booru = [0.0]
_THUMB_MAX_BYTES = 200 * 1024 * 1024
_THUMB_MAX_FILES = 4000
_prune_state = {"last": 0.0, "running": False}


def _prune_thumb_cache():
    """后台 LRU 清理 .tagthumbs：超过 200MB 或 4000 个文件时按最旧修改时间淘汰"""
    now = time.time()
    if _prune_state["running"] or (now - _prune_state["last"] < 600):
        return
    if not os.path.isdir(THUMB_DIR):
        return
    _prune_state["running"] = True
    _prune_state["last"] = now

    def worker():
        try:
            entries = []
            total_sz = 0
            for fn in os.listdir(THUMB_DIR):
                fp = os.path.join(THUMB_DIR, fn)
                try:
                    st = os.stat(fp)
                    entries.append((st.st_mtime, st.st_size, fp))
                    total_sz += st.st_size
                except OSError:
                    pass
            if len(entries) <= _THUMB_MAX_FILES and total_sz <= _THUMB_MAX_BYTES:
                return
            entries.sort(key=lambda x: x[0])
            count = len(entries)
            for _mt, sz, fp in entries:
                if count <= int(_THUMB_MAX_FILES * 0.8) and total_sz <= int(_THUMB_MAX_BYTES * 0.8):
                    break
                try:
                    os.remove(fp)
                    count -= 1
                    total_sz -= sz
                except OSError:
                    pass
        except Exception:
            pass
        finally:
            _prune_state["running"] = False

    import threading as _t
    _t.Thread(target=worker, daemon=True).start()


def _booru_tag(tag):
    """把「enterprise (azur lane)」这类名字规范成 booru 的 tag 写法"""
    t = (tag or "").strip().lstrip("@")
    t = t.replace("（", "(").replace("）", ")")
    return t.replace(" ", "_")


def _first_tag(tag):
    """取标签串里的第一个有效标签（服装/动作/背景库里存的是一整串）"""
    import re as _re
    t = (tag or "")
    parts = [p.strip() for p in t.replace("，", ",").split(",") if p.strip()]
    if not parts:
        return ""
    head = parts[0]
    # 去掉权重写法 (xxx:1.2) / [xxx]
    head = _re.sub(r"[()\[\]]", "", head)
    head = head.split(":")[0].strip()
    return head


def _token_list(tag, n=3):
    """标签串 → 前 n 个可用标签（逐个尝试，提升命中率）"""
    import re as _re
    parts = [p.strip() for p in (tag or "").replace("，", ",").split(",") if p.strip()]
    out = []
    for head in parts[:n]:
        h = _re.sub(r"[()\[\]]", "", head)
        h = h.split(":")[0].strip()
        if h and h not in out:
            out.append(h)
    return out


ANIMADEX_SEARCH = "https://animadex.net/api/characters/search"
_animadex_mem = {}


def _animadex_thumb(tag, large=False):
    """AnimaDex：Anima 官方角色库，每个角色都有渲染图"""
    import urllib.parse as up
    key = _booru_tag(_first_tag(tag))
    if not key:
        return None
    url = _animadex_mem.get(key)
    if url is None:
        q = up.urlencode({"q": key.replace("_", " "), "sort": "count", "page": "1"})
        try:
            req = urllib.request.Request(
                ANIMADEX_SEARCH + "?" + q,
                headers={"User-Agent": "ComfyNori/1.0", "Accept": "application/json"})
            with config.urlopen_remote(req, timeout=12) as r:
                d = json.loads(r.read().decode("utf-8", "ignore"))
        except Exception:
            return None
        res = d.get("results") or []
        if not res:
            _animadex_mem[key] = ""
            return None
        it = res[0]
        url = it.get("img_url") if large else it.get("thumb_url")
        if not url:
            url = it.get("img_url") or it.get("thumb_url") or ""
        if len(_animadex_mem) > 4096:
            _animadex_mem.clear()
        _animadex_mem[key] = url
    if not url:
        return None
    try:
        req2 = urllib.request.Request(url, headers={"User-Agent": "ComfyNori/1.0"})
        with config.urlopen_remote(req2, timeout=20) as r2:
            raw = r2.read()
    except Exception:
        return None
    return _shrink_jpeg(raw, 640 if large else 300, quality=82)


def _safebooru_preview(base, large=False):
    """Safebooru（全年龄站，限制宽松）取一张图"""
    import urllib.parse as up
    if not base:
        return None
    url = ("https://safebooru.org/index.php?page=dapi&s=post&q=index"
           "&limit=1&json=1&tags=" + up.quote(base))
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "ComfyNori/1.0"})
        with config.urlopen_remote(req, timeout=12) as r:
            arr = json.loads(r.read().decode("utf-8", "ignore") or "[]")
    except Exception:
        return None
    if not arr:
        return None
    row = arr[0]
    pick = (row.get("sample_url") if large else None) or row.get("preview_url")
    if not pick:
        return None
    try:
        req2 = urllib.request.Request(pick, headers={"User-Agent": "ComfyNori/1.0"})
        with config.urlopen_remote(req2, timeout=15) as r2:
            return r2.read()
    except Exception:
        return None


def _booru_preview(tag, large=False):
    """按当前图源从 Safebooru / Danbooru 取一张预览图"""
    src = config.inspire_source()
    if src == "off":
        return None
    for _cand in (_token_list(tag, 5) or [""]):
        b = _booru_tag(_cand)
        if src == "safebooru":
            got = _safebooru_preview(b, large)
            if got:
                return got
            continue
        got = _booru_preview_one(b, large)
        if got:
            return got
        if SAFEBOORU_FALLBACK:
            got = _safebooru_preview(b, large)
            if got:
                return got
    return None


# ---------------- Danbooru 认证（提高限额，避免 403） ----------------
DANBOORU_AUTH_FILE = os.path.join(HERE, "danbooru_auth.json")
_danbooru_auth = {"loaded": False, "login": "", "key": ""}


def _danbooru_auth_params():
    """返回 &login=..&api_key=.. 形式的串（没配就返回空）"""
    import urllib.parse as _up
    if not _danbooru_auth["loaded"]:
        _danbooru_auth["loaded"] = True
        try:
            with open(DANBOORU_AUTH_FILE, encoding="utf-8") as f:
                d = json.load(f)
            _danbooru_auth["login"] = d.get("login") or ""
            _danbooru_auth["key"] = d.get("api_key") or ""
        except Exception:
            pass
    if _danbooru_auth["login"] and _danbooru_auth["key"]:
        return "&login=%s&api_key=%s" % (
            _up.quote(_danbooru_auth["login"]), _up.quote(_danbooru_auth["key"]))
    return ""


def _danbooru_authed():
    return bool(_danbooru_auth_params())


def _booru_preview_one(base, large=False):
    import urllib.parse as up
    if not base:
        return None
    fields = "file_url,sample_url,preview_file_url" if large else "preview_file_url"
    for extra in (" rating:general", ""):
        q = up.quote(base + extra, safe="")
        url = ("https://danbooru.donmai.us/posts.json?limit=1"
               "&only=" + fields + "&tags=" + q + _danbooru_auth_params())
        try:
            _rq = urllib.request.Request(
                url, headers={"User-Agent": "ComfyNori/1.0"})
            with config.urlopen_remote(_rq, timeout=10) as r:
                arr = json.loads(r.read().decode() or "[]")
        except Exception:
            continue
        if not arr:
            continue
        row = arr[0]
        pick = None
        if large:
            pick = row.get("sample_url") or row.get("file_url") or row.get("preview_file_url")
        else:
            pick = row.get("preview_file_url")
        if pick:
            try:
                _rq2 = urllib.request.Request(pick, headers={"User-Agent": "ComfyNori/1.0"})
                with config.urlopen_remote(_rq2, timeout=15) as r2:
                    return r2.read()
            except Exception:
                return None
    return None


EXPAND_DIR = os.path.join(HERE, ".tagexpand")

_APPEAR_MARKS = {"hair", "eyes", "ear", "ears", "skin", "tail", "fins", "fin",
                 "horns", "horn", "wings", "teeth", "fang", "breasts", "blush",
                 "freckles", "mole", "eyelashes", "pupils", "ahoge", "bangs", "tattoo"}
_CLOTH_MARKS = {"shirt", "skirt", "dress", "uniform", "socks", "stockings",
                "thighhighs", "boots", "shoes", "gloves", "hat", "jacket", "coat",
                "cape", "scarf", "belt", "apron", "hoodie", "sleeves", "collar",
                "pants", "shorts", "swimsuit", "kimono", "headdress", "necktie",
                "tie", "ribbon", "bow", "armor", "vest", "blazer", "sweater"}
_ACC_MARKS = {"ornament", "earrings", "necklace", "bracelet", "jewelry", "streaked",
              "highlights", "headphones", "headset", "hairband", "hairclip"}
_HAIR_LEN = {"very_long", "long", "medium", "short", "absurdly_long"}
_STOP = {"highres", "absurdres", "solo", "1girl", "1boy", "multiple_girls",
         "looking_at_viewer", "simple_background", "white_background", "upper_body",
         "full_body", "standing", "holding", "smile", "open_mouth", "closed_mouth",
         "commentary", "english_commentary", "artist_name", "signature", "watermark",
         "text", "logo", "blurry", "censored", "mosaic"}


def _expand_tags(tag, count=20):
    """用该角色最热门的若干作品，统计高频外观/服饰标签（分词匹配，避免误伤）"""
    import collections
    import urllib.parse as up
    q = up.quote(_booru_tag(tag) + " -rating:explicit", safe="")
    url = ("https://danbooru.donmai.us/posts.json?limit=%d&only=tag_string&tags=%s"
           % (count, q))
    if config.inspire_source() == "off":
        return []
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "ComfyNori/1.0"})
        with config.urlopen_remote(req, timeout=15) as r:
            posts = json.loads(r.read().decode() or "[]")
    except Exception:
        return []
    if not posts:
        return []
    cnt = collections.Counter()
    for po in posts:
        for t in set((po.get("tag_string") or "").split()):
            cnt[t] += 1
    minc = max(4, int(len(posts) * 0.25))
    me = tag.replace(" ", "_")
    hl, hc, ey, st, ac, cl = [], [], [], [], [], []
    for t, c in cnt.most_common():
        if c < minc or t in _STOP or t == me or "_(" in t:
            continue
        toks = set(t.split("_"))
        if toks & _STOP:
            continue
        if "hair" in toks and (toks & _HAIR_LEN):
            hl.append(t)
        elif "hair" in toks:
            hc.append(t)
        elif "eyes" in toks:
            ey.append(t)
        elif toks & _CLOTH_MARKS:
            cl.append(t)
        elif toks & _ACC_MARKS:
            ac.append(t)
        elif toks & _APPEAR_MARKS:
            st.append(t)

    def dedupe(seq):
        seen, out = set(), []
        for t in seq:
            k = t.split("_")[-1]
            if k in seen:
                continue
            seen.add(k)
            out.append(t)
        return out

    # 体型类只留第一个（breasts / large breasts / medium breasts 别重复）
    body_kept = []
    body_seen = False
    for t in st:
        if "breast" in t or "chest" in t:
            if body_seen:
                continue
            body_seen = True
        body_kept.append(t)

    picked = (hl[:1] + hc[:2] + ey[:1] + body_kept[:5]
              + dedupe(ac)[:2] + dedupe(cl)[:5])
    seen, out = set(), []
    for t in picked:
        v = t.replace("_", " ")
        if v in seen:
            continue
        seen.add(v)
        out.append(v)
    return out


def ep_tag_expand(h, q):
    """角色 → 外观标签（带缓存）"""
    import hashlib
    tag = (q.get("t") or [""])[0].strip()
    if not tag:
        return _err(h, "缺少 t", 400)
    if not ALLOW_REMOTE:
        return _json(h, {"ok": True, "tags": [], "cached": True})
    os.makedirs(EXPAND_DIR, exist_ok=True)
    fp = os.path.join(EXPAND_DIR, hashlib.sha1(tag.encode("utf-8")).hexdigest()[:20] + ".json")
    if os.path.isfile(fp):
        try:
            with open(fp, encoding="utf-8") as f:
                data = json.load(f)
            return _json(h, {"ok": True, "tags": data, "cached": True})
        except Exception:
            pass
    tags_out = _expand_tags(tag)
    try:
        with open(fp, "w", encoding="utf-8") as f:
            json.dump(tags_out, f, ensure_ascii=False)
    except Exception:
        pass
    _json(h, {"ok": True, "tags": tags_out, "cached": False})


# ---------------- Anima Style Explorer（画师风格图，离线索引） ----------------
ANIMA_STYLES = os.path.join(HERE, "anima_styles.json")
_anima_index = {"m": None, "mtime": 0}


def _anima_lookup(tag):
    """按画师 tag 查 Anima 风格图地址"""
    try:
        st = os.stat(ANIMA_STYLES)
        if _anima_index["m"] is None or _anima_index["mtime"] != st.st_mtime:
            with open(ANIMA_STYLES, encoding="utf-8") as f:
                _anima_index["m"] = json.load(f)
            _anima_index["mtime"] = st.st_mtime
    except Exception:
        return None
    m = _anima_index["m"] or {}
    raw = (tag or "").lstrip("@").strip().lower()
    cands = []
    for v in (raw, raw.replace(" ", "_"), raw.replace("\\", ""),
              raw.replace("\\", "").replace(" ", "_"),
              raw.replace(" ", "_").replace("\\", "")):
        if v and v not in cands:
            cands.append(v)
    for c in cands:
        if c in m:
            return m[c]
    return None


import threading as _th
_thumb_gate = _th.Semaphore(3)      # 最多 3 个并发抓图+转码，避免占满 CPU
MAX_THUMB_BYTES = 900 * 1024     # 单张缩略图上限：900KB（手机流量友好）


def _encode_image(raw, width, quality=80, fmt="WEBP"):
    """缩放 + 编码；WebP 比 JPEG 小 25-30%，隧道友好"""
    try:
        from PIL import Image as _Img
        import io as _io
        im = _Img.open(_io.BytesIO(raw)).convert("RGB")
        if im.width > width:
            im = im.resize((width, int(im.height * width / im.width)))
        buf = _io.BytesIO()
        if fmt.upper() == "WEBP":
            im.save(buf, "WEBP", quality=quality, method=4)
            return buf.getvalue()
        im.save(buf, "JPEG", quality=quality, optimize=True)
        return buf.getvalue()
    except Exception:
        return None


def _shrink_jpeg(raw, width, quality=78):
    """把任意图片压成指定宽度的 JPEG"""
    try:
        from PIL import Image as _Img
        import io as _io
        im = _Img.open(_io.BytesIO(raw)).convert("RGB")
        if im.width > width:
            im = im.resize((width, int(im.height * width / im.width)))
        buf = _io.BytesIO()
        im.save(buf, "JPEG", quality=quality, optimize=True)
        return buf.getvalue()
    except Exception:
        return None


def _fetch_anima_style(tag, width=420):
    """取 Anima 风格图并转成 JPEG（源为 AVIF）"""
    url = _anima_lookup(tag)
    if not url:
        return None
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        with config.urlopen_remote(req, timeout=20) as r:
            raw = r.read()
    except Exception:
        return None
    return _shrink_jpeg(raw, width, quality=78)


# ---------------- 灵感画廊（D 站搜索 → 提示词字段） ----------------
_class_sets = {"built": False}


def _tag_classifier():
    """用本地标签库给 Danbooru 的 general 标签归类"""
    import tags as _tags
    if not _class_sets["built"]:
        for kind in ("clothing", "pose", "background"):
            try:
                pool = set()
                for it in _tags.load(kind):
                    for part in str(it.get("t") or "").split(","):
                        tok = part.strip().lower().replace("_", " ")
                        if not tok:
                            continue
                        # 服装库里混着"套装"描述（含视线/动作词），按规则过滤掉串味的
                        try:
                            other = _rule_classify(tok)
                        except Exception:
                            other = None
                        if other and other != kind:
                            continue
                        pool.add(tok)
                _class_sets[kind] = pool
            except Exception:
                _class_sets[kind] = set()
        _class_sets["built"] = True

    def classify(tag):
        t = (tag or "").strip().lower().replace("_", " ")
        if not t:
            return None
        for kind in ("clothing", "pose", "background"):
            if t in (_class_sets.get(kind) or set()):
                return kind
        return None

    return classify


# ---------------- 中文 → Danbooru 标签 ----------------
try:
    from zh_tags import ZH_TAG_DICT as _ZH_TAG_DICT
except Exception:
    _ZH_TAG_DICT = {}

_ZH_KEYS_BY_LEN = sorted((_ZH_TAG_DICT or {}).keys(), key=len, reverse=True)
_KNOWN_EN_PHRASES = None
_ZH_REV_CACHE = {"built": False, "map": {}}


def _has_zh(text):
    return any("\u4e00" <= ch <= "\u9fff" for ch in (text or ""))


def _to_booru_tag(t):
    """把单个标签规范成 Danbooru 写法：去 @、压缩空格为下划线"""
    s = " ".join(str(t or "").strip().lstrip("@").split())
    return s.replace(" ", "_")


def _known_en_phrases():
    """常见多词英文标签集合（用于自动把 'long hair' 合并成 'long_hair'）"""
    global _KNOWN_EN_PHRASES
    if _KNOWN_EN_PHRASES is not None:
        return _KNOWN_EN_PHRASES
    phrases = set()
    for zv in (_ZH_TAG_DICT or {}).values():
        for piece in str(zv).split(","):
            p = " ".join(piece.replace("_", " ").lower().split())
            if " " in p:
                phrases.add(p)
    try:
        import tags as _tags
        for kind in ("character", "clothing", "pose", "background"):
            for it in (_tags.load(kind) or []):
                t = str(it.get("t") or "")
                for piece in t.split(",")[:2]:
                    p = " ".join(piece.replace("_", " ").lower().split())
                    if " " in p and len(p) <= 40:
                        phrases.add(p)
    except Exception:
        pass
    _KNOWN_EN_PHRASES = phrases
    return phrases


def _zh_reverse_map():
    """从插件 zh_names.json 构造 中文 -> 英文标签（用于搜索角色/作品中文名）"""
    if _ZH_REV_CACHE["built"]:
        return _ZH_REV_CACHE["map"]
    _ZH_REV_CACHE["built"] = True
    rev = {}
    try:
        import tags as _tags
        zm = _tags.zh_map() or {}
        for en, zh in zm.items():
            if not zh or not en:
                continue
            zkey = str(zh).strip().lower()
            en_tag = _to_booru_tag(en)
            if zkey and en_tag and zkey not in rev:
                rev[zkey] = en_tag
    except Exception:
        pass
    _ZH_REV_CACHE["map"] = rev
    return rev


def _greedy_zh_split(word):
    """对连写的中文复合词做最长优先切分：如 '黑发红瞳' -> ['black_hair', 'red_eyes']"""
    out = []
    i = 0
    n = len(word)
    while i < n:
        matched = None
        for k in _ZH_KEYS_BY_LEN:
            if not k or len(k) > n - i:
                continue
            if word.startswith(k, i):
                matched = k
                break
        if matched:
            for piece in _ZH_TAG_DICT[matched].split(","):
                bt = _to_booru_tag(piece)
                if bt:
                    out.append(bt)
            i += len(matched)
        else:
            return None  # 存在未覆盖字符，放弃贪心切分
    return out if out else None


def _merge_en_tokens(tokens):
    """把空格分隔的英文词里的已知多词标签合并为下划线形式：'1girl long hair' -> ['1girl', 'long_hair']"""
    if len(tokens) < 2:
        return tokens
    phrases = _known_en_phrases()
    out = []
    i = 0
    n = len(tokens)
    while i < n:
        if any(c in tokens[i] for c in (":", "_")):
            out.append(tokens[i])
            i += 1
            continue
        merged = False
        for span in (3, 2):
            if i + span <= n:
                seg = tokens[i:i + span]
                if any(":" in s or "_" in s for s in seg):
                    continue
                cand = " ".join(seg).lower()
                if cand in phrases:
                    out.append("_".join(seg))
                    i += span
                    merged = True
                    break
        if not merged:
            out.append(tokens[i])
            i += 1
    return out


def _zh_to_tags(text):
    """中英混合查询 → 规范化的 Danbooru 标签串（下划线连接、多词合并、中文词典/角色库/贪心切分/AI 兜底）"""
    import re as _re
    raw = (text or "").strip()
    if not raw:
        return ""
    # 逗号分隔时每一段视为一个完整标签短语（保留多词边界）
    has_comma = any(c in raw for c in (",", "，", "、"))
    if has_comma:
        raw_parts = [p.strip() for p in _re.split(r"[,，、]+", raw) if p.strip()]
    else:
        raw_parts = [p for p in raw.split() if p]

    out = []
    unknown = []
    en_buf = []

    def _flush_en():
        if not en_buf:
            return
        if has_comma:
            for seg in en_buf:
                bt = _to_booru_tag(seg)
                if bt:
                    out.append(bt)
        else:
            for tok in _merge_en_tokens(en_buf):
                bt = _to_booru_tag(tok)
                if bt:
                    out.append(bt)
        en_buf.clear()

    try:
        import tags as _tags
    except Exception:
        _tags = None
    rev_zh = _zh_reverse_map()

    for p in raw_parts:
        if not _has_zh(p):
            en_buf.append(p)
            continue
        _flush_en()
        # 1. 本地中文词典精确命中
        if p in _ZH_TAG_DICT:
            for x in _ZH_TAG_DICT[p].split(","):
                bt = _to_booru_tag(x)
                if bt:
                    out.append(bt)
            continue
        # 2. 插件 zh_names.json 反向精确匹配（角色 / 作品中文名）
        rev_hit = rev_zh.get(p.lower())
        if rev_hit:
            out.append(rev_hit)
            continue
        # 3. 本地角色 / 画师库优先匹配（避免角色名误命中服装描述）
        hit = None
        if _tags is not None:
            try:
                for kind in ("character", "artist"):
                    for it in _tags.search(kind, p, 5):
                        d = str(it.get("d") or "")
                        if p in d:
                            name = _to_booru_tag(it.get("t"))
                            if name:
                                hit = name
                                break
                    if hit:
                        break
            except Exception:
                pass
        if hit:
            out.append(hit)
            continue
        # 4. 贪心切分连写中文复合词（如 '黑发红瞳'、'白丝水手服'）
        split_hits = _greedy_zh_split(p)
        if split_hits:
            out.extend(split_hits)
            continue
        # 5. 服装 / 动作 / 背景本地库中文名匹配
        if _tags is not None:
            try:
                for kind in ("clothing", "pose", "background"):
                    for it in _tags.search(kind, p, 3, cat=None, fav=False):
                        d = str(it.get("d") or "")
                        if p in d:
                            first = str(it.get("t") or "").split(",")[0].strip()
                            bt = _to_booru_tag(first)
                            if bt:
                                hit = bt
                                break
                    if hit:
                        break
            except Exception:
                pass
        if hit:
            out.append(hit)
        else:
            unknown.append(p)

    _flush_en()

    # 6. 仍未识别的中文词交给 AI 翻译（翻译结果同样规范化为下划线）
    if unknown:
        try:
            import ai_assist as _ai
            svc, _err = _ai._load_service()
            if svc:
                msg = [
                    {"role": "system", "content":
                        "把用户给的中文词翻译成 Danbooru 英文标签，多个标签用逗号分隔，"
                        "标签内部多个单词用下划线连接（例如 black_pantyhose, school_uniform），"
                        "只输出标签，不要解释。"},
                    {"role": "user", "content": "，".join(unknown)},
                ]
                zh = (_ai._post_chat(svc, msg, timeout=20, max_tokens=120) or "").strip()
                zh = zh.replace(chr(10), ", ")
                for x in zh.split(","):
                    bt = _to_booru_tag(x)
                    if bt:
                        out.append(bt)
            else:
                out.extend(unknown)
        except Exception:
            out.extend(unknown)

    # 去重保序
    seen, res = set(), []
    for t in out:
        k = t.lower()
        if t and k not in seen:
            seen.add(k)
            res.append(t)
    return " ".join(res)


def _warm_inspire(items, n=6, width=400):
    """列表返回后后台并发预取前几张缩略图，滚到就有"""
    import hashlib as _h
    from concurrent.futures import ThreadPoolExecutor
    urls = [x.get("big") or x.get("thumb") for x in (items or [])[:n]]
    urls = [u for u in urls if u]
    if not urls:
        return
    with _warm_lock:
        if _warm_running["n"] >= 1:
            return
        _warm_running["n"] += 1

    def _one(u):
        key = _h.sha1(("inspw|img|%d|%s" % (width, u)).encode()).hexdigest()[:20]
        fp = os.path.join(THUMB_DIR, key + ".webp")
        if os.path.isfile(fp):
            return
        try:
            req = urllib.request.Request(u, headers={"User-Agent": "ComfyNori/1.0"})
            with config.urlopen_remote(req, timeout=25) as r:
                raw = r.read()
            data = _encode_image(raw, width, quality=78, fmt="WEBP")
            if data:
                with open(fp, "wb") as f:
                    f.write(data)
        except Exception:
            pass

    def worker():
        try:
            os.makedirs(THUMB_DIR, exist_ok=True)
            with ThreadPoolExecutor(max_workers=3) as pool:
                list(pool.map(_one, urls))
        finally:
            with _warm_lock:
                _warm_running["n"] = max(0, _warm_running["n"] - 1)

    _th.Thread(target=worker, daemon=True).start()


_SUGGEST_CACHE = {}


def ep_inspire_suggest(h, q):
    """灵感画廊搜索联想：按相关性排序（精确 > 前缀 > 子串，热门度降序）"""
    import re as _re
    import urllib.parse as _up
    raw = (q.get("q") or [""])[0].strip()
    if not raw:
        return _json(h, {"ok": True, "items": []})
    parts = [p for p in _re.split(r"[\s,，、]+", raw) if p]
    if not parts:
        return _json(h, {"ok": True, "items": []})
    last = parts[-1].strip()
    if not last:
        return _json(h, {"ok": True, "items": []})
    low_last = last.lower().replace(" ", "_")
    low_plain = last.lower().replace("_", " ")

    cands = {}  # tag_low -> (rank, -count, len, item_dict)

    def _score_match(tag, label):
        tl = tag.lower()
        ll = str(label or "").lower()
        if tl == low_last or ll == low_plain or ll == low_last:
            return 0
        if tl.startswith(low_last) or ll.startswith(low_plain) or ll.startswith(low_last):
            return 1
        if ("_" + low_last) in tl or (" " + low_plain) in ll:
            return 2
        return 3

    def _add_sug(tag, label, kind, count=0):
        t = _to_booru_tag(tag)
        if not t:
            return
        k = t.lower()
        rk = _score_match(t, label)
        entry = (rk, -int(count or 0), len(t),
                 {"tag": t, "label": str(label or t), "kind": kind, "count": int(count or 0)})
        prev = cands.get(k)
        if prev is None or entry[:3] < prev[:3]:
            cands[k] = entry

    # 1. 本地中文词典（优先中文匹配或英文前缀匹配）
    is_zh = _has_zh(last)
    for zk, zv in (_ZH_TAG_DICT or {}).items():
        zk_low = zk.lower()
        zv_low = zv.lower()
        if is_zh:
            if low_plain not in zk_low:
                continue
        else:
            if not (zk_low.startswith(low_plain) or any(
                    _to_booru_tag(p).lower().startswith(low_last) for p in zv.split(","))):
                continue
        pieces = [_to_booru_tag(p) for p in zv.split(",") if p.strip()]
        if len(pieces) == 1:
            _add_sug(pieces[0], zk, "zh", 50000)
        elif pieces:
            # 多标签词组（如 黑长直 -> long_hair black_hair）：只加最核心的或整个组合
            for idx_p, pc in enumerate(pieces[:2]):
                _add_sug(pc, zk, "zh", 40000 - idx_p * 5000)

    # 2. 插件 zh_names.json 反向索引（输入中文直接补全角色/作品 tag）
    if is_zh:
        rev_hits = 0
        for zk_low, en_tag in _zh_reverse_map().items():
            if low_plain in zk_low:
                _add_sug(en_tag, zk_low, "character", 20000)
                rev_hits += 1
                if rev_hits >= 10:
                    break

    # 3. 本地标签库（角色 / 画师 / 服装 / 动作 / 背景）
    try:
        import tags as _tags
        for x in (_tags.search("character", last, 8) or []):
            _add_sug(x.get("t"), x.get("d"), "character", x.get("p") or 1000)
        for x in (_tags.search("artist", last, 6) or []):
            _add_sug(x.get("t"), x.get("d"), "artist", x.get("p") or 800)
        for kind in ("clothing", "pose", "background"):
            for x in (_tags.search(kind, last, 4) or []):
                first = str(x.get("t") or "").split(",")[0].strip()
                if first:
                    _add_sug(first, x.get("d"), kind, x.get("p") or 500)
    except Exception:
        pass

    # 4. Danbooru 官方自动补全（仅当图源选为 danbooru 且英文 >= 2 字符时查询）
    if ALLOW_REMOTE and config.inspire_source() == "danbooru" and not is_zh and len(last) >= 2:
        now = time.time()
        hit = _SUGGEST_CACHE.get(low_last)
        rows = None
        if hit and (now - hit[0] < 300):
            rows = hit[1]
        else:
            url = ("https://danbooru.donmai.us/autocomplete.json"
                   "?search[query]=%s&search[type]=tag_query&limit=10%s"
                   % (_up.quote(last, safe=""), _danbooru_auth_params()))
            try:
                req = urllib.request.Request(
                    url, headers={"User-Agent": "ComfyNori/1.0",
                                  "Accept": "application/json"})
                with config.urlopen_remote(req, timeout=5) as r:
                    data = json.loads(r.read().decode("utf-8", "replace") or "[]")
                if isinstance(data, list):
                    rows = data
                    if len(_SUGGEST_CACHE) > 256:
                        _SUGGEST_CACHE.clear()
                    _SUGGEST_CACHE[low_last] = (now, rows)
            except Exception:
                rows = None
        CAT_MAP = {1: "artist", 4: "character", 3: "copyright"}
        for it in (rows or []):
            if not isinstance(it, dict):
                continue
            kind = CAT_MAP.get(it.get("category"), "general")
            val = it.get("value") or ""
            lbl = it.get("label") or val
            cnt = int(it.get("post_count") or 0)
            _add_sug(val, lbl, kind, cnt)

    ranked = sorted(cands.values(), key=lambda x: x[:3])
    out = [x[3] for x in ranked[:10]]
    _json(h, {"ok": True, "items": out})


def ep_inspire(h, q):
    """灵感图站搜索（支持 off / safebooru / danbooru）：返回缩略图 + 已映射提示词字段"""
    src = config.inspire_source()
    if src == "off":
        return _json(h, {
            "ok": True, "disabled": True, "source": "off",
            "page": 1, "has_more": False, "items": [],
            "query": "", "query_raw": "", "tags": [],
            "notice": "", "order": "new", "rating": "general", "next_before": 0,
        })
    try:
        import gallery
    except Exception as e:
        return _err(h, "画廊模块缺失: %s" % str(e)[:60], 500)
    kw_raw = (q.get("q") or [""])[0].strip()
    # 中文与多词短语自动转规范 Danbooru 标签
    try:
        kw = _zh_to_tags(kw_raw)
    except Exception:
        kw = kw_raw
    try:
        page = int((q.get("page") or ["1"])[0])
    except ValueError:
        page = 1
    rating = (q.get("rating") or ["general"])[0]
    order = (q.get("order") or ["new"])[0]
    try:
        before_id = int((q.get("before") or ["0"])[0])
    except ValueError:
        before_id = 0
    if order == "random":
        # 随机：从随机页取，效果等同打乱
        import random as _random
        page = _random.randint(1, 50)
    try:
        min_score = int((q.get("min_score") or ["0"])[0])
    except ValueError:
        min_score = 0
    _meta = {}
    try:
        posts = gallery.search_posts(kw, page=page, limit=20,
                                     rating=rating, safe_only=(rating == "general"),
                                     order=order, min_score=min_score,
                                     before_id=before_id, meta=_meta)
        # 无网络错误但 0 结果：若用户输了 2-3 个无下划线英文词（如 "hatsune miku"），回退尝试合并成单个下划线标签
        if (not posts) and (not _meta.get("error")) and kw and " " in kw \
                and kw.count(" ") <= 2 and "_" not in kw and ":" not in kw and not _has_zh(kw):
            alt_kw = kw.replace(" ", "_")
            _meta2 = {}
            posts2 = gallery.search_posts(alt_kw, page=page, limit=20,
                                          rating=rating,
                                          safe_only=(rating == "general"),
                                          order=order, min_score=min_score,
                                          before_id=before_id, meta=_meta2)
            if posts2:
                posts = posts2
                kw = alt_kw
                _meta = _meta2
    except Exception as e:
        return _err(h, "搜索失败: %s" % str(e)[:80], 502)

    if (not posts) and page > 1 and not _meta.get("error"):
        try:
            import time as _t
            _t.sleep(0.6)
            posts = gallery.search_posts(kw, page=page, limit=20,
                                         rating=rating,
                                         safe_only=(rating == "general"),
                                         order=order, min_score=min_score,
                                         before_id=before_id, meta=_meta)
        except Exception:
            pass

    if (not posts) and _meta.get("error"):
        return _err(h, _meta["error"], 502)

    eff_q = _meta.get("effective_query") or kw
    classify = _tag_classifier()
    items = []
    for p in posts or []:
        try:
            fields = gallery.map_to_fields(p, classify=classify)
        except Exception:
            fields = {}
        # 四段标签合并成完整列表（去重保序），供详情页展示
        _all = []
        for _seg in ("character", "copyright", "artist", "general"):
            for _t in str(p.get(_seg) or "").split():
                _t = _t.replace("_", " ").strip()
                if _t and _t not in _all:
                    _all.append(_t)
        items.append({
            "id": p.get("id"), "thumb": p.get("thumb"), "sample": p.get("sample"),
            "w": p.get("w") or 0, "h": p.get("h") or 0,
            "all_tags": _all,
            "big": p.get("big") or p.get("sample") or p.get("thumb"),
            "full": p.get("full") or p.get("big") or p.get("thumb"),
            "score": p.get("score"), "fav": p.get("fav"), "rating": p.get("rating"),
            "fields": fields,
        })
    _next = (items[-1].get("id") if items else 0)
    try:
        _warm_inspire(items)
    except Exception:
        pass
    # 用「原始返回行数」判断还有没有下一页：过滤掉隐藏帖后可能只剩 19 条
    _raw = _meta.get("raw", len(items))
    _json(h, {"ok": True, "disabled": False, "source": src,
              "page": page, "has_more": _raw >= 20,
              "items": items, "query": eff_q, "query_raw": kw_raw,
              "tags": [t for t in eff_q.split() if t],
              "notice": _meta.get("notice") or "",
              "order": order, "rating": rating,
              "next_before": _next if items else 0})


# ---------------- 三层分类：本地库 → 规则 → AI ----------------
_INSPIRE_JUNK = {
    "watermark", "signature", "artist name", "web address", "english text",
    "commentary", "commentary request", "highres", "absurdres", "lowres",
    "translated", "bad id", "bad pixiv id", "twitter username",
    "artist logo", "logo", "username", "dated", "twitter", "pixiv",
}
_INSPIRE_CLOTH_HINT = ("shirt", "skirt", "dress", "uniform", "coat", "jacket",
                       "robe", "kimono", "hakama", "armor", "gloves", "socks",
                       "boots", "hat", "cap", "ribbon", "tie", "apron", "belt",
                       "sleeves", "leotard", "swimsuit", "bikini", "pantyhose",
                       "thighhighs", "scarf", "cape", "cloak", "hood")
_INSPIRE_POSE_HINT = ("standing", "sitting", "kneeling", "lying", "running",
                      "jumping", "walking", "leaning", "looking", "arms", "legs",
                      "hand", "hands", "pose", "crossed", "raised", "spread",
                      "holding", "head tilt", "eyes closed", "smile", "open mouth")
_INSPIRE_BG_HINT = ("sky", "cloud", "room", "indoor", "outdoor", "street",
                    "city", "forest", "beach", "sea", "night", "day", "sunset",
                    "shrine", "school", "window", "bed", "table", "garden",
                    "water", "snow", "rain", "petal", "light", "background")


def _split_tags(text):
    out = []
    for part in (text or "").replace("，", ",").replace("、", ",").split(","):
        t = part.strip()
        if not t:
            continue
        # 去权重写法
        if ":" in t and t.rsplit(":", 1)[-1].replace(".", "").isdigit():
            t = t.rsplit(":", 1)[0].strip()
        if t:
            out.append(t)
    return out


def _rule_classify(tok):
    low = tok.lower().replace("_", " ")
    if any(h in low for h in _INSPIRE_CLOTH_HINT):
        return "clothing"
    if any(h in low for h in _INSPIRE_BG_HINT):
        return "background"
    if any(h in low for h in _INSPIRE_POSE_HINT):
        return "pose"
    return None


def _ai_classify(leftover, svc):
    """让 AI 把剩下的标签分到 4 个桶"""
    import ai_assist as _ai
    prompt = (
        "你是 Danbooru 标签分类器。把用户给的标签分到 4 个桶，输出严格 JSON，"
        "不要解释、不要翻译、不要改写标签。" + chr(10) +
        '{"clothing":[],"pose":[],"background":[],"extra":[]}' + chr(10) +
        "判定规则（按优先级）：" + chr(10) +
        "1) pose = 动作/姿势/视线/表情：standing, sitting, looking at viewer, "
        "parted lips, eyes closed, hand up, arms crossed, head tilt, smile" + chr(10) +
        "2) clothing = 穿戴物：shirt, skirt, kimono, hakama, gloves, socks, hat, "
        "chihaya (clothing), 以及任何角色专属服装名" + chr(10) +
        "3) background = 场景/环境/天气/光线：shrine, forest, indoors, city, "
        "sunset, night, blue sky" + chr(10) +
        "4) extra = 其余：外观(发色瞳色体型)、人数、构图与画质" + chr(10) +
        "   - 构图/镜头一律 extra：cowboy shot, full body, depth of field, "
        "chromatic aberration, from side, portrait" + chr(10) +
        "   - 计数与分级一律 extra：1girl, solo, 2girls" + chr(10) +
        "注意：looking at viewer 属于 pose，绝不能放进 clothing。" + chr(10) +
        "输出里的标签必须与输入逐字一致。"
    )
    msgs = [
        {"role": "system", "content": prompt},
        {"role": "user", "content": ", ".join(leftover)},
    ]
    try:
        raw = _ai._post_chat(svc, msgs, timeout=40, max_tokens=900)
    except Exception:
        return None
    raw = (raw or "").strip()
    if raw.startswith("```"):
        raw = raw.strip("`")
        if raw[:4].lower() == "json":
            raw = raw[4:]
    raw = raw[raw.find("{"):raw.rfind("}") + 1] if "{" in raw else ""
    if not raw:
        return None
    try:
        return json.loads(raw)
    except Exception:
        return None


INSPIRE_FAV_FILE = os.path.join(HERE, "inspire_favs.json")


def _inspire_favs_load():
    try:
        with open(INSPIRE_FAV_FILE, encoding="utf-8") as f:
            d = json.load(f)
        return d if isinstance(d, list) else []
    except Exception:
        return []


def _inspire_favs_save(items):
    try:
        with open(INSPIRE_FAV_FILE, "w", encoding="utf-8") as f:
            json.dump(items[:500], f, ensure_ascii=False)
    except Exception:
        pass


def ep_inspire_favs(h, q):
    """收藏列表"""
    items = _inspire_favs_load()
    items.sort(key=lambda x: x.get("saved_at") or 0, reverse=True)
    _json(h, {"ok": True, "items": items,
              "ids": [x.get("id") for x in items if x.get("id")]})


def ep_inspire_fav(h, q):
    """加/取消收藏：body = {"item": {...}} 或 {"id": 123, "remove": true}"""
    body = _read_json(h)
    items = _inspire_favs_load()
    pid = body.get("id")
    if body.get("remove"):
        items = [x for x in items if str(x.get("id")) != str(pid)]
        _inspire_favs_save(items)
        _json(h, {"ok": True, "fav": False, "total": len(items)})
        return
    item = body.get("item")
    if not isinstance(item, dict) or not item.get("id"):
        return _err(h, "缺少 item")
    items = [x for x in items if str(x.get("id")) != str(item.get("id"))]
    item = dict(item)
    item["saved_at"] = int(time.time())
    items.insert(0, item)
    _inspire_favs_save(items)
    _json(h, {"ok": True, "fav": True, "total": len(items)})


def ep_inspire_classify(h, q):
    """把一串标签分成 服装/动作/背景/补充（本地库 → 规则 → AI 兜底）"""
    body = _read_json(h)
    text = body.get("text") or ""
    use_ai = body.get("use_ai", True)
    toks = _split_tags(text)
    if not toks:
        return _err(h, "没有标签")

    # 第 2 层：本地标签库精确匹配
    try:
        classifier = _tag_classifier()
    except Exception:
        classifier = lambda _t: None

    buckets = {"clothing": [], "pose": [], "background": [], "extra": []}
    leftover = []
    dropped = []
    for t in toks:
        low = t.lower().replace("_", " ")
        if low in _INSPIRE_JUNK:
            dropped.append(t)
            continue
        kind = classifier(t)
        if kind:
            buckets[kind].append(t)
            continue
        kind = _rule_classify(t)
        if kind:
            buckets[kind].append(t)
            continue
        leftover.append(t)

    source = "local+rule"
    if leftover and use_ai:
        try:
            import ai_assist as _ai
            svc, err = _ai._load_service()
        except Exception:
            svc, err = None, "no ai"
        if svc:
            got = _ai_classify(leftover, svc)
            if isinstance(got, dict):
                source = "local+rule+ai"
                placed = set()
                for key, field in (("clothing", "clothing"), ("pose", "pose"),
                                   ("background", "background"), ("extra", "extra")):
                    for t in (got.get(key) or []):
                        if isinstance(t, str) and t.strip():
                            buckets[field].append(t.strip())
                            placed.add(t.strip().lower())
                leftover = [t for t in leftover if t.lower() not in placed]

    # AI 没处理的，归到 extra
    buckets["extra"].extend(leftover)

    def join(lst, cap=14):
        seen, out = set(), []
        for x in lst:
            k = x.lower()
            if k in seen:
                continue
            seen.add(k)
            out.append(x)
        return ", ".join(out[:cap])

    _json(h, {
        "ok": True,
        "source": source,
        "fields": {
            "clothing_tags": join(buckets["clothing"]),
            "pose_tags": join(buckets["pose"]),
            "background_tags": join(buckets["background"]),
            "extra_prompt": join(buckets["extra"]),
        },
        "dropped": dropped,
        "leftover": len(leftover),
    })


def ep_inspire_thumb(h, q):
    """代理 D 站图片（加缓存），避免 App 直接带 Referer 访问 CDN"""
    import hashlib
    raw_url = (q.get("u") or [""])[0]
    # 只允许白名单域名，避免这个端点被当成任意 URL 抓取器
    _ALLOWED_IMG_HOSTS = ("cdn.donmai.us", "donmai.us", "safebooru.org",
                          "animadex.net", "blobs.animadex.net",
                          "cdn.mooshieblob.com", "mooshieblob.com")
    try:
        from urllib.parse import urlparse as _up
        _host = (_up(raw_url).hostname or "").lower()
    except Exception:
        _host = ""
    if not raw_url.startswith("https://") or not any(
            _host == h2 or _host.endswith("." + h2) for h2 in _ALLOWED_IMG_HOSTS):
        return _err(h, "不支持的图片地址", 400)
    big = (q.get("big") or ["0"])[0] == "1"
    try:
        _w = int((q.get("w") or ["0"])[0])
    except ValueError:
        _w = 0
    if _w <= 0:
        _w = 900 if big else 400       # 默认：格子 400、大图 900
    _w = max(160, min(_w, 2000))
    _is_raw = (q.get("raw") or ["0"])[0] == "1"
    key = hashlib.sha1(
        ("inspw|%s|%d|%s" % ("raw" if _is_raw else "img", _w, raw_url)).encode()).hexdigest()[:20]
    os.makedirs(THUMB_DIR, exist_ok=True)
    _ext = ".raw" if _is_raw else ".webp"
    fp = os.path.join(THUMB_DIR, key + _ext)
    if os.path.isfile(fp):
        with open(fp, "rb") as f:
            data = f.read()
        _ct = "image/webp"
        if _is_raw:
            _ct = "image/jpeg" if data[:2] == bytes([255, 216]) else "image/png"
        return h._send(200, data, _ct,
                       {"Cache-Control": "public, max-age=2592000"})
    try:
        req = urllib.request.Request(raw_url, headers={"User-Agent": "ComfyNori/1.0"})
        with config.urlopen_remote(req, timeout=25) as r:
            raw = r.read()
    except Exception as e:
        return _err(h, "取图失败: %s" % str(e)[:60], 502)
    if (q.get("raw") or ["0"])[0] == "1":
        # 原图直出（保存用），不重编码
        try:
            with open(fp, "wb") as f:
                f.write(raw)
        except Exception:
            pass
        return h._send(200, raw,
                       "image/jpeg" if raw[:2] == bytes([255, 216]) else "image/png",
                       {"Cache-Control": "public, max-age=2592000"})
    _q = 82 if _w >= 800 else 78
    data = _encode_image(raw, _w, quality=_q, fmt="WEBP") or raw
    try:
        with open(fp, "wb") as f:
            f.write(data)
        _prune_thumb_cache()
    except Exception:
        pass
    h._send(200, data, "image/webp", {"Cache-Control": "public, max-age=2592000"})


_PLUGIN_PREVIEW_HOSTS = ("cdn.jsdelivr.net", "raw.githubusercontent.com")


def _fetch_plugin_preview(kind, tag, width=300):
    """读取插件数据里自带的 preview 图片（jsDelivr -> raw.githubusercontent.com 回退）或 my_tags 封面"""
    try:
        import tags as _tags
        pv = _tags.preview_url(kind, tag)
    except Exception:
        return None
    if not pv:
        return None
    if pv.startswith("my_tags_cover:"):
        import urllib.parse as _up
        cov = pv[len("my_tags_cover:"):].strip()
        if not cov or "/" in cov or "\\" in cov or ".." in cov:
            return None
        try:
            url = COMFY + "/anima-tools/my-tags/cover/" + _up.quote(cov, safe="")
            with urllib.request.urlopen(url, timeout=10) as r:
                raw = r.read()
            return _shrink_jpeg(raw, width, quality=80) or raw
        except Exception:
            return None
    if not ALLOW_REMOTE:
        return None
    urls = [pv]
    if pv.startswith("https://cdn.jsdelivr.net/gh/"):
        m = re.match(r"^https://cdn\.jsdelivr\.net/gh/([^/]+/[^/@]+)@([^/]+)/(.+)$", pv)
        if m:
            urls.append("https://raw.githubusercontent.com/%s/%s/%s" % (m.group(1), m.group(2), m.group(3)))
    for u in urls:
        try:
            host = (urlparse(u).hostname or "").lower()
            if not u.startswith("https://") or host not in _PLUGIN_PREVIEW_HOSTS:
                continue
            req = urllib.request.Request(u, headers={"User-Agent": "Mozilla/5.0"})
            with config.urlopen_remote(req, timeout=15) as r:
                raw = r.read()
            out = _shrink_jpeg(raw, width, quality=80)
            if out:
                return out
        except Exception:
            continue
    return None


def ep_tag_thumb(h, q):
    """标签示例图（带磁盘缓存）"""
    import hashlib
    tag = (q.get("t") or [""])[0]
    kind = (q.get("k") or ["x"])[0]
    if not tag:
        return _err(h, "缺少 t", 400)
    size = (q.get("s") or [""])[0]          # large = 大图（画师用）
    key = hashlib.sha1((kind + "|" + size + "|" + tag).encode("utf-8")).hexdigest()[:20]
    if kind == "my_tags":
        data = _fetch_plugin_preview(kind, tag, width=(640 if size == "large" else 300))
        if data:
            return h._send(200, data, "image/jpeg", {"Cache-Control": "public, max-age=86400"})
        return _err(h, "no image", 404)
    if not ALLOW_REMOTE:
        return h._send(204, b"", "image/jpeg")
    os.makedirs(THUMB_DIR, exist_ok=True)
    fp = os.path.join(THUMB_DIR, key + ".jpg")
    nil = os.path.join(THUMB_DIR, key + ".none")
    if os.path.isfile(nil):
        return _err(h, "no image", 404)
    if os.path.isfile(fp):
        with open(fp, "rb") as f:
            return h._send(200, f.read(), "image/jpeg",
                           {"Cache-Control": "public, max-age=2592000"})
    # 未开启外网图源且未配置代理时，直接快速返回，避免无代理环境卡顿超时
    if config.inspire_source() == "off" and not config.http_proxy():
        return h._send(204, b"", "image/jpeg")
    # 质量词在 D 站没有对应图片（masterpiece 等已被弃用），直接短路省流量
    if kind == "quality":
        return _err(h, "no image", 404)
    # 角色优先用 AnimaDex（Anima 官方角色库，带渲染图）
    if kind == "character":
        with _thumb_gate:
            data = _animadex_thumb(tag, large=(size == "large"))
        if data:
            try:
                with open(fp, "wb") as f:
                    f.write(data)
            except Exception:
                pass
            return h._send(200, data, "image/jpeg",
                           {"Cache-Control": "public, max-age=2592000"})
    # 画师优先用 Anima Style Explorer（更贴合模型画风）
    _anima_hit = False
    if kind == "artist":
        with _thumb_gate:
            data = _fetch_anima_style(tag, width=(640 if size == "large" else 300))
        if data:
            _anima_hit = True
            try:
                with open(fp, "wb") as f:
                    f.write(data)
            except Exception:
                pass
            return h._send(200, data, "image/jpeg",
                           {"Cache-Control": "public, max-age=2592000"})
        # 索引里没有 → 不折腾外网，快速返回（避免卡住和巨额流量）
        try:
            with open(nil, "wb") as f:
                f.write(b"1")
        except Exception:
            pass
        return _err(h, "no image", 404)
    # 服装 / 动作 / 背景 / 社区库优先使用插件自带预览图
    if kind in ("clothing", "pose", "background", "qianteng", "raven", "composition_style"):
        with _thumb_gate:
            data = _fetch_plugin_preview(kind, tag, width=(640 if size == "large" else 300))
        if data:
            try:
                with open(fp, "wb") as f:
                    f.write(data)
                _prune_thumb_cache()
            except Exception:
                pass
            return h._send(200, data, "image/jpeg",
                           {"Cache-Control": "public, max-age=2592000"})
    # 限速：两次外网抓取至少间隔 0.45s
    now = time.time()
    wait = (0.08 if _danbooru_authed() else 1.0) - (now - _last_booru[0])
    if wait > 0:
        time.sleep(wait)
    _last_booru[0] = time.time()
    data = _booru_preview(tag, large=(size == "large"))
    if data and size == "medium":
        try:
            from PIL import Image as _Img
            import io as _io
            im = _Img.open(_io.BytesIO(data)).convert("RGB")
            if im.width > 360:
                im = im.resize((360, int(im.height * 360 / im.width)))
            buf = _io.BytesIO()
            im.save(buf, "JPEG", quality=78)
            data = buf.getvalue()
        except Exception:
            pass
    if not data:
        try:
            with open(nil, "wb") as f:
                f.write(b"1")
        except Exception:
            pass
        return _err(h, "no image", 404)
    if len(data) > MAX_THUMB_BYTES:
        _small = _shrink_jpeg(data, 640)
        if _small:
            data = _small
    try:
        with open(fp, "wb") as f:
            f.write(data)
        _prune_thumb_cache()
    except Exception:
        pass
    h._send(200, data, "image/jpeg", {"Cache-Control": "public, max-age=2592000"})


_warm_inflight = set()
_warm_lock = _th.Lock()


_warm_running = {"n": 0}


def _warm_thumbs(kind, tags, n=6):
    """列表返回后，后台预取前几张缩略图，滚动到时就已经有缓存"""
    import hashlib as _h
    items = [t for t in (tags or [])[:n] if t]
    if not items:
        return
    # 同一时刻只跑一个预热线程，避免快速翻页时线程堆积
    with _warm_lock:
        if _warm_running["n"] >= 1:
            return
        _warm_running["n"] += 1

    def worker():
        for tag in items:
            key = _h.sha1((kind + "||" + tag).encode("utf-8")).hexdigest()[:20]
            fp = os.path.join(THUMB_DIR, key + ".jpg")
            nil = os.path.join(THUMB_DIR, key + ".none")
            if os.path.isfile(fp) or os.path.isfile(nil):
                continue
            with _warm_lock:
                if key in _warm_inflight:
                    continue
                _warm_inflight.add(key)
            try:
                os.makedirs(THUMB_DIR, exist_ok=True)
                data = None
                with _thumb_gate:
                    if kind == "character":
                        data = _animadex_thumb(tag, large=False)
                    elif kind == "artist":
                        data = _fetch_anima_style(tag, width=300)
                    else:
                        data = _booru_preview(tag, large=False)
                if data:
                    with open(fp, "wb") as f:
                        f.write(data)
                else:
                    with open(nil, "wb") as f:
                        f.write(b"1")
            except Exception:
                pass
            finally:
                with _warm_lock:
                    _warm_inflight.discard(key)
        with _warm_lock:
            _warm_running["n"] = max(0, _warm_running["n"] - 1)

    _th.Thread(target=worker, daemon=True).start()


def ep_tags(h, q):
    import tags
    f = (q.get("f") or ["quality"])[0]
    kw = (q.get("q") or [""])[0]
    try:
        n = int((q.get("n") or ["60"])[0])
    except ValueError:
        n = 60
    cat = (q.get("cat") or [None])[0] or None
    trait = (q.get("trait") or [None])[0] or None
    gender = (q.get("gender") or [None])[0] or None
    hair = (q.get("hair") or [None])[0] or None
    eye = (q.get("eye") or [None])[0] or None
    series = (q.get("series") or [None])[0] or None
    fav = (q.get("fav") or ["0"])[0] == "1"
    try:
        off = int((q.get("o") or ["0"])[0])
    except ValueError:
        off = 0
    lim = min(max(n, 1), 200)
    gid = (q.get("g") or [None])[0] or None
    items, total = tags.search_page(
        f, kw, limit=lim, offset=max(off, 0),
        cat=cat, fav=fav, g=gid,
        trait=trait, gender=gender, hair=hair, eye=eye, series=series
    )
    out = []
    for x in items:
        _t = x["t"]
        if f == "artist":
            # 画师 tag 在 Anima 语法里必须带 @；收藏夹存的是插件原文，可能是手打的
            _t = "@" + (_t or "").strip().lstrip("@")
        ent = {"t": _t, "d": x["d"]}
        if f == "character":
            # 官方角色标签库（含完整外观），前端可直接用，无需再联网
            try:
                off_tags = tags.official_tags(x["t"], x.get("cp") or "")
                outfit = tags.outfit_for(x["t"], x.get("cp") or "")
                if outfit:
                    off_tags = off_tags + [t.strip() for t in outfit.split(",") if t.strip()]
                if off_tags:
                    # 去重保序
                    seen_t, merged = set(), []
                    for _t in off_tags:
                        if _t not in seen_t:
                            seen_t.add(_t)
                            merged.append(_t)
                    ent["x"] = merged
                if outfit:
                    ent["of"] = True
            except Exception:
                pass
        out.append(ent)
    # 角色库只有名字，收藏里才有完整外观 → 把匹配的收藏排到前面
    # 选了任何筛选条件时不再置顶收藏，否则筛选形同虚设
    has_char_filter = bool(cat or series or gender or hair or eye)
    if f == "character" and not fav and not has_char_filter and max(off, 0) == 0:
        try:
            favs = tags.favorites("character")["items"]
            if kw:
                kq = kw.lower().strip()
                favs = [x for x in favs if kq in (x["d"] + " " + x["t"]).lower()]
            head = [{"t": x["t"], "d": x["d"], "fav": True} for x in favs[:6]]
            seen = set(x["t"] for x in head)
            out = head + [x for x in out if x["t"] not in seen]
        except Exception:
            pass
    try:
        if f != "my_tags":
            _warm_thumbs(f, [x["t"] for x in out[:6]])
    except Exception:
        pass
    _json(h, {"ok": True, "items": out, "total": total})


def ep_facets(h, q):
    import tags
    _json(h, tags.facets((q.get("f") or ["character"])[0]))


def ep_translate(h, q):
    import mobile
    n = body = _read_json(h)
    text = (body.get("text") or "").strip()
    if not text:
        return _err(h, "内容为空")
    try:
        out = mobile._translate(text, body.get("target") or "English")
        _json(h, {"ok": True, "text": out})
    except Exception as e:
        _err(h, str(e)[:200])


# ---------------- 上传（转发 ComfyUI /upload/image） ----------------
UPLOAD_MAX = 10 * 1024 * 1024          # 单个文件 10 MiB
_NAME_RE = re.compile(r"^[A-Za-z0-9_.-]{1,64}$")
_IMG_CT = {"image/jpeg", "image/jpg", "image/png", "image/webp"}
_IMG_EXT = {".jpg", ".jpeg", ".png", ".webp"}
_CT_BY_EXT = {".jpg": "image/jpeg", ".jpeg": "image/jpeg",
              ".png": "image/png", ".webp": "image/webp"}


def _mp_param(head, key):
    """从一段 MIME 头部文本里取 Content-Disposition 的参数"""
    m = re.search(r'(?:^|;)\s*%s\*?=\s*"([^"]*)"' % key, head, re.I)
    if m:
        return m.group(1)
    m = re.search(r"(?:^|;)\s*%s\*?=\s*([^;\r\n]+)" % key, head, re.I)
    return m.group(1).strip() if m else None


def _parse_multipart(body, ctype):
    """极简 multipart/form-data → {name: [(filename, content_type, data), ...]}"""
    m = re.search(r"boundary=([^;]+)", ctype or "", re.I)
    if not m:
        return {}
    sep = b"--" + m.group(1).strip().strip('"').encode("latin-1", "ignore")
    out = {}
    for chunk in body.split(sep):
        if chunk.startswith(b"\r\n"):
            chunk = chunk[2:]                 # 分隔线后的 CRLF（只去固定 2 字节）
        elif chunk.startswith(b"--"):         # 结束标记
            continue
        if chunk.endswith(b"\r\n"):
            chunk = chunk[:-2]
        head, mark, data = chunk.partition(b"\r\n\r\n")
        if not mark:
            continue
        head = head.decode("utf-8", "replace")
        name = _mp_param(head, "name")
        if not name:
            continue
        ctl = ""
        for line in head.splitlines():
            if line.lower().startswith("content-type:"):
                ctl = line.split(":", 1)[1].strip()
        out.setdefault(name, []).append((_mp_param(head, "filename"), ctl, data))
    return out


def ep_upload(h, q):
    if h.command != "POST":
        return _json(h, {"ok": False, "msg": "method not allowed"}, 405)
    try:
        n = int(h.headers.get("Content-Length") or 0)
    except ValueError:
        n = 0
    if n <= 0:
        return _json(h, {"ok": False, "msg": "缺少 image 文件",
                         "code": "missing_image"}, 400)
    if n > UPLOAD_MAX + 1024 * 1024:          # 文件本体必然超限，不读超大请求体
        h.close_connection = True
        return _json(h, {"ok": False, "msg": "文件超过 10 MiB",
                         "code": "too_large"}, 400)

    raw = h.rfile.read(n) or b""
    parts = _parse_multipart(raw, h.headers.get("Content-Type") or "")
    files = parts.get("image") or []
    if not files or not files[0][2]:
        return _json(h, {"ok": False, "msg": "缺少 image 文件",
                         "code": "missing_image"}, 400)
    _fn, _ctl, data = files[0]
    if len(data) > UPLOAD_MAX:
        return _json(h, {"ok": False, "msg": "文件超过 10 MiB",
                         "code": "too_large"}, 400)
    ctl = (_ctl or "").split(";")[0].strip().lower()
    ext = os.path.splitext(_fn or "")[1].lower()
    if not (ctl in _IMG_CT or ext in _IMG_EXT):
        return _json(h, {"ok": False, "msg": "只支持 jpeg / png / webp",
                         "code": "bad_type"}, 400)

    def _val(k):
        v = parts.get(k) or []
        return v[0][2].decode("utf-8", "replace").strip() if v else ""

    name = _val("name") or ("app_%d.png" % int(time.time()))
    if not _NAME_RE.match(name):
        return _json(h, {"ok": False, "msg": "name 只允许字母数字 _ . -（1-64 字）",
                         "code": "bad_type"}, 400)
    ow = "true" if _val("overwrite").strip().lower() == "true" else "false"
    if not ctl.startswith("image/"):
        ctl = _CT_BY_EXT.get(ext, "application/octet-stream")

    # 重新打包成 multipart 转发（字段名一致：image / name / overwrite / type）
    bnd = "----dsh%08x" % int(time.time() * 1000)
    body = b""
    body += ("--%s\r\n" % bnd).encode()
    body += ('Content-Disposition: form-data; name="image"; filename="%s"\r\n'
             % name).encode("utf-8")
    body += ("Content-Type: %s\r\n\r\n" % ctl).encode("utf-8")
    body += data + b"\r\n"
    for k, v in (("name", name), ("overwrite", ow), ("type", "input")):
        body += ("--%s\r\n" % bnd).encode()
        body += ('Content-Disposition: form-data; name="%s"\r\n\r\n' % k).encode()
        body += v.encode("utf-8") + b"\r\n"
    body += ("--%s--\r\n" % bnd).encode()

    req = urllib.request.Request(
        COMFY + "/upload/image", data=body,
        headers={"Content-Type": "multipart/form-data; boundary=%s" % bnd})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            up = json.loads(r.read().decode("utf-8", "replace") or "{}")
    except urllib.error.HTTPError as e:
        try:
            _t = e.read().decode("utf-8", "replace").strip()[:160]
        except Exception:
            _t = ""
        return _json(h, {"ok": False, "msg": _t or ("ComfyUI HTTP %d" % e.code),
                         "code": "upstream"}, 502)
    except Exception as e:
        return _json(h, {"ok": False, "msg": str(e)[:160] or "ComfyUI 不可达",
                         "code": "upstream"}, 502)
    if not isinstance(up, dict):
        up = {}
    _json(h, {"ok": True, "name": up.get("name") or name,
              "subfolder": up.get("subfolder") or "",
              "type": up.get("type") or "input"})


# ---------------- 提交任务（复用 mobile 的 preset / edits / _post 逻辑） ----------------
def _submit_prompt(prompt):
    """POST ComfyUI /prompt；返回 (status, resp)。校验失败是 400，明细在响应体里"""
    payload = json.dumps({"prompt": prompt,
                          "client_id": GATEWAY_CLIENT}).encode()
    req = urllib.request.Request(COMFY + "/prompt", data=payload,
                                 headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return (getattr(r, "status", 200),
                    json.loads(r.read().decode("utf-8", "replace") or "{}"))
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read().decode("utf-8", "replace") or "{}")
        except Exception:
            return e.code, {}


def ep_jobs(h, q):
    if h.command != "POST":
        return _json(h, {"ok": False, "msg": "method not allowed"}, 405)
    import mobile
    try:
        n = int(h.headers.get("Content-Length") or 0)
    except ValueError:
        n = 0
    raw = h.rfile.read(n) if n > 0 else b""
    try:
        body = json.loads(raw.decode("utf-8") or "{}") if raw else {}
    except Exception:
        body = None
    if not isinstance(body, dict):
        return _json(h, {"ok": False, "msg": "请求体不是合法 JSON",
                         "field_errors": []}, 400)
    try:
        pset = body.get("preset")
        pset = str(pset) if pset else None
        prompt = mobile.load_preset(pset) if pset else None
        if not pset:
            _, prompt = mobile._last_prompt()
        if not prompt:
            return _json(h, {"ok": False,
                             "msg": "工作流不存在" if pset else "no history",
                             "field_errors": []}, 404)
        edits = body.get("edits") or {}
        if not isinstance(edits, dict):
            return _json(h, {"ok": False, "msg": "edits 必须是对象",
                             "field_errors": []}, 400)
        if body.get("skip_optimizers"):
            try:
                mobile._bypass_optimizers(prompt)
            except Exception:
                pass
        changed = mobile._apply_edits(prompt, edits)
        prompt = _drop_stale_caption(prompt, edits)
        if body.get("random_seed", True):
            mobile._randomize_seed(prompt)
        if body.get("dry"):
            _ct = ""
            for _nd in prompt.values():
                if isinstance(_nd, dict):
                    _v = (_nd.get("inputs") or {}).get("character_tags")
                    if isinstance(_v, str) and _v.strip():
                        _ct = _v
                        break
            return _json(h, {"ok": True, "dry": True, "changed": changed,
                             "field_errors": [], "character_tags": str(_ct)[:120]})
        try:
            mobile.capture_prompt(prompt, inherit_from=pset)      # 与面板提交一致：进预设库
        except Exception:
            pass
        status, resp = _submit_prompt(prompt)
        if not isinstance(resp, dict):
            resp = {}
        ferr = mobile._field_errors(resp)      # 唯一实现，不复制
        if not ferr and status >= 400:
            _eobj = resp.get("error")
            _emsg = _eobj.get("message") if isinstance(_eobj, dict) else _eobj
            ferr = [{"node": "", "key": "", "msg": str(_emsg or "提交失败")[:160],
                     "type": "server"}]
        ok = (not ferr) and (not resp.get("node_errors"))
        if ok and resp.get("prompt_id"):
            _OUR_JOB_IDS.add(str(resp.get("prompt_id")))
        out = {"ok": ok, "changed": changed, "field_errors": ferr,
               "prompt_id": resp.get("prompt_id"), "number": resp.get("number"),
               "resp": resp}
        if not ok:
            out["msg"] = ferr[0]["msg"] if ferr else "提交失败"
        _json(h, out)
    except Exception as e:
        _json(h, {"ok": False, "msg": str(e)[:200],
                  "field_errors": [{"node": "", "key": "", "msg": str(e)[:160],
                                    "type": "server"}]})


def ep_ai_config(h, q):
    """读/写 App 里的 AI 服务配置（provider / base_url / api_key / model）"""
    import ai_assist
    if getattr(h, "command", "GET") == "POST":
        body = _read_json(h)
        base_url = (body.get("base_url") or "").strip()
        api_key = (body.get("api_key") or "").strip()
        model = (body.get("model") or "").strip()
        provider = (body.get("provider") or "custom").strip()
        if not base_url or not model:
            return _err(h, "base_url 和 model 必填")
        # api_key 留空且原来有 → 沿用旧值；本地 Ollama 允许留空
        if not api_key:
            old = ai_assist.load_user_config() or {}
            api_key = old.get("api_key") or ""
        if not api_key and (":11434" in base_url or provider.lower() == "ollama"):
            api_key = "ollama"
        ai_assist.save_user_config({
            "provider": provider,
            "base_url": base_url, "api_key": api_key, "model": model,
        })
        _json(h, {"ok": True, "saved": True})
        return
    cfg = ai_assist.load_user_config() or {}
    key = cfg.get("api_key") or ""
    if cfg:
        using = "app"
    elif ai_assist.has_plugin_service():
        using = "plugin"
    else:
        using = "none"
    _json(h, {
        "ok": True,
        "provider": cfg.get("provider") or "",
        "base_url": cfg.get("base_url") or "",
        "model": cfg.get("model") or "",
        "api_key_set": bool(key),
        "api_key_hint": ("****" + key[-4:]) if len(key) > 4 else ("****" if key else ""),
        "using": using,
    })


def ep_ai_test(h, q):
    """测试 AI 服务连通性"""
    import ai_assist
    body = _read_json(h)
    ok, msg, ms = ai_assist.test_service(body if isinstance(body, dict) and body.get("base_url") else None)
    _json(h, {"ok": ok, "msg": msg, "latency_ms": ms}, 200 if ok else 400)


def ep_settings(h, q):
    """读/写网关通用设置（灵感图源 / 外网代理 / 画师前缀 / Danbooru 凭据 + 运行自检）"""
    if getattr(h, "command", "GET") == "POST":
        body = _read_json(h)
        patch = {}
        if "inspire_source" in body:
            src = str(body.get("inspire_source") or "off").strip().lower()
            if src not in ("off", "safebooru", "danbooru"):
                return _err(h, "不支持的图源: %s" % src)
            patch["inspire_source"] = src
        if "http_proxy" in body:
            patch["http_proxy"] = str(body.get("http_proxy") or "").strip()
        if "artist_prefix" in body:
            ap = str(body.get("artist_prefix") or "auto").strip()
            patch["artist_prefix"] = ap
        if patch:
            config.save_app_settings(patch)
            if "artist_prefix" in patch:
                try:
                    import tags
                    tags.invalidate_artist_cache()
                except Exception:
                    pass
        # 可选更新 Danbooru 认证文件（仅在传入对应键时修改，留空 api_key 保留旧密钥）
        if "danbooru_login" in body or "danbooru_api_key" in body:
            cur_auth = {}
            try:
                with open(DANBOORU_AUTH_FILE, encoding="utf-8") as f:
                    cur_auth = json.load(f) or {}
            except Exception:
                cur_auth = {}
            new_login = str(body.get("danbooru_login") if "danbooru_login" in body else cur_auth.get("login") or "").strip()
            new_key = str(body.get("danbooru_api_key") or "").strip()
            if not new_key and new_login:
                new_key = str(cur_auth.get("api_key") or "").strip()
            if new_login and new_key:
                with open(DANBOORU_AUTH_FILE, "w", encoding="utf-8") as f:
                    json.dump({"login": new_login, "api_key": new_key}, f, ensure_ascii=False, indent=2)
            elif not new_login and os.path.isfile(DANBOORU_AUTH_FILE):
                try:
                    os.remove(DANBOORU_AUTH_FILE)
                except Exception:
                    pass
            _danbooru_auth["loaded"] = False
        _json(h, {"ok": True, "saved": True, "inspire_source": config.inspire_source()})
        return

    # GET：返回当前设置 + 轻量运行自检
    db_login, db_key = "", ""
    try:
        with open(DANBOORU_AUTH_FILE, encoding="utf-8") as f:
            d = json.load(f) or {}
        db_login = str(d.get("login") or "").strip()
        db_key = str(d.get("api_key") or "").strip()
    except Exception:
        pass

    comfy_online, comfy_ver = False, ""
    try:
        st = _comfy("/system_stats", timeout=3)
        comfy_online = True
        comfy_ver = str((st.get("system") or {}).get("comfyui_version") or "")
    except Exception:
        pass
    out_d = config.comfy_output_dir()
    out_ok = bool(out_d and os.path.isdir(out_d))
    try:
        import tags as _tags_mod
        tag_mode = "plugin" if _tags_mod._has_anima_plugin() else "builtin"
    except Exception:
        tag_mode = "builtin"

    _json(h, {
        "ok": True,
        "inspire_source": config.inspire_source(),
        "http_proxy": config.http_proxy(),
        "artist_prefix": config.artist_tag_prefix(),
        "danbooru_login": db_login,
        "danbooru_key_set": bool(db_key),
        "danbooru_key_hint": ("****" + db_key[-4:]) if len(db_key) > 4 else ("****" if db_key else ""),
        "diagnostics": {
            "comfy_online": comfy_online,
            "comfy_version": comfy_ver,
            "output_dir_ok": out_ok,
            "output_dir": out_d or "",
            "tag_mode": tag_mode,
        },
    })


# ---------------------------------------------------------------- AI 标签校准
ALIGN_FIELDS = ("quality_prompt", "artist_tags", "character_tags",
                "clothing_tags", "pose_tags", "background_tags", "extra_prompt")
ALIGN_LOCKED = ("quality_prompt", "artist_tags")

# 画质段只允许这些词（Anima 约定），自由发挥会把质量打崩
QUALITY_WHITELIST = {
    "score_1", "score_2", "score_3", "score_4", "score_5", "score_6",
    "score_7", "score_8", "score_9", "newest", "masterpiece", "best quality",
    "highres", "absurdres", "ultra detailed", "detail eyes", "explicit",
    "very aesthetic", "aesthetic", "high quality", "good quality",
}
TAG_CACHE_FILE = os.path.join(HERE, "tag_exists_cache.json")
_TAG_CACHE = {}



def _tag_cache_load():
    global _TAG_CACHE
    if _TAG_CACHE:
        return _TAG_CACHE
    try:
        with open(TAG_CACHE_FILE, encoding="utf-8") as f:
            d = json.load(f)
            if isinstance(d, dict):
                _TAG_CACHE = d
    except Exception:
        _TAG_CACHE = {}
    return _TAG_CACHE


def _tag_cache_save():
    try:
        with open(TAG_CACHE_FILE, "w", encoding="utf-8") as f:
            json.dump(_TAG_CACHE, f, ensure_ascii=False)
    except Exception:
        pass


_SEP_RE = re.compile(r"[,，、;；]+")


def _split_tags(text):
    """按中英文逗号/顿号/分号切分标签，去空白与空项"""
    return [x.strip() for x in _SEP_RE.split(str(text or "")) if x.strip()]


def _norm_tag(t):
    """下划线转空格、去多余空白、去掉首尾标点、小写"""
    s = str(t or "").strip()
    s = _SEP_RE.sub(" ", s)
    s = s.strip(" .。").strip().lower().replace("_", " ")
    return re.sub(r"\s+", " ", s).strip()


_APPEAR_RE = re.compile(
    "(?<![a-z])(black|white|silver|blonde|brown|pink|blue|red|purple|green|orange|grey|gray)"
    "(?: hair| eyes)(?![a-z])"
    "|(?<![a-z])(long hair|short hair|very long hair|twintails|ponytail|braid|bangs|ahoge|"
    "hair bun|side ponytail|drill hair|messy hair|curly hair|straight hair)(?![a-z])"
    "|(?<![a-z])(large breasts|flat chest|thick thighs|slender legs|muscular)(?![a-z])",
    re.I)

KIND_INDEX_FILE = os.path.join(HERE, "tag_kind_index.json")
_KIND_INDEX = {}


def _kind_of(tag):
    """查这个标签属于 clothing / pose / background 哪一类（本地索引）"""
    global _KIND_INDEX
    if not _KIND_INDEX:
        try:
            with open(KIND_INDEX_FILE, encoding="utf-8") as f:
                d = json.load(f)
                if isinstance(d, dict):
                    _KIND_INDEX = d
        except Exception:
            _KIND_INDEX = {}
    return _KIND_INDEX.get(_norm_tag(tag))


FIELD_OF_KIND = {"clothing": "clothing_tags", "pose": "pose_tags",
                 "background": "background_tags"}


def _tag_local_known(tag):
    try:
        with open(os.path.join(HERE, "tag_meta.json"), encoding="utf-8") as f:
            meta = json.load(f).get("tags") or {}
        return tag in meta
    except Exception:
        return False


def _tag_remote_known(tag):
    """查 Danbooru 是否存在该标签（带本地缓存）"""
    cache = _tag_cache_load()
    if tag in cache:
        return bool(cache[tag])
    if config.inspire_source() == "off":
        return None
    try:
        import json as _j
        auth = {}
        try:
            with open(os.path.join(HERE, "danbooru_auth.json"), encoding="utf-8") as f:
                auth = _j.load(f)
        except Exception:
            pass
        qs = "search[name_matches]=%s&limit=1&only=name,post_count" % (
            urllib.parse.quote(tag, safe=""))
        if auth.get("login") and auth.get("api_key"):
            qs += "&login=%s&api_key=%s" % (urllib.parse.quote(auth["login"]),
                                            urllib.parse.quote(auth["api_key"]))
        url = "https://danbooru.donmai.us/tags.json?" + qs
        req = urllib.request.Request(url, headers={"User-Agent": "ComfyNori/1.0"})
        with config.urlopen_remote(req, timeout=12) as r:
            rows = json.loads(r.read().decode("utf-8", "ignore") or "[]")
        ok = any(_norm_tag(x.get("name")) == _norm_tag(tag)
                 for x in rows if isinstance(x, dict))
    except Exception:
        ok = None            # 查询失败：不判定为未知
    cache[tag] = 1 if ok else 0
    _tag_cache_save()
    return None if ok is None else bool(ok)


def _tags_known_bulk(tags):
    """并行校验一批标签：先看本地库，再问 Danbooru"""
    import concurrent.futures as _cf
    out = {}
    todo = []
    for t in tags:
        if _tag_local_known(t):
            out[t] = True
        else:
            todo.append(t)
    if todo:
        try:
            with _cf.ThreadPoolExecutor(max_workers=4) as ex:
                for t, r in zip(todo, ex.map(_tag_remote_known, todo)):
                    out[t] = (True if r is None else r)   # 查询失败按"未知"放过
        except Exception:
            for t in todo:
                out[t] = True
    return out


def _evidence_ok(evidence, desc):
    ev = str(evidence or "").strip().strip('"').strip("'")
    if not ev:
        return False
    if len(ev) > 24:
        return False
    return ev in desc


def _comfy_busy():
    try:
        import mobile as _m
        q = _m._get(_m.COMFY + "/queue", timeout=6)
        if isinstance(q, dict):
            return bool(q.get("queue_running") or q.get("queue_pending"))
    except Exception:
        pass
    return False


def ep_ai_align(h, q):
    """按描述校准标签：只给建议，不改表单"""
    import ai_assist
    import mobile
    body = _read_json(h)
    desc = (body.get("desc") or "").strip()
    if not desc:
        return _err(h, "描述不能为空")
    if len(desc) > 800:
        desc = desc[:800]
    if _comfy_busy():
        return _json(h, {"ok": False, "msg": "正在生成，稍后再试（避免抢显存）",
                         "busy": True}, 429)

    preset = body.get("preset") or None
    fields = {}
    title = ""
    raw_fields = body.get("fields")
    if isinstance(raw_fields, dict):
        fields = {k: str(raw_fields.get(k) or "") for k in ALIGN_FIELDS}
    else:
        try:
            form = mobile._form(preset)
            title = form.get("title") or ""
            for x in (form.get("texts") or []):
                k = str(x.get("key") or "")
                if k in ALIGN_FIELDS:
                    fields[k] = str(x.get("value") or "")
        except Exception as e:
            return _err(h, "读不到工作流: %s" % str(e)[:80])
    if not any(fields.values()):
        return _err(h, "当前没有可参考的标签")

    t0 = time.time()
    sug, err = ai_assist.suggest_align(desc, fields, title)
    if not sug:
        return _json(h, {"ok": False, "msg": err or "建议生成失败"}, 502)

    # ---- 服务端校验 ----
    changes = []
    dropped = []
    need_check = []
    for ch in (sug.get("changes") or []):
        if not isinstance(ch, dict):
            continue
        fld = str(ch.get("field") or "").strip()
        if fld not in ALIGN_FIELDS:
            dropped.append({"field": fld, "why": "不认识的字段"})
            continue
        _allow = bool(body.get("allow_locked"))
        if fld == "quality_prompt":
            _allow = bool(body.get("allow_quality")) or _allow
        elif fld == "artist_tags":
            _allow = bool(body.get("allow_artist")) or _allow
        if fld in ALIGN_LOCKED and not _allow:
            dropped.append({"field": fld, "why": "该字段默认锁定"})
            continue
        removes = [_norm_tag(x) for x in (ch.get("remove") or []) if _norm_tag(x)]
        if fld == "character_tags":
            _orig = {_norm_tag(x) for x in _split_tags(fields.get("character_tags"))}
            _gender = {"1girl", "1boy", "solo", "multiple girls", "multiple boys",
                       "1girl, 1boy", "crossdressing", "trap"}
            _keep = []
            for r in removes:
                if r in _orig and r not in _gender:
                    dropped.append({"field": fld, "tag": r, "why": "不能删除角色名"})
                else:
                    _keep.append(r)
            removes = _keep
        adds = []
        for a in (ch.get("add") or []):
            if isinstance(a, str):
                a = {"tag": a, "evidence": ""}
            if not isinstance(a, dict):
                continue
            tag = _norm_tag(a.get("tag"))
            ev = a.get("evidence") or ""
            if not tag:
                continue
            if not _evidence_ok(ev, desc):
                dropped.append({"field": fld, "tag": tag, "why": "证据不在描述里"})
                continue
            if fld == "quality_prompt" and tag not in QUALITY_WHITELIST:
                dropped.append({"field": fld, "tag": tag, "why": "不在画质白名单"})
                continue
            if fld == "artist_tags":
                if not tag.startswith("@"):
                    dropped.append({"field": fld, "tag": tag, "why": "画师必须带 @"})
                    continue
                _known_artist = False
                try:
                    import tags as _tg
                    for _x in _tg.search("artist", tag.lstrip("@"), 3):
                        if _norm_tag(_x.get("t")).lstrip("@") == tag.lstrip("@"):
                            _known_artist = True
                            break
                except Exception:
                    _known_artist = True
                if not _known_artist:
                    dropped.append({"field": fld, "tag": tag, "why": "画师库里没有"})
                    continue
            adds.append({"tag": tag, "evidence": ev})
            need_check.append(tag)
        if removes or adds:
            changes.append({"field": fld, "remove": removes, "add": adds,
                            "why": str(ch.get("why") or "")[:120]})

    # ---- 分类重定向：放错栏的标签搬回正确字段 ----
    rerouted = []
    for ch in changes:
        fld = ch["field"]
        if fld in ("quality_prompt", "artist_tags", "character_tags", "extra_prompt"):
            continue
        keep = []
        for a in ch["add"]:
            if _APPEAR_RE.search(a["tag"]):
                want = "character_tags"
            else:
                kind = _kind_of(a["tag"])
                want = FIELD_OF_KIND.get(kind or "")
            if want and want != fld:
                rerouted.append({"tag": a["tag"], "from": fld, "to": want})
                ch_target = next((c for c in changes if c["field"] == want), None)
                if ch_target is None:
                    ch_target = {"field": want, "remove": [], "add": [],
                                 "why": "分类修正"}
                    changes.append(ch_target)
                if not any(x["tag"] == a["tag"] for x in ch_target["add"]):
                    ch_target["add"].append(a)
            else:
                keep.append(a)
        ch["add"] = keep

    known = _tags_known_bulk(sorted(set(need_check))) if need_check else {}
    unverified = sorted(t for t, ok in known.items() if not ok)

    # ---- 合成新字段 ----
    after = dict(fields)
    diff = {}
    for ch in changes:
        fld = ch["field"]
        cur = _split_tags(after.get(fld))
        cur_n = {_norm_tag(x): x for x in cur}
        for r in ch["remove"]:
            cur_n.pop(r, None)
        for a in ch["add"]:
            # 未验证的也写回，只是会在 unverified 里提示，避免把字段清空
            cur_n[a["tag"]] = a["tag"]
        new_val = ", ".join(cur_n.values())
        if not new_val.strip():          # 兜底：不允许把字段清空
            new_val = str(fields.get(fld) or "")
        after[fld] = new_val
        removed = [x for x in ch["remove"] if x]
        added = [a["tag"] for a in ch["add"]]
        if removed or added:
            diff[fld] = {"removed": removed, "added": added, "why": ch["why"]}

    # ---- 兜底：性别反转关键词必须联动 extra_prompt ----
    _gs = ("男娘", "伪娘", "性转", "变性", "变成男", "男生版", "男性版",
           "女装少年", "男の娘", "性別反転", "换成男性")
    if any(k in desc for k in _gs):
        # 性别标签写进 character_tags（角色栏），并从 extra_prompt 清掉 1girl
        for _fld in ("character_tags", "extra_prompt"):
            cur = _split_tags(after.get(_fld))
            low = [x.lower() for x in cur]
            removed, added = [], []
            if "1girl" in low:
                cur = [x for x in cur if x.lower() != "1girl"]
                low = [x.lower() for x in cur]
                removed.append("1girl")
            if _fld == "character_tags":
                for need in ("1boy", "crossdressing", "trap"):
                    if need not in low:
                        cur.append(need)
                        added.append(need)
            if removed or added:
                after[_fld] = ", ".join(cur)
                d = diff.setdefault(_fld, {"removed": [], "added": [], "why": ""})
                d["removed"] = list(dict.fromkeys(list(d.get("removed") or []) + removed))
                d["added"] = list(dict.fromkeys(list(d.get("added") or []) + added))
                if not d.get("why"):
                    d["why"] = "描述要求男娘/性转，性别标签并入角色栏"

    # ---- 发色冲突：描述指定的颜色优先，其它颜色删掉 ----
    try:
        import zh_tags as _zt3
        _COLOR_ZH = {"black hair": "黑发", "white hair": "白发", "silver hair": "银发",
                     "blonde hair": "金发", "brown hair": "棕发", "pink hair": "粉发",
                     "blue hair": "蓝发", "red hair": "红发", "purple hair": "紫发",
                     "green hair": "绿发", "orange hair": "橙发", "grey hair": "灰发"}
        _want = [_en for _en, _zh in _COLOR_ZH.items() if _zh in desc]
        if _want:
            _ch = _split_tags(after.get("character_tags"))
            _drop = [x for x in _ch if x.lower() in _COLOR_ZH and x.lower() not in _want]
            if _drop:
                _ch = [x for x in _ch if x not in _drop]
                after["character_tags"] = ", ".join(_ch)
                _d = diff.setdefault("character_tags", {"removed": [], "added": [], "why": ""})
                _d["removed"] = list(dict.fromkeys(list(_d.get("removed") or []) + _drop))
                if not _d.get("why"):
                    _d["why"] = "描述指定的发色优先，冲突颜色已移除"
    except Exception:
        pass

    # ---- 词典兜底：描述里的常见词直接补标签（不依赖模型） ----
    _dict_applied = []
    try:
        import zh_tags as _zt2
        _zh_items = sorted(getattr(_zt2, "ZH_TAG_DICT", {}).items(),
                           key=lambda kv: len(kv[0]), reverse=True)
        _used_span = []
        for _zh, _en in _zh_items:
            _pos = desc.find(_zh)
            if _pos < 0:
                continue
            # 长词优先：被更长匹配覆盖的短词跳过（双马尾 ≠ 马尾）
            if any(_pos >= _a and _pos + len(_zh) <= _b for _a, _b in _used_span):
                continue
            _used_span.append((_pos, _pos + len(_zh)))
            _toks = [x.strip() for x in str(_en).split(",") if x.strip()]
            for _t in _toks:
                if _t.lower() in ("1girl", "1boy", "solo"):
                    continue
                if _APPEAR_RE.search(_t) or any(
                        x in _zh for x in ("发", "眼", "瞳", "胸", "腿", "体型")):
                    _fld = "character_tags"       # 外观永远归角色栏
                else:
                    _kind = _kind_of(_t)
                    _fld = FIELD_OF_KIND.get(_kind or "")
                if not _fld:
                    continue
                _cur = _split_tags(after.get(_fld))
                if _t.lower() in [x.lower() for x in _cur]:
                    continue
                _cur.append(_t)
                after[_fld] = ", ".join(_cur)
                _d = diff.setdefault(_fld, {"removed": [], "added": [], "why": ""})
                _d["added"] = list(dict.fromkeys(list(_d.get("added") or []) + [_t]))
                if not _d.get("why"):
                    _d["why"] = "词典兜底"
                _dict_applied.append({"tag": _t, "field": _fld})
    except Exception:
        pass

    # ---- 去重：性别标签只保留在角色栏 ----
    _GENDER_TOKS = {"1girl", "1boy", "solo", "crossdressing", "trap", "otoko no ko"}
    try:
        _ch_toks = _split_tags(after.get("character_tags"))
        _ch_low = {x.lower() for x in _ch_toks}
        if _ch_low & _GENDER_TOKS:
            _ex = _split_tags(after.get("extra_prompt"))
            _dup = [x for x in _ex if x.lower() in _ch_low and x.lower() in _GENDER_TOKS]
            if _dup:
                _ex = [x for x in _ex if x.lower() not in _ch_low or x.lower() not in _GENDER_TOKS]
                after["extra_prompt"] = ", ".join(_ex)
                d = diff.setdefault("extra_prompt", {"removed": [], "added": [], "why": ""})
                d["removed"] = list(dict.fromkeys(list(d.get("removed") or []) + _dup))
                if not d.get("why"):
                    d["why"] = "性别标签重复，已在角色栏保留"
    except Exception:
        pass

    # ---- 兜底：描述里的发色/瞳色/体型，确定性补进 character_tags ----
    try:
        import zh_tags as _zt
        _APP_KEEP = ("发", "眼", "瞳", "胸", "腿", "体型", "巨乳", "平胸", "贫乳")
        _ch = _split_tags(after.get("character_tags"))
        _chl = [x.lower() for x in _ch]
        _app_added = []
        for _k, _v in getattr(_zt, "ZH_TAG_DICT", {}).items():
            if not any(t in _k for t in _APP_KEEP):
                continue
            if _k not in desc:
                continue
            for _t in [x.strip() for x in str(_v).split(",") if x.strip()]:
                if _t.lower() not in _chl and _t.lower() not in ("1girl", "1boy", "solo"):
                    _ch.append(_t)
                    _chl.append(_t.lower())
                    _app_added.append(_t)
        if _app_added:
            after["character_tags"] = ", ".join(_ch)
            d = diff.setdefault("character_tags", {"removed": [], "added": [], "why": ""})
            d["added"] = list(dict.fromkeys(list(d.get("added") or []) + _app_added))
            if not d.get("why"):
                d["why"] = "描述提到的外观补进角色栏"

    except Exception:
        pass

    # ---- 清洗：画师名 / 画质词 / 标签术语 不许出现在自然语言里 ----
    _cap = str(sug.get("caption") or "").strip()
    _ban = []
    for _a in str(fields.get("artist_tags") or "").split(","):
        _n = _a.strip().lstrip("@").strip()
        if _n:
            _ban.append(_n)
    _ban += ["score_7", "score_8", "score_9", "masterpiece", "best quality",
             "newest", "highres", "high quality", "ultra detailed", "absurdres",
             "1girl", "1boy", "solo", "fullbody", "full body"]
    _low = _cap.lower()
    _hit = [b for b in _ban if b and b.lower() in _low]
    if _hit:
        # 整句丢弃：删词会留下病句
        _parts = re.split(r"(?<=[.!?])\s+", _cap)
        _keep = [x for x in _parts if x and not any(
            b.lower() in x.lower() for b in _hit)]
        if _keep:
            _cap = " ".join(_keep)
        else:
            for b in _hit:
                _cap = re.sub(re.escape(b), "", _cap, flags=re.I)
            _cap = re.sub(r"\s{2,}", " ", _cap).strip(" ,.")

    try:
        with open(os.path.join(HERE, "ai_debug.log"), "a", encoding="utf-8") as _f:
            _f.write(json.dumps({"ts": int(time.time()), "desc": desc,
                                 "fields": fields, "caption": _cap,
                                 "diff": diff, "leak": _hit},
                                ensure_ascii=False) + chr(10))
    except Exception:
        pass

    return _json(h, {
        "ok": True,
        "caption": _cap,
        "fields_before": fields,
        "fields_after": after,
        "diff": diff,
        "conflicts": [str(x)[:160] for x in (sug.get("conflicts") or []) if str(x).strip()],
        "notes": str(sug.get("notes") or "")[:200],
        "dropped": dropped[:10],
        "rerouted": rerouted[:10],
        "dict_filled": _dict_applied[:10],
        "unverified": unverified[:10],
        "locked": list(ALIGN_LOCKED),
        "ms": int((time.time() - t0) * 1000),
    })


def ep_ai_prompt(h, q):
    """生成一段英文自然语言描述（可基于当前标签，或按用户中文描述）"""
    import ai_assist
    import mobile
    body = _read_json(h)
    desc = (body.get("desc") or "").strip()
    tags_text = (body.get("tags") or "").strip()
    preset = body.get("preset") or None
    if not tags_text and body.get("from_tags"):
        try:
            form = mobile._form(preset)
            chunks = []
            for x in form.get("texts", []):
                grp = (x.get("group") or "")
                if "负面" in grp:
                    continue
                v = (x.get("value") or "").strip()
                if v:
                    chunks.append(v)
            tags_text = ", ".join(chunks)
        except Exception:
            pass
    text, err = ai_assist.compose_natural_language(
        desc=desc, tags_text=tags_text, extra=body.get("extra") or ""
    )
    if err or not text:
        return _err(h, err or "生成失败")
    _json(h, {"ok": True, "text": text})


def ep_ai_chat(h, q):
    """自然语言 → 参数改动（不直接提交，先给 diff）"""
    import mobile
    import ai_assist
    n = body = _read_json(h)
    text = (body.get("query") or "").strip()
    if not text:
        return _err(h, "query 不能为空")
    preset = body.get("preset") or None
    form = mobile._form(preset) if preset else mobile._form()
    if not form.get("ok"):
        return _err(h, form.get("msg") or "表单不可用")
    r = ai_assist.plan(form, text, body.get("history"))
    if not r.get("ok"):
        return _err(h, r.get("msg") or "AI 失败")
    # 附上"改动后的可读预览"
    preview = []
    for nid, kv in (r.get("edits") or {}).items():
        for k, v in kv.items():
            preview.append({"node": nid, "key": k, "value": v})
    _json(h, {"ok": True, "reply": r.get("reply"), "edits": r.get("edits"),
              "preview": preview, "problems": r.get("problems"), "model": r.get("model")})


# ---------------- 路由 ----------------


def handle(h, path, parsed):
    q = parse_qs(parsed.query)

    # 无需 token 的端点
    if path == "/api/v1/ping":
        return ep_ping(h, q)
    if path == "/api/v1/auth/token":
        return ep_auth_token(h, q)

    if not authed(h):
        return _err(h, "unauthorized", 401)

    if path in GET_ROUTES:
        return GET_ROUTES[path](h, q)
    if path in POST_ROUTES and (h.command or "").upper() == "POST":
        return POST_ROUTES[path](h, q)

    if path == "/api/v1/jobs" and (h.command or "").upper() == "GET":
        return ep_jobs_history(h, q)

    if path.startswith("/api/v1/job/"):
        rest = path[len("/api/v1/job/"):]
        if rest.endswith("/cancel") and (h.command or "").upper() == "POST":
            return ep_job_cancel(h, rest[:-len("/cancel")], q)
        if rest.endswith("/rerun") and (h.command or "").upper() == "POST":
            return ep_job_rerun(h, rest[:-len("/rerun")], q)
        return ep_job_status(h, rest, q)

    if path == "/api/v1/jobs":
        return _err(h, "method not allowed", 405)

    if path.startswith("/api/v1/workflows/"):
        return ep_workflow_detail(h, path[len("/api/v1/workflows/"):], q)

    return _err(h, "not found", 404)


# ---------------- 任务状态与历史（v1 补充） ----------------
def _queue_ids():
    """返回 (running_ids, pending_ids)"""
    try:
        q = _comfy("/queue", timeout=10)
    except Exception:
        return [], []
    run = [str(x[1]) for x in (q.get("queue_running") or [])]
    pend = [str(x[1]) for x in (q.get("queue_pending") or [])]
    return run, pend


def ep_job_status(h, jid, q):
    """单个任务状态：queued / running / done / failed"""
    run, pend = _queue_ids()
    if jid in run:
        # 顺手带上采样进度：App 底部状态条直接画进度条，不用点开拓扑图
        out = {"ok": True, "state": "running"}
        try:
            import monitor
            snap = monitor.snapshot()
            out["progress"] = {
                "node": snap.get("node") or "",
                "value": int(snap.get("value") or 0),
                "max": int(snap.get("max") or 0),
                "executed": len(snap.get("executed") or []),
                "running": bool(snap.get("running")),
                "preview_seq": int(snap.get("preview_seq") or 0),
            }
        except Exception:
            pass
        return _json(h, out)
    if jid in pend:
        idx = pend.index(jid) + 1
        return _json(h, {"ok": True, "state": "queued", "ahead": idx})
    try:
        hist = _comfy("/history?max_items=30", timeout=15)
    except Exception as e:
        return _err(h, "读不到历史: %s" % str(e)[:100], 502)
    item = hist.get(jid)
    if not item:
        try:
            import urllib.parse as _up
            item = (_comfy("/history/" + _up.quote(jid, safe=""), timeout=10) or {}).get(jid)
        except Exception:
            item = None
    if not item:
        return _json(h, {"ok": True, "state": "unknown"})
    status = (item.get("status") or {})
    ok = status.get("status_str", "success") == "success"
    images = []
    for node_out in (item.get("outputs") or {}).values():
        for im in (node_out.get("images") or []):
            if (im.get("type") or "output") != "output":
                continue
            images.append({"filename": im.get("filename"),
                           "subfolder": im.get("subfolder") or "",
                           "type": "output"})
    if ok and images:
        try:
            import mobile
            mobile.invalidate_scan_cache()
        except Exception:
            pass
        probe = item.get("prompt") or []
        meta = probe[3] if len(probe) > 3 else {}
        cid = str((meta or {}).get("client_id") or "")
        is_ours = cid.startswith("m-") or cid.startswith("api-") or cid == "gw" or (jid in _OUR_JOB_IDS)
        if is_ours:
            last = images[-1]
            fn = last.get("filename") or ""
            sub = (last.get("subfolder") or "").strip("/")
            if fn:
                _record_app_outputs([(sub + "/" + fn) if sub else fn])
    return _json(h, {"ok": True, "state": "done" if ok else "failed",
                     "images": images,
                     "duration": status.get("duration"),
                     "messages": len(status.get("messages") or [])})


LORA_CLASSES = ("LoraLoader", "LoraLoaderModelOnly")
GATEWAY_CLIENT = "gw"   # 与 monitor.py 保持一致


def _drop_stale_caption(prompt, edits):
    """改了角色/服装但 caption 没跟着改 → 把 caption 清空，避免旧描述盖过标签"""
    try:
        import mobile
        # 负面提示词也常常是长文本，但它绝对不是 caption —— 被清空就等于放开了
        # 所有负面约束。所以先把负面链路上的节点整体排除。
        try:
            _pos, _neg = mobile._cond_sets(prompt)
        except Exception:
            _pos, _neg = set(), set()
        # 找出 caption 类节点（长文本，且不是标签字段）
        cap_nodes = []
        for nid, node in prompt.items():
            if not isinstance(node, dict):
                continue
            if str(nid) in _neg and str(nid) not in _pos:
                continue
            ins = node.get("inputs") or {}
            for k, v in ins.items():
                if isinstance(v, str) and len(v) > 120 and k in ("value", "text", "string"):
                    cap_nodes.append((str(nid), k))
        if not cap_nodes:
            return prompt
        # 这次是否改了角色/服装
        changed = False
        for nid, patch in (edits or {}).items():
            for k in patch:
                if k in ("character_tags", "clothing_tags"):
                    changed = True
        if not changed:
            return prompt
        # 用户是否显式改了 caption
        for nid, k in cap_nodes:
            if str(nid) in (edits or {}) and k in (edits.get(str(nid)) or {}):
                return prompt
        for nid, k in cap_nodes:
            prompt[nid]["inputs"][k] = ""
        return prompt
    except Exception:
        return prompt


def _load_prompt_for_edit(preset):
    import mobile
    if preset:
        pr = mobile.load_preset(preset)
        if pr:
            return pr
    _, pr = mobile._last_prompt()
    return pr


def _lora_ids(prompt):
    return [k for k, v in prompt.items()
            if isinstance(v, dict) and v.get("class_type") in LORA_CLASSES]


def _consumers(prompt):
    out = {}
    for nid, node in prompt.items():
        if not isinstance(node, dict):
            continue
        for k, v in (node.get("inputs") or {}).items():
            if isinstance(v, list) and len(v) == 2:
                out.setdefault(str(v[0]), []).append((nid, k, v[1]))
    return out


def _stack_nodes(prompt):
    return [k for k, v in prompt.items()
            if isinstance(v, dict) and "Lora Loader Stack" in (v.get("class_type") or "")]


def _stack_slot_free(prompt, nid):
    ins = prompt[nid].get("inputs") or {}
    for i in range(1, 9):
        k = "lora_0%d" % i
        if k in ins:
            v = ins.get(k)
            if not isinstance(v, str) or not v or v == "None":
                return i
    return None


def _stack_append_slot(prompt, nid):
    """堆栈节点：接在最后一个非空槽后面，而不是补中间的空洞

    补空洞会让界面看起来像「刚删掉的那个又回来了」。
    """
    ins = prompt[nid].get("inputs") or {}
    keys = [i for i in range(1, 9) if ("lora_0%d" % i) in ins]
    if not keys:
        return None
    used = [i for i in keys
            if isinstance(ins.get("lora_0%d" % i), str)
            and ins.get("lora_0%d" % i) not in ("", "None")]
    nxt = (max(used) + 1) if used else keys[0]
    if nxt in keys:
        return nxt
    return _stack_slot_free(prompt, nid)


def _compact_stack(prompt, nid):
    """把堆栈里的 LoRA 往前挤，删掉中间一槽后不留空洞

    界面上的「LoRA 槽 N」是按槽号显示的，留洞会让人以为参数串位了。
    """
    node = prompt.get(str(nid))
    if not isinstance(node, dict):
        return prompt
    if "Lora Loader Stack" not in (node.get("class_type") or ""):
        return prompt
    ins = node.get("inputs") or {}
    slots = []
    for i in range(1, 9):
        v = ins.get("lora_0%d" % i)
        if isinstance(v, str) and v and v != "None":
            slots.append((v, ins.get("strength_0%d" % i, 1.0)))
    idx = 0
    for i in range(1, 9):
        k = "lora_0%d" % i
        if k not in ins:
            continue
        sk = "strength_0%d" % i
        if idx < len(slots):
            ins[k] = slots[idx][0]
            if sk in ins:
                ins[sk] = slots[idx][1]
            idx += 1
        else:
            ins[k] = "None"
            if sk in ins:
                ins[sk] = 0.0
    return prompt


def _add_lora(prompt, name, sm, sc):
    import copy
    # 优先塞进 LoRA 堆栈的空槽
    for nid in _stack_nodes(prompt):
        slot = _stack_append_slot(prompt, nid)
        if slot:
            prompt[nid]["inputs"]["lora_0%d" % slot] = name
            prompt[nid]["inputs"]["strength_0%d" % slot] = sm
            return prompt, nid
    ids = _lora_ids(prompt)
    cons = _consumers(prompt)
    tail = None
    for lid in ids:
        outs = cons.get(lid, [])
        if outs and all(str(c[0]) not in ids for c in outs):
            tail = lid
            break
    if tail is None and ids:
        tail = ids[-1]
    new_id = str(max(int(k) for k in prompt.keys() if str(k).isdigit()) + 1)
    if tail is None:
        # 从工作流里实际定位模型与 CLIP 源节点，不要写死 120/121
        model_ref, clip_ref = None, None
        for nid2, nd2 in prompt.items():
            if not isinstance(nd2, dict):
                continue
            ct2 = nd2.get("class_type", "")
            if ct2 == "CheckpointLoaderSimple":
                model_ref = model_ref or [str(nid2), 0]
                clip_ref = clip_ref or [str(nid2), 1]
            elif ct2 == "UNETLoader" and not model_ref:
                model_ref = [str(nid2), 0]
            elif ct2 in ("CLIPLoader", "DualCLIPLoader") and not clip_ref:
                clip_ref = [str(nid2), 0]
        if not model_ref or not clip_ref:
            for nid2, nd2 in prompt.items():
                if not isinstance(nd2, dict):
                    continue
                ins2 = nd2.get("inputs") or {}
                if not model_ref and isinstance(ins2.get("model"), list) and len(ins2["model"]) == 2:
                    model_ref = list(ins2["model"])
                if not clip_ref and isinstance(ins2.get("clip"), list) and len(ins2["clip"]) == 2:
                    clip_ref = list(ins2["clip"])
        model_ref = model_ref or ["120", 0]
        clip_ref = clip_ref or ["121", 0]
        prompt[new_id] = {"class_type": "LoraLoader", "inputs": {
            "model": list(model_ref), "clip": list(clip_ref), "lora_name": name,
            "strength_model": sm, "strength_clip": sc}}
        for nid2, nd2 in prompt.items():
            if str(nid2) == new_id or not isinstance(nd2, dict):
                continue
            ins2 = nd2.get("inputs") or {}
            for k2, v2 in list(ins2.items()):
                if not (isinstance(v2, list) and len(v2) == 2):
                    continue
                if v2 == model_ref:
                    ins2[k2] = [new_id, 0]
                elif v2 == clip_ref:
                    ins2[k2] = [new_id, 1]
        return prompt, new_id
    src = prompt[tail]["inputs"]
    prompt[new_id] = {"class_type": "LoraLoader", "inputs": {
        "model": [tail, 0],
        "clip": src.get("clip") if src.get("clip") else [tail, 1],
        "lora_name": name,
        "strength_model": sm,
        "strength_clip": sc}}
    for nid, key, slot in cons.get(tail, []):
        if str(nid) in ids:
            continue
        prompt[nid]["inputs"][key] = [new_id, slot]
    return prompt, new_id


def _remove_lora(prompt, nid, slot=None):
    nid = str(nid)
    # 堆栈节点：清空指定槽位
    node = prompt.get(nid)
    if isinstance(node, dict) and "Lora Loader Stack" in (node.get("class_type") or ""):
        if slot:
            ins = node.get("inputs") or {}
            if slot in ins:
                ins[slot] = "None"
                sk = "strength_" + slot.split("_")[-1]
                if sk in ins:
                    ins[sk] = 0.0
                return prompt, True
        return prompt, False
    node = prompt.get(nid)
    if not isinstance(node, dict):
        return prompt, False
    ins = node.get("inputs") or {}
    model_src = ins.get("model")
    clip_src = ins.get("clip")
    for other in prompt.values():
        if not isinstance(other, dict):
            continue
        oi = other.get("inputs") or {}
        for k, v in list(oi.items()):
            if isinstance(v, list) and len(v) == 2 and str(v[0]) == nid:
                src = model_src if v[1] == 0 else clip_src
                if src:
                    oi[k] = list(src)
    prompt.pop(nid, None)
    return prompt, True


def ep_lora_add(h, q):
    """新增一个 LoRA 节点（接到链尾），结果存成新预设"""
    import copy
    import mobile
    body = _read_json(h)
    name = (body.get("name") or "").strip()
    if not name:
        return _err(h, "缺少 LoRA 名称")
    try:
        sm = float(body.get("strength_model", 1.0))
        sc = float(body.get("strength_clip", 1.0))
    except (TypeError, ValueError):
        sm, sc = 1.0, 1.0
    base = _load_prompt_for_edit(body.get("preset"))
    if not base:
        return _err(h, "找不到基础工作流", 404)
    prompt = copy.deepcopy(base)
    # App 上改过但还没提交的值先落进 prompt，否则增删一次就退回预设快照
    try:
        mobile._apply_edits(prompt, body.get("edits") or {})
    except Exception:
        pass
    prompt, nid = _add_lora(prompt, name, sm, sc)
    prompt = _compact_stack(prompt, nid)
    hsh = mobile.capture_prompt(prompt, inherit_from=body.get("preset"))
    f = mobile._form(hsh) if hsh else {}
    if isinstance(f, dict):
        f["id"] = hsh          # 表单要自带 id，否则 App 下一次操作就丢了预设
    _json(h, {"ok": True, "id": hsh, "node": nid, "form": f})


def ep_lora_remove(h, q):
    """删除（旁路）一个 LoRA 节点，结果存成新预设"""
    import copy
    import mobile
    body = _read_json(h)
    nid = str(body.get("node") or "")
    if not nid:
        return _err(h, "缺少节点号")
    base = _load_prompt_for_edit(body.get("preset"))
    if not base:
        return _err(h, "找不到基础工作流", 404)
    prompt = copy.deepcopy(base)
    try:
        mobile._apply_edits(prompt, body.get("edits") or {})
    except Exception:
        pass
    prompt, ok = _remove_lora(prompt, nid, body.get("slot"))
    if not ok:
        return _err(h, "该节点不是 LoRA", 400)
    prompt = _compact_stack(prompt, nid)
    hsh = mobile.capture_prompt(prompt, inherit_from=body.get("preset"))
    f = mobile._form(hsh) if hsh else {}
    if isinstance(f, dict):
        f["id"] = hsh
    _json(h, {"ok": True, "id": hsh, "form": f})


def _prompt_brief(prompt):
    """从 prompt 里提一个可读标题：模型名 + 保存前缀"""
    model = ""
    prefix = ""
    for n in (prompt or {}).values():
        if not isinstance(n, dict):
            continue
        ct = n.get("class_type", "")
        ins = n.get("inputs") or {}
        if ct in ("UNETLoader", "CheckpointLoaderSimple"):
            model = (ins.get("unet_name") or ins.get("ckpt_name") or "").replace(".safetensors", "")
        if ct == "SaveImage":
            prefix = ins.get("filename_prefix") or prefix
    bits = [b for b in (model, prefix) if b]
    return " · ".join(bits) or "未命名任务"


def ep_queue_detail(h, q):
    """队列明细（运行中 + 等待中）"""
    try:
        qd = _comfy("/queue", timeout=10)
    except Exception as e:
        return _err(h, "读不到队列: %s" % str(e)[:100], 502)

    def one(x):
        try:
            pid = str(x[1])
            prompt = x[2] or {}
            extra = x[3] if len(x) > 3 else {}
        except Exception:
            return None
        cid = ""
        try:
            cid = str((extra or {}).get("client_id") or "")
        except Exception:
            pass
        mine = cid.startswith("m-") or cid.startswith("api-") or cid == "gw"
        return {"id": pid, "title": _prompt_brief(prompt), "mine": mine}

    running = [r for r in (one(x) for x in (qd.get("queue_running") or [])) if r]
    pending = [r for r in (one(x) for x in (qd.get("queue_pending") or [])) if r]
    _json(h, {"ok": True, "running": running, "pending": pending,
              "running_n": len(running), "pending_n": len(pending)})


def ep_job_rerun(h, jid, q):
    """用历史里的同一份工作流再跑一次（新种子）"""
    import copy
    import mobile
    try:
        hist = _comfy("/history?max_items=120", timeout=20)
    except Exception as e:
        return _err(h, "读不到历史: %s" % str(e)[:100], 502)
    item = hist.get(jid)
    if not item:
        return _err(h, "找不到这个任务", 404)
    probe = item.get("prompt") or []
    if len(probe) < 3 or not isinstance(probe[2], dict):
        return _err(h, "该任务没有可复用的工作流", 400)
    prompt = copy.deepcopy(probe[2])
    try:
        mobile._randomize_seed(prompt)
    except Exception:
        pass
    try:
        mobile.capture_prompt(prompt)
    except Exception:
        pass
    body = json.dumps({"prompt": prompt,
                       "client_id": GATEWAY_CLIENT}).encode()
    try:
        req = urllib.request.Request(COMFY + "/prompt", data=body, method="POST",
                                     headers={"Content-Type": "application/json"})
        with urllib.request.urlopen(req, timeout=30) as r:
            resp = json.loads(r.read().decode() or "{}")
        if resp.get("prompt_id"):
            _OUR_JOB_IDS.add(str(resp.get("prompt_id")))
        _json(h, {"ok": True, "prompt_id": resp.get("prompt_id")})
    except Exception as e:
        _err(h, "重跑失败: %s" % str(e)[:120], 502)


def ep_job_cancel(h, jid, q):
    """取消任务（ComfyUI 只支持中断当前执行）"""
    try:
        body = json.dumps({"prompt_id": jid}).encode("utf-8")
        req = urllib.request.Request(COMFY + "/interrupt", data=body, method="POST",
                                     headers={"Content-Type": "application/json"})
        with urllib.request.urlopen(req, timeout=15) as r:
            r.read()
        _json(h, {"ok": True, "state": "interrupted"})
    except Exception as e:
        _err(h, "取消失败: %s" % str(e)[:120], 502)


def ep_jobs_history(h, q):
    """最近任务（来自 ComfyUI 历史）"""
    try:
        hist = _comfy("/history?max_items=40", timeout=20)
    except Exception as e:
        return _err(h, "读不到历史: %s" % str(e)[:100], 502)
    items = []
    for pid, item in hist.items():
        st = (item.get("status") or {})
        probe = item.get("prompt") or []
        meta = probe[3] if len(probe) > 3 else {}
        imgs = []
        for node_out in (item.get("outputs") or {}).values():
            for im in (node_out.get("images") or []):
                imgs.append({"filename": im.get("filename"),
                             "subfolder": im.get("subfolder") or ""})
        if not imgs:
            continue
        cid = str(meta.get("client_id") or "")
        items.append({
            "id": pid,
            "time": int((meta.get("create_time") or 0) / 1000),
            "state": "success" if st.get("status_str") == "success" else "failed",
            "images": imgs,
            "ours": cid.startswith("m-") or cid.startswith("api-") or cid == "gw",
        })
    items.sort(key=lambda x: (not x.get("ours"), -x["time"]))
    _json(h, {"ok": True, "items": items[:30]})


def _resolve_output(rel, sub, name):
    """把 (subfolder, filename) 还原成相对 output 的路径"""
    import mobile
    if rel:
        return rel
    base = (sub or "").strip("/")
    if base:
        return base + "/" + name
    return name


# ---------------- 路由表（放在所有定义之后） ----------------
def ep_preview(h, q):
    """返回当前生成任务的最新 WebSocket 实时预览帧（无帧时返回 204）"""
    try:
        import monitor
        data, ctype, seq = monitor.latest_preview()
    except Exception:
        data, ctype, seq = b"", "image/jpeg", 0
    if not data:
        return h._send(204, b"", "image/jpeg", {"Cache-Control": "no-store"})
    return h._send(200, data, ctype, {
        "Cache-Control": "no-store",
        "X-Preview-Seq": str(seq),
    })


GET_ROUTES = {
    "/api/v1/ping": ep_ping,
    "/api/v1/session": ep_session,
    "/api/v1/system": ep_system,
    "/api/v1/workflows": ep_workflows,
    "/api/v1/graph": ep_graph,
    "/api/v1/progress": ep_progress,
    "/api/v1/preview": ep_preview,
    "/api/v1/char-outfit": ep_char_outfit,
    "/api/v1/outputs": ep_outputs,
    "/api/v1/queue": ep_queue_detail,
    "/api/v1/thumb": ep_thumb,
    "/api/v1/image": ep_image,
    "/api/v1/prompt": ep_prompt,
    "/api/v1/from-image": ep_from_image,
    "/api/v1/tag-thumb": ep_tag_thumb,
    "/api/v1/inspire": ep_inspire,
    "/api/v1/inspire/suggest": ep_inspire_suggest,
    "/api/v1/inspire/thumb": ep_inspire_thumb,
    "/api/v1/tag-expand": ep_tag_expand,
    "/api/v1/tags": ep_tags,
    "/api/v1/facets": ep_facets,
    "/api/v1/ai/config": ep_ai_config,
    "/api/v1/settings": ep_settings,
    "/api/v1/inspire/favs": ep_inspire_favs,
}

POST_ROUTES = {
    "/api/v1/auth/token": ep_auth_token,
    "/api/v1/char-outfit": ep_char_outfit,
    "/api/v1/from-image": ep_from_image,
    "/api/v1/translate": ep_translate,
    "/api/v1/upload": ep_upload,
    "/api/v1/jobs": ep_jobs,
    "/api/v1/ai/chat": ep_ai_chat,
    "/api/v1/ai/config": ep_ai_config,
    "/api/v1/ai/test": ep_ai_test,
    "/api/v1/settings": ep_settings,
    "/api/v1/ai/prompt": ep_ai_prompt,
    "/api/v1/ai/align": ep_ai_align,
    "/api/v1/inspire/classify": ep_inspire_classify,
    "/api/v1/inspire/fav": ep_inspire_fav,
    "/api/v1/lora/add": ep_lora_add,
    "/api/v1/lora/remove": ep_lora_remove,
    "/api/v1/delete": ep_delete_output,
    "/api/v1/workflows/rename": ep_workflow_rename,
    "/api/v1/workflows/delete": ep_workflow_delete,
}
