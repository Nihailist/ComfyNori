# -*- coding: utf-8 -*-
"""手机面板后端 v2：自动解析工作流 → 表单模型；按 node/key 精确改写"""
import copy
import hashlib
import json
import os
import random
import re
import time
import urllib.error
import urllib.request
from urllib.parse import parse_qs

from PIL import Image

import config

HERE = os.path.dirname(os.path.abspath(__file__))
OUTPUT_DIR = config.comfy_output_dir()
THUMB_DIR = os.path.join(HERE, ".thumbs")
PRESET_DIR = os.path.join(HERE, "presets")
COMFY = config.COMFY_URL

IMG_EXT = {".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp"}
VID_EXT = {".mp4", ".webm", ".mov", ".mkv"}

SAMPLERS = (
    "KSampler", "KSamplerAdvanced",
    "SamplerCustom", "SamplerCustomAdvanced",
    "KSampler (Efficient)", "KSampler Adv. (Efficient)",
    "SharkSampler", "ClownsharKSampler",
)
LATENTS = (
    "EmptyLatentImage", "EmptySD3LatentImage", "EmptyFlux2LatentImage",
    "SDXL Empty Latent Image (rgthree)", "EmptyLatentImagePresets",
    "CR SDXL Aspect Ratio",
)
LORAS = ("LoraLoader", "LoraLoaderModelOnly")
POWER_LORA_CLS = "Power Lora Loader (rgthree)"
TEXT_ENCODE_KEYS = {
    "CLIPTextEncode": ("text",),
    "CLIPTextEncodeFlux": ("clip_l", "t5xxl"),
    "CLIPTextEncodeSDXL": ("text_g", "text_l"),
    "BNK_CLIPTextEncodeAdvanced": ("text",),
    "WildcardEncode": ("populated_text", "wildcard_text", "text"),
    "ImpactWildcardEncode": ("populated_text", "wildcard_text"),
    "smZ CLIPTextEncode": ("text",),
    "PromptControlSimple": ("text",),
}
# 标签组装节点上的 7 个提示词字段（AnimaPromptPlus 等）
TAG_KEYS = ("quality_prompt", "artist_tags", "character_tags", "clothing_tags",
            "pose_tags", "background_tags", "extra_prompt")
# 只负责显示 / 备注的节点，没有任何会写进图的参数
DISPLAY_ONLY_CLS = {
    "Note", "MarkdownNote", "PreviewAny", "PreviewImage", "ShowText|pysssss",
    "DanbooruText", "DanbooruTagPreview", "Image Comparer (rgthree)",
    "SimpleImageCompare", "ImageCompare",
}
# LoRA Manager 三件套：Prompt / TriggerWord 不进表单；Lora Loader 由专属管理面板处理
LORA_MANAGER_LOADER_CLS = "Lora Loader (LoraManager)"
LORA_MANAGER_CLS = ("Prompt (LoraManager)", LORA_MANAGER_LOADER_CLS,
                    "TriggerWord Toggle (LoraManager)")
_LM_TAG_RE = re.compile(r"<lora:([^:>]+):([+-]?\d+(?:\.\d+)?)(?::([+-]?\d+(?:\.\d+)?))?>")


def _is_sampler_node(node):
    if not isinstance(node, dict):
        return False
    ct = node.get("class_type") or ""
    if ct in SAMPLERS:
        return True
    ins = node.get("inputs") or {}
    if ("sampler" in ins and "sigmas" in ins) or ("guider" in ins and "sampler" in ins):
        return True
    if "steps" in ins and "cfg" in ins and ("sampler_name" in ins or "latent_image" in ins):
        return True
    return False


def _is_latent_node(node, oi=None):
    if not isinstance(node, dict):
        return False
    ct = node.get("class_type") or ""
    if ct in LATENTS:
        return True
    if oi and ct in oi:
        outs = oi[ct].get("output") or []
        if "LATENT" in outs:
            ins = node.get("inputs") or {}
            if ("width" in ins and "height" in ins) or "resolution" in ins:
                return True
    return False


def _pl_items(node):
    """提取 Power Lora Loader (rgthree) 中的 LoRA 条目列表（保留启停与强度）"""
    ins = (node or {}).get("inputs") or {}
    slots = []
    for k, v in ins.items():
        if not k.startswith("lora_") or not isinstance(v, dict):
            continue
        suffix = k[5:]
        order = int(suffix) if suffix.isdigit() else 999
        nm = str(v.get("lora") or "").strip()
        if not nm or nm == "None":
            continue
        try:
            st = float(v.get("strength", 1.0))
        except (TypeError, ValueError):
            st = 1.0
        try:
            cs = float(v.get("strengthTwo", st))
        except (TypeError, ValueError):
            cs = st
        slots.append((order, k, {
            "name": nm,
            "strength": round(st, 4),
            "clipStrength": round(cs, 4),
            "active": bool(v.get("on", True)),
        }))
    slots.sort(key=lambda x: (x[0], x[1]))
    return [x[2] for x in slots]


def _pl_resolve_name(name, oi):
    """把 App 传来的 LoRA 短名/相对路径还原为 ComfyUI 列表里的真实相对路径"""
    nm = str(name or "").strip()
    if not nm:
        return ""
    opts = _options(oi, "LoraLoader", "lora_name") or _options(oi, "LoraLoaderModelOnly", "lora_name") or []
    if nm in opts:
        return nm
    stem = _lm_stem(nm).lower()
    for o in opts:
        if _lm_stem(o).lower() == stem:
            return o
    return nm


def _lm_stem(name):
    """把 LoRA 文件路径转成 LoraManager 使用的短名（去路径与扩展名）"""
    s = str(name or "").strip().replace("\\", "/")
    if "/" in s:
        s = s.rsplit("/", 1)[-1]
    for ext in (".safetensors", ".pt", ".ckpt", ".bin"):
        if s.lower().endswith(ext):
            s = s[:-len(ext)]
            break
    return s


def _lm_items(node):
    """提取 Lora Loader (LoraManager) 中的 LoRA 条目列表（保留启用与关闭状态）"""
    ins = (node or {}).get("inputs") or {}
    raw = ins.get("loras")
    if isinstance(raw, dict) and isinstance(raw.get("__value__"), list):
        seq = raw["__value__"]
    elif isinstance(raw, list):
        seq = raw
    else:
        seq = []
    out = []
    for it in seq:
        if not isinstance(it, dict):
            continue
        nm = _lm_stem(it.get("name"))
        if not nm:
            continue
        try:
            st = float(it.get("strength", 1.0))
        except (TypeError, ValueError):
            st = 1.0
        try:
            cs = float(it.get("clipStrength", st))
        except (TypeError, ValueError):
            cs = st
        out.append({
            "name": nm,
            "strength": round(st, 4),
            "clipStrength": round(cs, 4),
            "active": bool(it.get("active", True)),
        })
    if not out and isinstance(ins.get("text"), str):
        for m in _LM_TAG_RE.finditer(ins["text"]):
            nm = _lm_stem(m.group(1))
            if not nm:
                continue
            try:
                st = float(m.group(2))
            except (TypeError, ValueError):
                st = 1.0
            try:
                cs = float(m.group(3)) if m.group(3) is not None else st
            except (TypeError, ValueError):
                cs = st
            out.append({"name": nm, "strength": round(st, 4),
                        "clipStrength": round(cs, 4), "active": True})
    return out


def _lm_format_text(items):
    """根据启用的 LoRA 条目重建 Lora Loader (LoraManager) 的 text 字符串"""
    parts = []
    for it in (items or []):
        if not isinstance(it, dict) or not it.get("active", True):
            continue
        nm = _lm_stem(it.get("name"))
        if not nm:
            continue
        try:
            st = float(it.get("strength", 1.0))
        except (TypeError, ValueError):
            st = 1.0
        try:
            cs = float(it.get("clipStrength", st))
        except (TypeError, ValueError):
            cs = st
        if abs(st - cs) < 1e-4:
            parts.append("<lora:%s:%.2f>" % (nm, st))
        else:
            parts.append("<lora:%s:%.2f:%.2f>" % (nm, st, cs))
    return " ".join(parts)
MODEL_KEYS = {"ckpt_name", "unet_name", "clip_name", "clip_name1", "clip_name2",
              "clip_name3", "clip_name4", "vae_name", "lora_name",
              "control_net_name", "upscale_model_name", "style_model_name",
              "gligen_name", "clip_vision_name", "model_name", "diffusion_model"}
SKIP_TEXT_KEYS = {"separator", "delimiter", "join"}
_MOBILE_PREFIXES = ("[M]", "[m]", "【M】", "【m】", "@M ", "@m ")


def _is_mobile_marked(node):
    if not isinstance(node, dict):
        return False
    title = ((node.get("_meta") or {}).get("title") or "").strip()
    return any(title.startswith(p) for p in _MOBILE_PREFIXES)


def _clean_title(title):
    t = str(title or "").strip()
    for p in _MOBILE_PREFIXES:
        if t.startswith(p):
            return t[len(p):].strip()
    return t

LABELS = {
    "ckpt_name": "检查点", "unet_name": "模型", "diffusion_model": "模型",
    "model_name": "模型",
    "clip_name": "文本编码器", "clip_name1": "文本编码器 1",
    "clip_name2": "文本编码器 2", "clip_name3": "文本编码器 3",
    "clip_name4": "文本编码器 4",
    "vae_name": "VAE", "lora_name": "LoRA",
    "strength_model": "强度", "strength_clip": "文本强度",
    "quality_prompt": "画质", "artist_tags": "画师", "character_tags": "角色",
    "clothing_tags": "服装", "pose_tags": "动作", "background_tags": "背景",
    "extra_prompt": "补充", "resolution": "分辨率", "scale": "缩放",
    "denoise": "降噪", "sampler_name": "采样器", "scheduler": "调度器",
    "steps": "步数", "cfg": "CFG", "guidance": "引导", "batch_size": "生成数量",
    "seed": "种子", "noise_seed": "种子",
    "clip_l": "CLIP-L 提示词", "t5xxl": "T5-XXL 提示词",
    "text_g": "主提示词 (G)", "text_l": "副提示词 (L)",
    "width": "宽", "height": "高",
    "upscale_method": "缩放算法", "scale_by": "缩放倍数",
    "user_prompt": "正面提示词", "prompt": "提示词", "content": "内容",
    "upscale_model": "放大模型", "weight_dtype": "权重大小", "type": "类型",
    "flip_w/h": "翻转宽高", "flip_w_h": "翻转宽高", "flip": "翻转宽高",
}

_LINK_STR = re.compile(r'^\s*\[\s*"?(\d+)"?\s*,\s*(\d+)\s*\]\s*$')


def _as_link(v):
    """把 '["741",0]' 这类被写坏的字符串还原成连线 [ "741", 0 ]"""
    if isinstance(v, str):
        m = _LINK_STR.match(v)
        if m:
            return [m.group(1), int(m.group(2))]
    return None


_oi = {"t": 0.0, "d": None}


def _object_info():
    if _oi["d"] is not None and time.time() - _oi["t"] < 300:
        return _oi["d"]
    d = _get(COMFY + "/object_info", timeout=90)
    _oi.update(t=time.time(), d=d)
    return d


# ---------------- 文件 ----------------
import threading as _mth

_DIM = {}
_SCAN_LOCK = _mth.Lock()
_SCAN_CACHE = {"ts": 0.0, "dir": "", "entries": []}
_RESOLVED_OUT = {"dir": None, "ts": 0.0}


def output_dir():
    """返回有效的 ComfyUI 输出目录：优先 OUTPUT_DIR，不存在时尝试从 ComfyUI 参数自动探测"""
    if OUTPUT_DIR and os.path.isdir(OUTPUT_DIR):
        return OUTPUT_DIR
    now = time.time()
    if _RESOLVED_OUT["dir"] and os.path.isdir(_RESOLVED_OUT["dir"]) and (now - _RESOLVED_OUT["ts"] < 60):
        return _RESOLVED_OUT["dir"]
    c = config.comfy_output_dir()
    if c and os.path.isdir(c):
        _RESOLVED_OUT.update(dir=c, ts=now)
        return c
    return OUTPUT_DIR


def invalidate_scan_cache():
    with _SCAN_LOCK:
        _SCAN_CACHE["ts"] = 0.0


def _dims(src, st):
    key = (src, st.st_mtime_ns)
    v = _DIM.get(key)
    if v:
        return v
    try:
        from PIL import Image
        with Image.open(src) as im:
            v = im.size
    except Exception:
        v = (0, 0)
    _DIM[key] = v
    if len(_DIM) > 4096:
        _DIM.clear()
    return v


def _scan_entries(ttl=5.0):
    """快速扫描输出目录：只做 os.walk + os.stat，按修改时间倒序并短时缓存"""
    root = output_dir()
    if not os.path.isdir(root):
        return []
    now = time.time()
    with _SCAN_LOCK:
        if _SCAN_CACHE["dir"] == root and (now - _SCAN_CACHE["ts"]) < ttl:
            return _SCAN_CACHE["entries"]
    entries = []
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = [d for d in dirnames if not d.startswith(".")]
        for fn in filenames:
            if fn.lower().startswith("comfyui_temp"):
                continue
            ext = os.path.splitext(fn)[1].lower()
            if ext not in IMG_EXT and ext not in VID_EXT:
                continue
            full = os.path.join(dirpath, fn)
            try:
                st = os.stat(full)
            except OSError:
                continue
            rel = os.path.relpath(full, root).replace("\\", "/")
            entries.append((rel, full, int(st.st_mtime), st.st_size, ext, st))
    entries.sort(key=lambda x: x[2], reverse=True)
    with _SCAN_LOCK:
        _SCAN_CACHE.update(ts=time.time(), dir=root, entries=entries)
    return entries


def _scan(limit=48, offset=0):
    """分页返回输出目录文件：先排序切片，只对当前页读取宽高与 NSFW（避免数千张图超时）"""
    entries = _scan_entries()
    total = len(entries)
    page = entries[offset:offset + limit]
    items = []
    for rel, full, mtime, size, ext, st in page:
        is_vid = ext in VID_EXT
        w, h = (0, 0) if is_vid else _dims(full, st)
        items.append({"path": rel, "mtime": mtime, "size": size,
                      "video": is_vid, "w": w, "h": h,
                      "nsfw": (not is_vid) and is_nsfw_image(full)})
    return items, total


def _safe(rel):
    base = os.path.realpath(output_dir())
    full = os.path.realpath(os.path.join(base, rel.replace("/", os.sep)))
    if not full.startswith(base + os.sep):
        return None
    return full if os.path.isfile(full) else None


def _thumb(rel, src, size=420):
    size = max(160, min(int(size), 1400))
    os.makedirs(THUMB_DIR, exist_ok=True)
    st = os.stat(src)
    key = hashlib.md5(("%s|%d|%d|%d" % (rel, st.st_mtime, st.st_size, size)).encode()).hexdigest()
    dst = os.path.join(THUMB_DIR, key + ".jpg")
    if os.path.exists(dst):
        with open(dst, "rb") as f:
            return f.read()
    try:
        im = Image.open(src)
        im.thumbnail((size, size))
        im.convert("RGB").save(dst, "JPEG", quality=72, optimize=True)
        with open(dst, "rb") as f:
            return f.read()
    except Exception:
        return None


def _remove_thumbs(rel, st):
    """删图时顺手清掉已知尺寸的缩略图缓存"""
    if not st or not os.path.isdir(THUMB_DIR):
        return
    for size in (260, 300, 420, 480, 600):
        key = hashlib.md5(("%s|%d|%d|%d" % (rel, st.st_mtime, st.st_size, size)).encode()).hexdigest()
        fp = os.path.join(THUMB_DIR, key + ".jpg")
        try:
            if os.path.isfile(fp):
                os.remove(fp)
        except OSError:
            pass


# ---------------- NSFW 判定（正面提示词 + 活跃 LoRA + 连线反推排除负面）----------------
# 精确词 / 词组（匹配前会把 _ 和 - 统一归一化为空格）
NSFW_WORDS = (
    # 评级与显式标记
    "nsfw", "explicit", "r18", "r-18", "hentai", "ecchi", "lewd", "erotic",
    "uncensored", "censored", "mosaic censoring", "bar censor", "convenient censoring",
    "rating:explicit", "rating:questionable",
    # 裸露与敏感部位
    "nude", "naked", "completely nude", "topless", "bottomless", "no bra", "no panties",
    "nipples", "nipple", "areola", "areolae", "areola slip", "nipple slip",
    "erect nipples", "puffy nipples", "inverted nipples", "breasts out", "exposed breasts",
    "pussy", "vagina", "vaginal", "vulva", "clitoris", "labia", "cameltoe", "pussy juice",
    "penis", "cock", "dick", "erection", "testicles", "scrotum", "futanari", "precum",
    "anus", "asshole", "pubic hair", "pubes", "genitals", "crotch", "mound of venus",
    # 性行为与成人姿势
    "sex", "after sex", "clothed sex", "group sex", "threesome", "gangbang", "orgy",
    "anal", "oral", "fellatio", "blowjob", "cunnilingus", "paizuri", "titfuck",
    "handjob", "footjob", "thigh sex", "intercrural", "fingering", "masturbation",
    "cum", "cumshot", "creampie", "bukkake", "ejaculation", "orgasm", "ahegao",
    "penetration", "penetrating", "doggystyle", "cowgirl position", "missionary",
    "reverse cowgirl", "mating press", "straddling", "grinding", "from behind",
    "spread legs", "spreading legs", "legs spread", "spread pussy", "spread anus",
    "upskirt", "pantyshot", "panties aside", "panties down", "panties around one leg",
    "skirt lift", "lifting skirt", "dress lift", "clothes lift", "shirt lift",
    "pulling down", "undressing", "striptease", "wardrobe malfunction", "nipslip",
    "groping", "breast grab", "breast squeeze", "breast press", "grabbing own breast",
    "lactation", "milk", "urination", "peeing", "bdsm", "bondage", "shibari",
    "tentacles", "tentacle", "dildo", "vibrator", "butt plug", "sex toy", "condom",
    "x-ray", "cross-section", "internal cumshot", "saliva trail", "bodily fluids",
    # 内衣 / 高度擦边（默认按敏感保护，防止漏判）
    "lingerie", "underwear", "panties", "thong", "g-string", "micro bikini",
    "string bikini", "bikini", "swimsuit", "see-through", "transparent clothes",
    "wet clothes", "sheer", "nipple bulge", "panty peek", "ass", "butt",
    "presenting", "all fours", "on bed", "laying on bed", "lying on bed",
    "pov", "imminent", "rape", "molestation", "femdom",
)
# 活跃 LoRA 文件名里出现这些词片段时直接判为敏感（规避提示词很短但挂了 NSFW LoRA 的漏判）
_NSFW_LORA_HINTS = (
    "nsfw", "nude", "naked", "sex", "hentai", "explicit", "r18", "erotic",
    "anus", "pussy", "penis", "cock", "cum", "pov", "masturbat", "threesome",
    "harem", "bdsm", "bondage", "ahegao", "paizuri", "fellatio", "blowjob",
    "creampie", "lingerie", "panty", "panties", "bikini", "ecchi", "lewd",
    "futanari", "tentacle", "upskirt", "breast", "nipple", "milf", "femboy",
)
_NEG_HINTS = ("worst quality", "low quality", "lowres", "bad anatomy",
              "bad hands", "jpeg artifacts", "score_1", "score_2")
_PNG_SIG = bytes([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A])
_ZERO = bytes([0])
_nsfw_cache = {}
_NSFW_RE = None


def _nsfw_regex():
    global _NSFW_RE
    if _NSFW_RE is None:
        # 归一化后空格匹配，支持单词边界，避免 "class"/"grass" 误命中 "ass"
        parts = [r"(?<![a-z0-9])" + re.escape(w.replace("_", " ").replace("-", " ")) + r"(?![a-z0-9])"
                 for w in NSFW_WORDS]
        _NSFW_RE = re.compile("|".join(parts))
    return _NSFW_RE


def _normalize_nsfw_blob(text):
    return re.sub(r"[_/\-]+", " ", str(text or "").lower())


def _png_text_chunks(path):
    """读 PNG 的 tEXt / iTXt 文本块"""
    import struct as _st
    import zlib as _zl
    out = {}
    try:
        with open(path, "rb") as f:
            if f.read(8) != _PNG_SIG:
                return out
            while True:
                head = f.read(8)
                if len(head) < 8:
                    break
                ln, typ = _st.unpack(">I4s", head)
                data = f.read(ln)
                f.read(4)
                if typ == b"tEXt":
                    key, _, val = data.partition(_ZERO)
                    out[key.decode("latin-1")] = val.decode("utf-8", "ignore")
                elif typ == b"iTXt":
                    try:
                        parts = data.split(_ZERO, 5)
                        key = parts[0].decode("latin-1")
                        body = parts[5] if len(parts) > 5 else b""
                        if len(parts) > 1 and parts[1] == bytes([1]):
                            body = _zl.decompress(body)
                        out[key] = body.decode("utf-8", "ignore")
                    except Exception:
                        pass
                elif typ == b"IEND":
                    break
    except Exception:
        return out
    return out


def _positive_prompt_text(path):
    """从内嵌工作流里提取正面提示词与活跃 LoRA（用图连线反推排除负面节点）"""
    import json as _json
    texts = _png_text_chunks(path)
    raw = texts.get("prompt") or texts.get("workflow")
    if not raw:
        return "", []
    try:
        data = _json.loads(raw)
    except Exception:
        return "", []
    prompt = data.get("prompt") if isinstance(data, dict) and "prompt" in data else data
    if not isinstance(prompt, dict):
        return "", []

    # 用连线图反推正负极性，不再只靠节点标题，彻底避免未命名的负面节点被误扫
    try:
        pos_set, neg_set = _cond_sets(prompt)
    except Exception:
        pos_set, neg_set = set(), set()

    chunks = []
    active_loras = []
    for nid, node in prompt.items():
        if not isinstance(node, dict):
            continue
        ct = node.get("class_type") or ""
        if ct in DISPLAY_ONLY_CLS:
            continue
        nid_s = str(nid)
        title = ((node.get("_meta") or {}).get("title") or "")
        is_neg = (nid_s in neg_set and nid_s not in pos_set) or \
                 ("负面" in title or "反向" in title or "负向" in title or "negative" in title.lower())
        if is_neg:
            continue

        ins = node.get("inputs") or {}

        # 收集活跃的 LoRA 名称（LoraManager / Power Lora Loader / 普通 LoraLoader / rgthree Stack）
        if ct == LORA_MANAGER_LOADER_CLS:
            for it in _lm_items(node):
                if it.get("active", True) and it.get("name"):
                    active_loras.append(it["name"])
            continue
        if ct == POWER_LORA_CLS:
            for it in _pl_items(node):
                if it.get("active", True) and it.get("name"):
                    active_loras.append(it["name"])
            continue
        if ct in LORAS:
            ln = ins.get("lora_name")
            if isinstance(ln, str) and ln and ln != "None":
                try:
                    st_m = float(ins.get("strength_model", 1.0))
                except (TypeError, ValueError):
                    st_m = 1.0
                if abs(st_m) > 1e-4:
                    active_loras.append(ln)
            continue
        if "Lora Loader Stack" in ct:
            for i in range(1, 9):
                ln = ins.get("lora_0%d" % i)
                if isinstance(ln, str) and ln and ln != "None":
                    active_loras.append(ln)
            continue

        for k, v in ins.items():
            if not isinstance(v, str) or not v.strip():
                continue
            # 画师名本身常含奇怪英文词，跳过；但 quality_prompt / extra_prompt 必须扫描！
            if k == "artist_tags" or k in SKIP_TEXT_KEYS:
                continue
            if k in ("text", "value", "prompt", "string", "quality_prompt", "extra_prompt") or k.endswith("_tags") or k.endswith("_prompt"):
                low = v.lower()
                # 兜底排除明显是负面词堆的字符串
                if any(h in low for h in _NEG_HINTS):
                    continue
                chunks.append(low)
    return " ".join(chunks), active_loras


def is_nsfw_image(path):
    """按正面提示词 + 活跃 LoRA 综合判断是否敏感（按 mtime 缓存）"""
    try:
        st = os.stat(path)
    except Exception:
        return False
    hit = _nsfw_cache.get(path)
    if hit and hit[0] == st.st_mtime:
        return hit[1]
    flag = False
    try:
        blob, active_loras = _positive_prompt_text(path)
        norm = _normalize_nsfw_blob(blob)
        if norm and _nsfw_regex().search(norm):
            flag = True
        if not flag and active_loras:
            for ln in active_loras:
                low_ln = _normalize_nsfw_blob(ln)
                if any(h in low_ln for h in _NSFW_LORA_HINTS):
                    flag = True
                    break
    except Exception:
        flag = False
    if len(_nsfw_cache) > 4096:
        _nsfw_cache.clear()
    _nsfw_cache[path] = (st.st_mtime, flag)
    return flag


PRESET_INDEX = os.path.join(PRESET_DIR, ".index.json")
_WF_MATCH_LOCK = _mth.Lock()
_WF_MATCH_CACHE = {"ts": 0.0, "by_uuid": {}, "items": []}
_UI_ONLY_NODES = {
    "Note", "MarkdownNote", "Reroute", "PrimitiveNode",
    "SetNode", "GetNode", "Bookmark", "Fast Groups Bypasser (rgthree)",
    "Fast Groups Muter (rgthree)", "Label (rgthree)",
}
_GENERIC_PREFIXES = {"comfyui", "output", "image", "img", "anima", "test", "temp"}


def _userdata_workflows_dir():
    return config.comfy_workflows_dir()


def _parse_ui_workflow_sig(data):
    """从 ComfyUI 保存的 UI 格式工作流提取 (uuid, {(nid, type)}, Counter(type))"""
    from collections import Counter
    if not isinstance(data, dict):
        return "", set(), Counter()
    wf_uuid = str(data.get("id") or "").strip()
    nodes = data.get("nodes")
    if not isinstance(nodes, list):
        return wf_uuid, set(), Counter()
    id_types = set()
    types = Counter()
    for nd in nodes:
        if not isinstance(nd, dict):
            continue
        if nd.get("mode") in (2, 4):  # muted / bypassed
            continue
        tp = str(nd.get("type") or "").strip()
        if not tp or tp in _UI_ONLY_NODES:
            continue
        nid = str(nd.get("id") or "").strip()
        if nid:
            id_types.add((nid, tp))
        types[tp] += 1
    return wf_uuid, id_types, types


def _comfy_saved_workflows(ttl=25.0):
    """扫描 ComfyUI 保存的真实工作流文件（磁盘优先，其次 ComfyUI /api/userdata），带短时缓存"""
    now = time.time()
    with _WF_MATCH_LOCK:
        if _WF_MATCH_CACHE["ts"] > 0 and (now - _WF_MATCH_CACHE["ts"]) < ttl:
            return _WF_MATCH_CACHE["by_uuid"], _WF_MATCH_CACHE["items"]

    by_uuid = {}
    items = []
    udir = _userdata_workflows_dir()
    if udir:
        for root, _dirs, files in os.walk(udir):
            for fn in files:
                if not fn.lower().endswith(".json") or ".bak-" in fn or fn.startswith("."):
                    continue
                full = os.path.join(root, fn)
                rel = os.path.relpath(full, udir).replace("\\", "/")
                name = rel[:-5] if rel.lower().endswith(".json") else rel
                try:
                    with open(full, encoding="utf-8", errors="ignore") as f:
                        data = json.load(f)
                    wf_uuid, id_types, types = _parse_ui_workflow_sig(data)
                    if wf_uuid:
                        by_uuid[wf_uuid] = name
                    if id_types or types:
                        items.append((name, id_types, types))
                except Exception:
                    continue
    else:
        # 磁盘路径不可见时，向 ComfyUI API 查询已保存工作流列表
        try:
            import urllib.parse as _up
            listed = _get(COMFY + "/api/userdata?dir=workflows&recurse=true", timeout=3)
            if isinstance(listed, list):
                for entry in listed[:40]:
                    rel = entry.get("path") if isinstance(entry, dict) else str(entry or "")
                    rel = rel.strip().lstrip("/")
                    if not rel.lower().endswith(".json") or ".bak-" in rel:
                        continue
                    name = rel[:-5]
                    try:
                        qpath = _up.quote("workflows/" + rel, safe="")
                        data = _get(COMFY + "/api/userdata/" + qpath, timeout=3)
                        wf_uuid, id_types, types = _parse_ui_workflow_sig(data)
                        if wf_uuid:
                            by_uuid[wf_uuid] = name
                        if id_types or types:
                            items.append((name, id_types, types))
                    except Exception:
                        continue
        except Exception:
            pass

    with _WF_MATCH_LOCK:
        _WF_MATCH_CACHE.update(ts=time.time(), by_uuid=by_uuid, items=items)
    return by_uuid, items


def _match_workflow_name(prompt, extra_data=None):
    """尝试把 API prompt 匹配回 ComfyUI 里真正保存的工作流名"""
    from collections import Counter
    by_uuid, items = _comfy_saved_workflows()

    # 1. 优先用 ComfyUI 提交时携带的 workflow UUID 精确匹配
    if isinstance(extra_data, dict):
        wf = ((extra_data.get("extra_pnginfo") or {}).get("workflow")
              if isinstance(extra_data.get("extra_pnginfo"), dict) else None)
        if isinstance(wf, dict):
            wf_uuid = str(wf.get("id") or "").strip()
            if wf_uuid and wf_uuid in by_uuid:
                return by_uuid[wf_uuid]
            for k in ("workflow_name", "name", "title"):
                v = str(wf.get(k) or ((wf.get("extra") or {}).get(k) if isinstance(wf.get("extra"), dict) else "") or "").strip()
                if v and v.lower() not in ("unsaved workflow", "untitled", "workflow"):
                    return v[:-5] if v.lower().endswith(".json") else v

    if not items or not isinstance(prompt, dict):
        return ""

    # 2. 按节点 (id, class_type) + 节点类型分布匹配真实保存的工作流
    p_id_types = set()
    p_types = Counter()
    for nid, n in prompt.items():
        if not isinstance(n, dict):
            continue
        ct = str(n.get("class_type") or "").strip()
        if not ct or ct in _UI_ONLY_NODES:
            continue
        p_id_types.add((str(nid), ct))
        p_types[ct] += 1
    if not p_id_types:
        return ""

    p_total = sum(p_types.values())
    best_name, best_score = "", 0.0
    for name, wf_id_types, wf_types in items:
        inter = len(p_id_types & wf_id_types)
        union = len(p_id_types | wf_id_types)
        jacc = inter / union if union else 0.0
        wf_total = sum(wf_types.values())
        common = sum((p_types & wf_types).values())
        type_sim = common / max(1, max(p_total, wf_total))
        score = 0.65 * jacc + 0.35 * type_sim
        if inter >= 3 and (inter / max(1, min(len(p_id_types), len(wf_id_types)))) >= 0.8:
            score += 0.1
        if score > best_score:
            best_score, best_name = score, name
    return best_name if best_score >= 0.55 else ""


def _short_model_name(models):
    """提取干净的短模型名（去目录与后缀）"""
    if not models:
        return ""
    raw = str(models[0] or "").replace("\\", "/").split("/")[-1]
    base = re.sub(r"\.(safetensors|ckpt|pt|pth|gguf|bin)$", "", raw, flags=re.I).strip()
    return base


def _custom_save_prefix(prompt):
    """若 SaveImage 设置了有意义的自定义前缀（非默认名、非纯日期数字），可作为简短提示"""
    if not isinstance(prompt, dict):
        return ""
    for n in prompt.values():
        if not isinstance(n, dict):
            continue
        if "save" in (n.get("class_type") or "").lower():
            pref = str((n.get("inputs") or {}).get("filename_prefix") or "").strip()
            pref = pref.replace("\\", "/").split("/")[0].strip(" _-")
            if (pref and "%" not in pref
                    and pref.lower() not in _GENERIC_PREFIXES
                    and not re.match(r"^[\d_\-\.]+$", pref)):
                return pref[:24]
    return ""


def _structure_key(prompt):
    """只看图结构（节点 id / 类型 / 输入键），不看参数值 —— 同一工作流恒定"""
    parts = []
    for nid, n in prompt.items():
        if not isinstance(n, dict):
            continue
        cls = n.get("class_type", "")
        keys = ",".join(sorted((n.get("inputs") or {}).keys()))
        parts.append("%s:%s:%s" % (nid, cls, keys))
    return hashlib.md5("|".join(sorted(parts)).encode("utf-8")).hexdigest()[:16]


def _load_preset_index():
    try:
        with open(PRESET_INDEX, encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return {}


def _save_preset_index(idx):
    try:
        with open(PRESET_INDEX, "w", encoding="utf-8") as f:
            json.dump(idx, f, ensure_ascii=False)
    except Exception:
        pass


def _extract_models_loras(prompt):
    models, loras = [], []
    for n in (prompt or {}).values():
        if not isinstance(n, dict):
            continue
        ct = n.get("class_type") or ""
        ins = n.get("inputs") or {}
        if ct == LORA_MANAGER_LOADER_CLS:
            for it in _lm_items(n):
                if it.get("active", True) and it.get("name"):
                    loras.append(it["name"])
        if ct == POWER_LORA_CLS:
            for it in _pl_items(n):
                if it.get("active", True) and it.get("name"):
                    loras.append(it["name"])
        if "Lora Loader Stack" in ct:
            for i in range(1, 9):
                v = ins.get("lora_0%d" % i)
                if isinstance(v, str) and v and v != "None":
                    loras.append(v)
        if ct == "CR LoRA Stack":
            for i in range(1, 4):
                if str(ins.get("switch_%d" % i, "On")).lower() in ("off", "false", "0"):
                    continue
                v = ins.get("lora_name_%d" % i)
                if isinstance(v, str) and v and v != "None":
                    loras.append(v)
        for k, v in ins.items():
            if k.endswith("_name") and isinstance(v, str) and v and v != "None":
                if k == "lora_name":
                    loras.append(v)
                elif k in ("unet_name", "ckpt_name", "diffusion_model"):
                    models.append(v)
    return models, loras


def _clean_preset_title(meta, prompt=None):
    """生成干净直观的短标题：自定义别名 > ComfyUI 真实工作流名 > 自定义保存前缀 > 短模型名 > 短ID"""
    alias = str((meta or {}).get("alias") or "").strip()
    if alias:
        return alias
    wf_name = str((meta or {}).get("workflow_name") or "").strip()
    if wf_name:
        return wf_name
    if prompt:
        matched = _match_workflow_name(prompt)
        if matched:
            return matched
        pref = _custom_save_prefix(prompt)
        if pref:
            return pref
    model = _short_model_name((meta or {}).get("models") or [])
    if model:
        # 去掉冗长的版本号尾巴时仍保持清晰（<= 22 字）
        short = model.replace("_", " ").strip()
        if len(short) > 22:
            head = short.split(" ")[0]
            short = head if len(head) >= 5 else short[:22]
        return short
    h = str((meta or {}).get("hash") or "")[:6]
    return ("工作流 #" + h) if h else "未命名工作流"


def capture_prompt(prompt, extra_data=None, inherit_from=None):
    """把提交给 ComfyUI 的 API 格式工作流存档（按结构去重，保留真实工作流名/别名）"""
    try:
        os.makedirs(PRESET_DIR, exist_ok=True)
        norm = copy.deepcopy(prompt)
        for n in norm.values():
            if isinstance(n, dict):
                ins = n.get("inputs")
                if isinstance(ins, dict):
                    for k in ("seed", "noise_seed"):
                        if k in ins:
                            ins[k] = 0
        raw = json.dumps(norm, sort_keys=True, ensure_ascii=False)
        h = hashlib.md5(raw.encode("utf-8")).hexdigest()[:16]
        # 同一结构只保留一个预设：结构相同就复用旧文件、覆盖内容
        skey = _structure_key(prompt)
        idx = _load_preset_index()
        reused = idx.get(skey)
        if reused and os.path.exists(os.path.join(PRESET_DIR, reused + ".json")):
            h = reused
        else:
            idx[skey] = h
            _save_preset_index(idx)
        fp = os.path.join(PRESET_DIR, h + ".json")

        # 保留原有预设的自定义别名 / 已匹配的工作流名（增删 LoRA 时也可从父预设继承）
        old_meta = {}
        for cand_id in (h, inherit_from):
            if not cand_id:
                continue
            cfp = os.path.join(PRESET_DIR, "%s.json" % str(cand_id))
            if os.path.isfile(cfp):
                try:
                    with open(cfp, encoding="utf-8") as f:
                        cm = (json.load(f) or {}).get("meta") or {}
                    if not old_meta.get("alias") and cm.get("alias"):
                        old_meta["alias"] = cm.get("alias")
                    if not old_meta.get("workflow_name") and cm.get("workflow_name"):
                        old_meta["workflow_name"] = cm.get("workflow_name")
                except Exception:
                    pass

        models, loras = _extract_models_loras(prompt)
        wf_name = _match_workflow_name(prompt, extra_data=extra_data) or old_meta.get("workflow_name") or ""
        meta = {
            "hash": h,
            "time": int(time.time()),
            "models": models,
            "loras": loras,
            "nodes": len(prompt),
        }
        if wf_name:
            meta["workflow_name"] = wf_name
        if old_meta.get("alias"):
            meta["alias"] = old_meta["alias"]
        meta["name"] = _clean_preset_title(meta, prompt)

        with open(fp, "w", encoding="utf-8") as f:
            json.dump({"meta": meta, "prompt": prompt}, f, ensure_ascii=False)
        return h
    except Exception:
        return None


def _preset_name(models, loras, hint="", nodes=0):
    """兼容旧调用：返回干净的短名称（不再拼随机提示词与节点数）"""
    return _clean_preset_title({"models": models or [], "loras": loras or [], "nodes": nodes})


def get_preset_meta(pid):
    pid = str(pid or "").strip()
    if not pid or "/" in pid or "\\" in pid or ".." in pid:
        return None
    base = os.path.realpath(PRESET_DIR)
    fp = os.path.realpath(os.path.join(base, "%s.json" % pid))
    if not fp.startswith(base + os.sep) or not os.path.isfile(fp):
        return None
    try:
        with open(fp, encoding="utf-8") as f:
            d = json.load(f) or {}
        meta = dict(d.get("meta") or {})
        prompt = d.get("prompt") or {}
        meta["hash"] = meta.get("hash") or pid
        if not meta.get("workflow_name") and prompt:
            matched = _match_workflow_name(prompt)
            if matched:
                meta["workflow_name"] = matched
        meta["name"] = _clean_preset_title(meta, prompt)
        meta["model"] = _short_model_name(meta.get("models") or [])
        meta["lora_count"] = len(meta.get("loras") or [])
        return meta
    except Exception:
        return None


def rename_preset(pid, new_name):
    """重命名预设（写 alias 字段；传空串可清除别名恢复自动命名）"""
    pid = str(pid or "").strip()
    if not pid or "/" in pid or "\\" in pid or ".." in pid:
        return None
    base = os.path.realpath(PRESET_DIR)
    fp = os.path.realpath(os.path.join(base, "%s.json" % pid))
    if not fp.startswith(base + os.sep) or not os.path.isfile(fp):
        return None
    try:
        with open(fp, encoding="utf-8") as f:
            d = json.load(f) or {}
        meta = d.setdefault("meta", {})
        prompt = d.get("prompt") or {}
        clean = str(new_name or "").strip()[:48]
        if clean:
            meta["alias"] = clean
        else:
            meta.pop("alias", None)
        meta["name"] = _clean_preset_title(meta, prompt)
        with open(fp, "w", encoding="utf-8") as f:
            json.dump(d, f, ensure_ascii=False)
        return meta
    except Exception:
        return None


def delete_preset(pid):
    """删除一个已捕获的工作流预设"""
    pid = str(pid or "").strip()
    if not pid or "/" in pid or "\\" in pid or ".." in pid:
        return False
    base = os.path.realpath(PRESET_DIR)
    fp = os.path.realpath(os.path.join(base, "%s.json" % pid))
    if not fp.startswith(base + os.sep) or not os.path.isfile(fp):
        return False
    try:
        os.remove(fp)
        idx = _load_preset_index()
        changed = False
        for k in [k for k, v in idx.items() if v == pid]:
            idx.pop(k, None)
            changed = True
        if changed:
            _save_preset_index(idx)
        return True
    except Exception:
        return False


def dedupe_presets():
    """把同一结构的旧预设合并成最新一个，返回 (保留数, 删除数)"""
    if not os.path.isdir(PRESET_DIR):
        return 0, 0
    groups = {}
    for fn in os.listdir(PRESET_DIR):
        if not fn.endswith(".json") or fn.startswith("."):
            continue
        fp = os.path.join(PRESET_DIR, fn)
        try:
            with open(fp, encoding="utf-8") as f:
                d = json.load(f)
            prompt = d.get("prompt") or {}
            if not prompt:
                continue
            skey = _structure_key(prompt)
            t = int((d.get("meta") or {}).get("time") or 0)
            groups.setdefault(skey, []).append((t, fn))
        except Exception:
            continue
    keep, drop = 0, 0
    idx = {}
    for skey, items in groups.items():
        items.sort(reverse=True)
        keep += 1
        idx[skey] = items[0][1][:-5]
        for _, fn in items[1:]:
            try:
                os.remove(os.path.join(PRESET_DIR, fn))
                drop += 1
            except Exception:
                pass
    _save_preset_index(idx)
    return keep, drop


def list_presets():
    out = []
    if not os.path.isdir(PRESET_DIR):
        return out
    for fn in os.listdir(PRESET_DIR):
        if not fn.endswith(".json") or fn.startswith("."):
            continue
        try:
            with open(os.path.join(PRESET_DIR, fn), encoding="utf-8") as f:
                d = json.load(f) or {}
            meta = dict(d.get("meta") or {})
            prompt = d.get("prompt") or {}
            if not meta.get("hash"):
                meta["hash"] = fn[:-5]
            if not meta.get("workflow_name") and prompt:
                matched = _match_workflow_name(prompt)
                if matched:
                    meta["workflow_name"] = matched
            models, loras = _extract_models_loras(prompt) if prompt else (meta.get("models") or [], meta.get("loras") or [])
            if models and not meta.get("models"):
                meta["models"] = models
            meta["name"] = _clean_preset_title(meta, prompt)
            meta["model"] = _short_model_name(meta.get("models") or [])
            meta["lora_count"] = len(loras)
            out.append(meta)
        except Exception:
            continue
    out.sort(key=lambda x: x.get("time", 0), reverse=True)
    # 仅在重名时追加 4 位短 ID 区分，保证标题简洁不重复
    counts = {}
    for m in out:
        counts[m["name"]] = counts.get(m["name"], 0) + 1
    for m in out:
        if counts.get(m["name"], 0) > 1 and not m.get("alias"):
            m["name"] = "%s #%s" % (m["name"], str(m.get("hash") or "")[:4])
    return out


def load_preset(pid):
    pid = str(pid or "").strip()
    if not pid or "/" in pid or "\\" in pid or ".." in pid:
        return None
    base = os.path.realpath(PRESET_DIR)
    fp = os.path.realpath(os.path.join(base, "%s.json" % pid))
    if not fp.startswith(base + os.sep) or not os.path.isfile(fp):
        return None
    try:
        with open(fp, encoding="utf-8") as f:
            return json.load(f)["prompt"]
    except Exception:
        return None


# ---------------- ComfyUI ----------------
def _get(url, timeout=30):
    with urllib.request.urlopen(url, timeout=timeout) as r:
        return json.loads(r.read().decode() or "{}")


def _post(url, payload=None, timeout=30):
    data = json.dumps(payload or {}).encode()
    req = urllib.request.Request(url, data=data, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read()


def _prompt_has_missing_model(prompt):
    """检查 prompt 里的模型类字段是否都还在可选列表里（防止脏历史）"""
    try:
        oi = _object_info()
    except Exception:
        return False
    for node in prompt.values():
        if not isinstance(node, dict):
            continue
        ct = node.get("class_type", "")
        ins = node.get("inputs") or {}
        for k, v in ins.items():
            if k in MODEL_KEYS and isinstance(v, str):
                opts = _options(oi, ct, k)
                if opts and v not in opts:
                    return True
    return False



def _resolve_text_source(prompt, link, depth=0):
    """沿链接一路向上找真正的文本来源节点（优先更上游）"""
    if depth > 5:
        return None, []
    try:
        nid = str(link[0])
    except Exception:
        return None, []
    node = prompt.get(nid)
    if not isinstance(node, dict):
        return None, []
    ins = node.get("inputs") or {}
    cands = [(k, v) for k, v in ins.items()
             if isinstance(v, str) and len(v) < 4000 and k not in SKIP_TEXT_KEYS]
    PROMPTISH = ("text", "prompt", "user_prompt", "positive", "content", "value",
                 "tags", "quality_prompt", "artist_tags", "character_tags",
                 "clothing_tags", "pose_tags", "background_tags", "extra_prompt")

    def _score(cs):
        sc = 0
        for k, v in cs:
            if k in PROMPTISH:
                sc = max(sc, 2)
            if len(v) >= 80:
                sc = max(sc, 1)
        return sc

    # 先试着往上游追：上游如果也是提示词节点，就以上游为准
    # （像 StringConcatenate 这类节点身上会残留一份标签字段，但改了不生效）
    for _k, v in ins.items():
        if isinstance(v, list) and len(v) == 2:
            up_id, up_cands = _resolve_text_source(prompt, v, depth + 1)
            if up_id and _score(up_cands) > 0:
                return up_id, up_cands

    if cands and _score(cands) > 0:
        return nid, cands
    return None, []


def _tag_node(prompt):
    """找出真正装提示词标签的节点（AnimaPromptPlus 这类）。

    优先按字段名认（character_tags 等），认不到再看有没有 >=3 个 *_tags /
    *_prompt 形态的键。只认字面字符串值，连线值不算。
    """
    best, best_hits = None, 0
    for nid, node in (prompt or {}).items():
        if not isinstance(node, dict):
            continue
        ins = node.get("inputs") or {}
        hits = [k for k in TAG_KEYS
                if isinstance(ins.get(k), str) and k not in SKIP_TEXT_KEYS]
        if len(hits) > best_hits:
            best, best_hits = nid, len(hits)
    if best and best_hits >= 2:
        return best
    for nid, node in (prompt or {}).items():
        if not isinstance(node, dict):
            continue
        ins = node.get("inputs") or {}
        soft = [k for k, v in ins.items()
                if isinstance(v, str) and k not in SKIP_TEXT_KEYS
                and (k.endswith("_tags") or k.endswith("_prompt"))]
        if len(soft) >= 3:
            return nid
    return None


def _upstream_of(prompt, link, depth=0, max_depth=8):
    """沿连线一路向上，返回所有能到达的节点 id（含起点），用于判断谁真正喂给采样器"""
    out, seen = [], set()
    stack = [(link, depth)]
    while stack:
        cur, d = stack.pop()
        if not isinstance(cur, list) or len(cur) != 2 or d > max_depth:
            continue
        nid = str(cur[0])
        if nid in seen:
            continue
        seen.add(nid)
        out.append(nid)
        node = prompt.get(nid)
        if not isinstance(node, dict):
            continue
        for v in (node.get("inputs") or {}).values():
            if isinstance(v, list) and len(v) == 2:
                stack.append((v, d + 1))
    return out


def _live_prompt_nodes(prompt):
    """从采样器出发，沿连线双向走一遍，得到「真正参与出图」的节点集合。

    上下游都要走：放大 / 保存这类节点在采样器下游，只往上游走会把它们误判成
    死节点，把别的预设的放大模型选项弄丢。断开的 Note / 备注才会被排除。
    """
    if not isinstance(prompt, dict):
        return set()
    edges = {}
    for nid, node in prompt.items():
        if not isinstance(node, dict):
            continue
        a = str(nid)
        for v in (node.get("inputs") or {}).values():
            if isinstance(v, list) and len(v) == 2:
                b = str(v[0])
                if b not in prompt:
                    continue
                edges.setdefault(a, set()).add(b)
                edges.setdefault(b, set()).add(a)
    seeds = [str(nid) for nid, n in prompt.items() if _is_sampler_node(n)]
    if not seeds:
        return set()
    live, stack = set(), list(seeds)
    while stack:
        cur = stack.pop()
        if cur in live:
            continue
        live.add(cur)
        stack.extend(edges.get(cur, ()))
    return live


def _cond_sets(prompt):
    """返回 (正面链路上的节点集合, 负面链路上的节点集合)。

    兼容 KSampler 直连 positive/negative，以及 SamplerCustomAdvanced -> CFGGuider/BasicGuider。
    同一个节点可能两边都连（少见），判断时正面优先。
    """
    pos, neg = set(), set()

    def _inspect_cond_holder(ins):
        if not isinstance(ins, dict):
            return
        for pk in ("positive", "conditioning"):
            v = ins.get(pk)
            if isinstance(v, list) and len(v) == 2:
                pos.update(_upstream_of(prompt, v))
        v = ins.get("negative")
        if isinstance(v, list) and len(v) == 2:
            neg.update(_upstream_of(prompt, v))

    for nid, node in (prompt or {}).items():
        if not _is_sampler_node(node):
            continue
        ins = node.get("inputs") or {}
        _inspect_cond_holder(ins)
        gv = ins.get("guider")
        if isinstance(gv, list) and len(gv) == 2:
            gnode = (prompt or {}).get(str(gv[0]))
            if isinstance(gnode, dict):
                _inspect_cond_holder(gnode.get("inputs") or {})
    return pos, neg


_RES_RE = re.compile(r"^\s*(\d{2,5})\s*[xX×*]\s*(\d{2,5})\s*$")


def _parse_resolution(text):
    """把 easy pixels 的 "768 x 1280" 拆成 (768, 1280)；不是这形态返回 None"""
    m = _RES_RE.match(str(text or ""))
    if not m:
        return None
    w, h = int(m.group(1)), int(m.group(2))
    if not (16 <= w <= 16384 and 16 <= h <= 16384):
        return None
    return w, h


def _resolution_nodes(prompt):
    """找出「真正决定出图尺寸」的节点。

    有些节点（如 easy pixels）除了 resolution 字符串，还挂着 width/height
    两个不参与连线的废 widget；直接把它们当可编辑项会让 App 的分辨率胶囊
    写到一个不生效的地方。所以这里优先认 resolution 字面值，并把该节点
    上不参与连线的 width/height 标记为 shadow（由 resolution 派生）。
    """
    out = []
    for nid, node in (prompt or {}).items():
        if not isinstance(node, dict):
            continue
        ins = node.get("inputs") or {}
        res = ins.get("resolution")
        dims = _parse_resolution(res) if isinstance(res, str) else None
        if dims:
            out.append({"node": str(nid), "mode": "resolution",
                        "resolution": res, "w": dims[0], "h": dims[1],
                        "flip": ins.get("flip_w/h") if isinstance(ins.get("flip_w/h"), bool) else None})
            continue
        w, h = ins.get("width"), ins.get("height")
        if isinstance(w, int) and isinstance(h, int) and not isinstance(w, bool) and not isinstance(h, bool):
            out.append({"node": str(nid), "mode": "wh", "w": w, "h": h})
    return out


def _last_prompt():
    """取最近一条真正的工作流（必须含采样器，跳过翻译/工具类小图）"""
    hist = _get(COMFY + "/history?max_items=10")
    if not hist:
        return None, None
    for pid, item in hist.items():
        try:
            p = item["prompt"][2]
        except Exception:
            continue
        if not any(isinstance(n, dict) and (
                n.get("class_type") in SAMPLERS
                or "sampler" in (n.get("class_type") or "").lower()
                or "detailer" in (n.get("class_type") or "").lower())
                for n in p.values()):
            continue
        # 跳过模型文件已不存在的脏记录，避免面板默认带出一个坏值
        if _prompt_has_missing_model(p):
            continue
        return pid, p
    # 历史里全是脏记录（模型文件已不存在）→ 回落到最新预设
    try:
        for m in list_presets():
            pv = load_preset(m["hash"])
            if pv and not _prompt_has_missing_model(pv):
                return m["hash"], pv
    except Exception:
        pass
    pid = list(hist.keys())[0]
    return pid, hist[pid]["prompt"][2]


def _options(oi, cls, key):
    """兼容两种格式：纯列表 OR [\"COMBO\", {options:[...]}]"""
    try:
        spec = oi[cls]["input"]["required"].get(key)
        if spec is None:
            spec = (oi[cls]["input"].get("optional") or {}).get(key)
        if not spec:
            return []
        v = spec[0]
        if isinstance(v, list):
            return v
        if isinstance(v, str) and len(spec) > 1 and isinstance(spec[1], dict):
            return spec[1].get("options", []) or []
        return []
    except Exception:
        return []


def _label(key, title=""):
    if key in LABELS:
        return LABELS[key]
    return title or key


def _find_sample(prompt):
    samp = lat = None
    for nid, n in prompt.items():
        if not isinstance(n, dict):
            continue
        if _is_sampler_node(n) and samp is None:
            samp = nid
        if _is_latent_node(n) and lat is None:
            lat = nid
    return samp, lat


def _resolve_link(prompt, oi, val):
    """把链接参数解析到源节点的具体输入键（按输出槽名匹配）"""
    if not (isinstance(val, list) and len(val) == 2):
        return None
    src_id, slot = str(val[0]), int(val[1])
    src = prompt.get(src_id) or {}
    cls = src.get("class_type")
    ins = src.get("inputs") or {}
    names = (oi.get(cls, {}) or {}).get("output_name") or []
    name = names[slot] if slot < len(names) else None
    cands = []
    if name:
        cands = [name, name.replace("_norm", ""), name.replace("_out", ""),
                 name.replace("_int", "")]
    for c in cands:
        if c in ins and isinstance(ins[c], (int, float)):
            return src_id, c, ins[c]
    nums = [(k, v) for k, v in ins.items() if isinstance(v, (int, float))]
    if len(nums) == 1:
        return src_id, nums[0][0], nums[0][1]
    return None


def _form(preset_id=None):
    if preset_id:
        prompt = load_preset(preset_id)
        pid = preset_id
        if not prompt:
            return {"ok": False, "msg": "预设不存在"}
    else:
        pid, prompt = _last_prompt()
    if not prompt:
        return {"ok": False, "msg": "还没有历史任务可作为模板"}

    oi = _object_info()
    loaders, loras, lora_managers, texts, groups = [], [], [], [], []
    has_marks = any(_is_mobile_marked(n) for n in prompt.values() if isinstance(n, dict))

    # ---- 模型文件下拉 ----
    for nid, node in prompt.items():
        if not isinstance(node, dict):
            continue
        if has_marks and not _is_mobile_marked(node):
            continue
        ct = node.get("class_type", "")
        ins = node.get("inputs") or {}
        title = _clean_title((node.get("_meta") or {}).get("title", "") or "")
        for k, v in ins.items():
            if k in MODEL_KEYS and k != "lora_name" and isinstance(v, str):
                opts = _options(oi, ct, k)
                if opts:
                    stale = v not in opts
                    if stale:
                        # 保留坏值并置顶，避免下拉框静默换成第一个模型
                        opts = ["（缺失）" + v] + list(opts)
                    loaders.append({"node": nid, "key": k, "label": _label(k, title),
                                    "value": ("（缺失）" + v) if stale else v,
                                    "options": opts, "stale": stale})
        if ct == LORA_MANAGER_LOADER_CLS:
            lora_managers.append({
                "node": str(nid),
                "title": title or "LoRA 管理",
                "key": "__lm_loras",
                "items": _lm_items(node),
            })
        elif ct == POWER_LORA_CLS:
            lora_managers.append({
                "node": str(nid),
                "title": title or "LoRA 管理",
                "key": "__rg_power_loras",
                "items": _pl_items(node),
            })
        elif ct in LORAS:
            loras.append({"node": nid, "title": title,
                          "lora_name": ins.get("lora_name"),
                          "key": "lora_name", "strength_key": "strength_model",
                          "options": _options(oi, ct, "lora_name"),
                          "strength_model": ins.get("strength_model", 1.0),
                          "strength_clip": ins.get("strength_clip")})
        elif "Lora Loader Stack" in ct:
            # rgthree 的堆栈节点：一个节点里装多个槽位 lora_01..lora_NN
            opts = _options(oi, ct, "lora_01")
            if not opts:
                opts = _options(oi, "LoraLoader", "lora_name")
            for i in range(1, 9):
                k = "lora_0%d" % i
                if k not in ins:
                    continue
                v = ins.get(k)
                if not isinstance(v, str) or not v or v == "None":
                    continue
                loras.append({"node": nid, "title": "LoRA 槽 %d" % i,
                              "lora_name": v, "key": k,
                              "strength_key": "strength_0%d" % i,
                              "options": opts,
                              "strength_model": ins.get("strength_0%d" % i, 1.0),
                              "strength_clip": None,
                              "stack": True})
        elif ct == "CR LoRA Stack":
            opts = _options(oi, ct, "lora_name_1") or _options(oi, "LoraLoader", "lora_name")
            for i in range(1, 4):
                k = "lora_name_%d" % i
                if k not in ins:
                    continue
                if str(ins.get("switch_%d" % i, "On")).lower() in ("off", "false", "0"):
                    continue
                v = ins.get(k)
                if not isinstance(v, str) or not v or v == "None":
                    continue
                loras.append({"node": nid, "title": "LoRA 槽 %d" % i,
                              "lora_name": v, "key": k,
                              "strength_key": "model_weight_%d" % i,
                              "options": opts,
                              "strength_model": ins.get("model_weight_%d" % i, 1.0),
                              "strength_clip": ins.get("clip_weight_%d" % i),
                              "stack": True})

    # ---- 采样器（兼容标准 KSampler 以及 Flux/SD3 拆分式 SamplerCustomAdvanced）----
    pos_set_pre, _ = _cond_sets(prompt)
    snodes = [nid for nid, n in prompt.items() if _is_sampler_node(n)]
    snodes.sort(key=lambda x: (int(x) if str(x).isdigit() else 0))

    def _append_sampler_param(items, seen_keys, target_nid, target_node, key, label):
        if key in seen_keys:
            return
        tins = (target_node or {}).get("inputs") or {}
        if key not in tins:
            return
        v = tins[key]
        if isinstance(v, list) or _as_link(v) is not None:
            return
        opts = _options(oi, target_node.get("class_type"), key) if isinstance(v, str) else []
        seen_keys.add(key)
        items.append({"node": str(target_nid), "key": key, "label": label, "value": v,
                      "options": opts or None})

    for nid in snodes:
        node = prompt[nid]
        ins = node.get("inputs") or {}
        title = _clean_title((node.get("_meta") or {}).get("title") or ("采样器 " + str(nid)))
        items = []
        seen_keys = set()
        for key, label in (("steps", "步数"), ("cfg", "CFG"),
                           ("sampler_name", "采样器"), ("scheduler", "调度器"),
                           ("denoise", "降噪")):
            _append_sampler_param(items, seen_keys, nid, node, key, label)
        for sk in ("seed", "noise_seed"):
            if isinstance(ins.get(sk), int) and not isinstance(ins.get(sk), bool):
                seen_keys.add("seed")
                items.append({"node": str(nid), "key": sk, "label": "种子",
                              "value": ins[sk], "options": None})
                break

        # 拆分式采样器（SamplerCustomAdvanced / SamplerCustom）从上游聚合核心参数
        upstream_map = {}
        for link_k in ("sigmas", "guider", "sampler", "noise"):
            lv = ins.get(link_k)
            if isinstance(lv, list) and len(lv) == 2:
                uid = str(lv[0])
                unode = prompt.get(uid)
                if isinstance(unode, dict):
                    upstream_map[link_k] = (uid, unode)
        if "sigmas" in upstream_map:
            uid, unode = upstream_map["sigmas"]
            _append_sampler_param(items, seen_keys, uid, unode, "steps", "步数")
            _append_sampler_param(items, seen_keys, uid, unode, "scheduler", "调度器")
            _append_sampler_param(items, seen_keys, uid, unode, "denoise", "降噪")
        if "guider" in upstream_map:
            uid, unode = upstream_map["guider"]
            _append_sampler_param(items, seen_keys, uid, unode, "cfg", "CFG")
            # 若 guider 上游挂着 FluxGuidance，把 guidance 也并进主采样卡片
            for gk in ("conditioning", "positive"):
                glv = (unode.get("inputs") or {}).get(gk)
                if isinstance(glv, list) and len(glv) == 2:
                    fnode = prompt.get(str(glv[0]))
                    if isinstance(fnode, dict) and "guidance" in (fnode.get("inputs") or {}):
                        _append_sampler_param(items, seen_keys, str(glv[0]), fnode, "guidance", "引导")
        if "sampler" in upstream_map:
            uid, unode = upstream_map["sampler"]
            _append_sampler_param(items, seen_keys, uid, unode, "sampler_name", "采样器")
        if "noise" in upstream_map and "seed" not in seen_keys:
            uid, unode = upstream_map["noise"]
            uins = unode.get("inputs") or {}
            for sk in ("noise_seed", "seed"):
                if isinstance(uins.get(sk), int) and not isinstance(uins.get(sk), bool):
                    seen_keys.add("seed")
                    items.append({"node": uid, "key": sk, "label": "种子",
                                  "value": uins[sk], "options": None})
                    break
        # 普通 KSampler 搭配 FluxGuidance 的场景
        if "guidance" not in seen_keys and "cfg" not in seen_keys:
            for pnid in pos_set_pre:
                pnode = prompt.get(pnid)
                if isinstance(pnode, dict) and pnode.get("class_type") == "FluxGuidance":
                    _append_sampler_param(items, seen_keys, pnid, pnode, "guidance", "引导")
                    break

        if items:
            gkind = "sampler" if (not has_marks or _is_mobile_marked(node)) else "extra"
            groups.append({"title": title, "kind": gkind, "items": items})

    # ---- 分辨率来源节点（既支持连线源如 easy pixels，也支持标准 EmptyLatentImage 字面宽高）----
    res_nodes = []
    latent_nids = [nid for nid, n in prompt.items() if _is_latent_node(n, oi)]
    for nid in latent_nids:
        node = prompt[nid]
        ins = node.get("inputs") or {}
        has_linked_wh = False
        for k in ("width", "height"):
            v = ins.get(k)
            if isinstance(v, list) and len(v) == 2:
                has_linked_wh = True
                src = str(v[0])
                if src not in res_nodes:
                    res_nodes.append(src)
        if not has_linked_wh:
            w, h = ins.get("width"), ins.get("height")
            res_v = ins.get("resolution")
            if (isinstance(res_v, str) and _parse_resolution(res_v)) or (
                isinstance(w, int) and isinstance(h, int)
                and not isinstance(w, bool) and not isinstance(h, bool)
            ):
                if str(nid) not in res_nodes:
                    res_nodes.append(str(nid))
    for src in res_nodes:
        node = prompt.get(src) or {}
        ins = node.get("inputs") or {}
        ct = node.get("class_type", "")
        title = _clean_title((node.get("_meta") or {}).get("title") or ("分辨率" if _is_latent_node(node, oi) else str(ct)))
        items = []
        res_v = ins.get("resolution")
        dims = _parse_resolution(res_v) if isinstance(res_v, str) else None
        if dims:
            # resolution 字符串才是真尺寸；同节点上不参与连线的 width/height 是
            # 影子 widget（easy pixels 就是这种），写进去不生效，一律不暴露
            opts = _options(oi, ct, "resolution") or []
            if res_v not in opts:
                opts = [res_v] + list(opts)
            items.append({"node": src, "key": "resolution", "label": "分辨率",
                          "value": res_v, "options": opts, "w": dims[0], "h": dims[1]})
            for key, v in ins.items():
                if key.lower().startswith("flip") and isinstance(v, bool):
                    items.append({"node": src, "key": key, "label": "翻转宽高",
                                  "value": v, "options": None, "bool": True})
        else:
            for key in ("width", "height", "scale"):
                if key not in ins:
                    continue
                v = ins[key]
                if isinstance(v, list):
                    continue          # 连线取值，跳过
                opts = _options(oi, ct, key) if isinstance(v, str) else []
                items.append({"node": src, "key": key, "label": _label(key),
                              "value": v, "options": opts or None})
            for key, v in ins.items():
                if isinstance(v, bool):
                    label = "翻转宽高" if key.lower().startswith("flip") else key
                    items.append({"node": src, "key": key, "label": label,
                                  "value": v, "options": None, "bool": True})
        if items:
            gkind = "resolution" if (not has_marks or _is_mobile_marked(node)) else "extra"
            groups.append({"title": title, "kind": gkind, "items": items})

    # ---- latent 自身（生成数量）----
    for nid in latent_nids:
        node = prompt[nid]
        ins = node.get("inputs") or {}
        if isinstance(ins.get("batch_size"), int) and not isinstance(ins.get("batch_size"), bool):
            gkind = "batch" if (not has_marks or _is_mobile_marked(node)) else "extra"
            groups.append({"title": "批量", "kind": gkind, "items": [
                {"node": nid, "key": "batch_size", "label": "生成数量",
                 "value": ins["batch_size"], "options": None}]})
            break

    # ---- 文本 ----
    seen = set()
    pos_set, neg_set = _cond_sets(prompt)

    # 标签组装节点（AnimaPromptPlus 等）：7 个标签字段才是真正的正面提示词。
    # 它可能根本没连到 CLIPTextEncode，而是走 Prompt(LoraManager).trigger_words，
    # 所以必须独立识别，不能靠 class_type == "CLIPTextEncode"。
    tag_nid = _tag_node(prompt)
    if tag_nid:
        tnode = prompt.get(tag_nid) or {}
        tcls = tnode.get("class_type") or ""
        ttitle = _clean_title((tnode.get("_meta") or {}).get("title") or tcls).replace(chr(10), " ").strip()
        tins = tnode.get("inputs") or {}
        order = [k for k in TAG_KEYS if isinstance(tins.get(k), str)]
        order += [k for k, v in tins.items()
                  if isinstance(v, str) and k not in order and k not in SKIP_TEXT_KEYS
                  and not _options(oi, tcls, k)]
        for k in order:
            if (tag_nid, k) in seen:
                continue
            seen.add((tag_nid, k))
            texts.append({"group": "正面提示词" + (" · " + ttitle if ttitle else ""),
                          "node": str(tag_nid), "key": k, "label": _label(k),
                          "value": tins.get(k)})

    for nid, node in prompt.items():
        if not isinstance(node, dict):
            continue
        ncls = node.get("class_type") or ""
        tkeys = TEXT_ENCODE_KEYS.get(ncls)
        if not tkeys:
            continue
        ins = node.get("inputs") or {}
        title = _clean_title((node.get("_meta") or {}).get("title", "") or "")
        # 极性优先看图结构（谁喂给采样器的 negative 输入），标题只作为兜底 ——
        # 负面节点常常没起名字，靠标题判断会把它错当成正面提示词
        nid_s = str(nid)
        is_neg = (nid_s in neg_set and nid_s not in pos_set) or \
                 any(x in title for x in ("负面", "反向", "负向")) or "negative" in title.lower()
        for tkey in tkeys:
            if tkey not in ins:
                continue
            tv = ins.get(tkey)
            if isinstance(tv, str):
                if has_marks and not _is_mobile_marked(node):
                    continue
                sig = (nid, tkey)
                if sig not in seen:
                    seen.add(sig)
                    lbl = _label(tkey) if tkey != "text" else "提示词"
                    texts.append({"group": "负面提示词" if is_neg else "正面提示词",
                                  "node": nid, "key": tkey, "label": lbl,
                                  "value": tv})
                continue
            if not (isinstance(tv, list) and len(tv) == 2):
                continue
            src_id, src_cands = _resolve_text_source(prompt, tv)
            src = prompt.get(str(src_id)) if src_id else None
            if not isinstance(src, dict):
                continue
            stitle = _clean_title((src.get("_meta") or {}).get("title", "")
                                  or src.get("class_type", "")).replace(chr(10), " ").strip()
            cands = src_cands
            # 判断这是"LLM/优化器节点"还是"提示词组装节点"
            CONFIG_MARK = ("rule", "llm", "service", "system", "temperature",
                           "max_token", "api", "model")
            is_optimizer = any(any(c in k.lower() for c in CONFIG_MARK) for k, _ in cands)

            if is_optimizer:
                # 先沿优化器的链接输入往上找"标签组装节点"（如 AnimaPromptPlus）
                up = None
                for _k, _v in (src.get("inputs") or {}).items():
                    if isinstance(_v, list) and len(_v) == 2:
                        cand_up = prompt.get(str(_v[0]))
                        if isinstance(cand_up, dict):
                            up = cand_up
                            break
                if isinstance(up, dict):
                    uc = [(k, v) for k, v in (up.get("inputs") or {}).items()
                          if isinstance(v, str) and len(v) < 4000 and k not in SKIP_TEXT_KEYS]
                    if len(uc) >= 2:          # 上游确实是标签组装节点
                        ut = _clean_title((up.get("_meta") or {}).get("title", "") or up.get("class_type", ""))
                        if not has_marks or _is_mobile_marked(node) or _is_mobile_marked(src) or _is_mobile_marked(up):
                            for k, v in uc:
                                sig = (str(_v[0]), k)
                                if sig in seen:
                                    continue
                                seen.add(sig)
                                texts.append({"group": "正面提示词 · " + ut,
                                              "node": str(_v[0]), "key": k,
                                              "label": _label(k), "value": v})
                        # 优化器自己的 user_prompt 非空时，额外给一个"附加要求"
                        _up2 = (src.get("inputs") or {}).get("user_prompt")
                        if isinstance(_up2, str) and _up2.strip():
                            if not has_marks or _is_mobile_marked(node) or _is_mobile_marked(src):
                                sig = (str(src_id or tv[0]), "user_prompt")
                                if sig not in seen:
                                    seen.add(sig)
                                    texts.append({"group": "正面提示词 · 附加要求",
                                                  "node": str(src_id or tv[0]), "key": "user_prompt",
                                                  "label": "附加要求", "value": _up2})
                        continue

                # 找不到上游：退回只取一个提示词字段
                PRIORITY = ("user_prompt", "text", "prompt", "positive", "content")
                pick = None
                for pk in PRIORITY:
                    for k, v in cands:
                        if k == pk:
                            pick = (k, v)
                            break
                    if pick:
                        break
                if not pick and cands:
                    pick = max(cands, key=lambda kv: len(kv[1]))
                chosen = [pick] if pick else []
            else:
                # 组装节点：所有标签字段都要（画质/画师/角色…）
                chosen = cands

            _src_id = str(src_id) if src_id else str(tv[0])
            # 链路上的长段落 / caption 文本节点始终归入正面提示词（不受当前字数是否 >= 60 影响）
            try:
                _seen_ids = {_src_id, str(tv[0])}
                _queue = [str(tv[0])]
                _depth = 0
                _PLUMB = {"stringconcatenate", "stringjoin", "stringformat",
                          "stringreplace", "stringsplit", "stringcombine",
                          "concatstring", "textcombine", "stringappend"}
                _TEXT_NODE_CLS = {"primitivestring", "primitivestringmultiline",
                                  "stringconstant", "stringconstantmultiline",
                                  "textmultiline", "text multiline", "string"}
                _TEXT_VAL_KEYS = {"value", "text", "string", "caption", "prompt", "content"}
                _OPT_SKIP_KEYS = {"system_prompt", "rule", "llm_service", "api_key", "model"}
                while _queue and _depth < 4 and not is_neg:
                    _next = []
                    for _q in _queue:
                        _qn = prompt.get(_q)
                        if not isinstance(_qn, dict):
                            continue
                        _qcls_raw = _qn.get("class_type") or ""
                        _qcls = _qcls_raw.lower()
                        _is_plumb = _qcls in _PLUMB
                        _ttl = _clean_title(((_qn.get("_meta") or {}).get("title")
                                or _qcls_raw).replace(chr(10), " "))
                        _ttl_low = _ttl.lower()
                        _is_cap_node = (
                            _qcls in _TEXT_NODE_CLS
                            or "primitivestring" in _qcls
                            or "caption" in _ttl_low
                            or "自然语言" in _ttl
                            or "描述" in _ttl
                        )
                        for _k2, _v2 in (_qn.get("inputs") or {}).items():
                            if isinstance(_v2, list) and len(_v2) == 2:
                                _up = str(_v2[0])
                                if _up in _seen_ids:
                                    continue
                                _seen_ids.add(_up)
                                _next.append(_up)
                            elif (not _is_plumb and isinstance(_v2, str)
                                  and _k2 not in SKIP_TEXT_KEYS
                                  and _k2.lower() not in _OPT_SKIP_KEYS
                                  and not _options(oi, _qcls_raw, _k2)
                                  and (
                                      (_is_cap_node and _k2.lower() in _TEXT_VAL_KEYS)
                                      or (len(_v2) >= 60 and _k2 not in {c[0] for c in (src_cands or [])})
                                  )):
                                if has_marks and not (_is_mobile_marked(node) or _is_mobile_marked(_qn)):
                                    continue
                                _sig2 = (_q, _k2)
                                if _sig2 not in seen:
                                    seen.add(_sig2)
                                    texts.append({
                                        "group": "正面提示词 · " + (_ttl[:16] or "补充"),
                                        "node": _q, "key": _k2,
                                        "label": _label(_k2),
                                        "value": _v2,
                                        "derived": True,   # 派生字段：默认不继承旧值
                                    })
                    _queue = _next
                    _depth += 1
            except Exception:
                pass
            ORDER = ["quality_prompt", "artist_tags", "character_tags",
                     "clothing_tags", "pose_tags", "background_tags", "extra_prompt"]
            def _ok(item):
                key = item[0]
                return ORDER.index(key) if key in ORDER else 99
            chosen = sorted(chosen, key=_ok)
            if not has_marks or _is_mobile_marked(node) or _is_mobile_marked(src):
                for k, v in chosen:
                    sig = (_src_id, k)
                    if sig in seen:
                        continue
                    seen.add(sig)
                    texts.append({"group": "正面提示词" + (" · " + stitle if stitle else ""),
                                  "node": _src_id, "key": k,
                                  "label": _label(k), "value": v})

    # 顺序：正面标签 → 正面长段落（caption 等）→ 负面
    def _text_rank(x):
        g = x.get("group") or ""
        gl = g.lower()
        if not g.startswith("正面"):
            return 2
        if "caption" in gl or "补充" in g or "自然语言" in g or "描述" in g:
            return 1
        return 0
    texts.sort(key=_text_rank)

    # ---- 其他可编辑参数（保证不丢节点）----
    used = set()
    for x in loaders:
        used.add(str(x["node"]))
    for x in loras:
        used.add(str(x["node"]))
    for x in lora_managers:
        used.add(str(x["node"]))
    for g in groups:
        for it in (g.get("items") or []):
            used.add(str(it["node"]))
    for x in texts:                      # 文本来源节点不能再进"其他参数"
        used.add(str(x["node"]))
    # 真正参与出图的节点；没连到采样器的备注/预览类一律不进表单
    live = _live_prompt_nodes(prompt) if prompt else set()
    SKIP_CLS = {"SaveImage", "PreviewImage", "VAEDecode", "VAEEncode",
                "SimpleImageCompare", "ImageCompare",
                # 纯连线/拼接类节点，没有值得调的参数
                "StringConcatenate", "StringJoin", "StringFormat", "StringReplace",
                "StringSplit", "TextCombine", "ConcatString", "PrimitiveNode"}
    for nid, node in prompt.items():
        if not isinstance(node, dict):
            continue
        ct = node.get("class_type", "")
        if (str(nid) in used or ct in SKIP_CLS or _is_sampler_node(node) or _is_latent_node(node, oi)
                or ct == POWER_LORA_CLS
                or (ct in LORAS and not has_marks)
                or (ct in TEXT_ENCODE_KEYS and not has_marks)):
            continue
        # LoRA Manager 三件套：LoRA 交给 ComfyUI 原生界面改，App 不提供入口
        if ct in LORA_MANAGER_CLS:
            continue
        # 只显示不写图的节点（Note / 预览 / Danbooru 面板）→ 收起，别让人误改
        if ct in DISPLAY_ONLY_CLS:
            continue
        if live and str(nid) not in live:
            continue
        ins = node.get("inputs") or {}
        items = []
        for k, v in ins.items():
            if isinstance(v, list):
                continue
            if isinstance(v, bool) or isinstance(v, (int, float)):
                items.append({"node": nid, "key": k, "label": _label(k),
                              "value": v, "options": None})
            elif isinstance(v, str):
                opts = _options(oi, ct, k)
                if opts:
                    items.append({"node": nid, "key": k, "label": _label(k),
                                  "value": v, "options": opts})
                elif len(v) < 2000 and k not in ("filename_prefix",):
                    # 没有选项的普通字符串：照样给个文本框，保证不漏节点
                    items.append({"node": nid, "key": k, "label": _label(k),
                                  "value": v, "options": None, "multiline": len(v) > 60})
        if items:
            title = _clean_title((node.get("_meta") or {}).get("title") or ct)
            gkind = "pinned" if (has_marks and _is_mobile_marked(node)) else "extra"
            groups.append({"title": title, "kind": gkind, "cls": ct, "items": items})

    # 同名组加序号，避免重复标题和 App LazyColumn 键冲突
    title_count = {}
    for g in groups:
        title_count[g["title"]] = title_count.get(g["title"], 0) + 1
    seen_t = {}
    for g in groups:
        t = g["title"]
        if title_count.get(t, 0) > 1:
            seen_t[t] = seen_t.get(t, 0) + 1
            g["title"] = "%s %d" % (t, seen_t[t])

    try:
        _lora_opts = _options(oi, "LoraLoader", "lora_name") or _options(oi, "LoraLoaderModelOnly", "lora_name")
    except Exception:
        _lora_opts = []
    _meta = get_preset_meta(pid) if pid else None
    _title = (_meta or {}).get("name") or _clean_preset_title({"hash": pid or ""}, prompt)
    return {"ok": True, "prompt_id": pid, "title": _title,
            "model": (_meta or {}).get("model") or "",
            "workflow_name": (_meta or {}).get("workflow_name") or "",
            "lora_options": _lora_opts,
            "lora_managers": lora_managers,
            "loaders": loaders, "loras": loras,
            "texts": texts, "groups": groups}


def _bypass_optimizers(prompt):
    """把 LLM/优化类节点短路：下游直接连到它的上游"""
    OPT_MARKS = ("rule", "llm_service", "system_prompt")
    n = 0
    for nid, node in list(prompt.items()):
        if not isinstance(node, dict):
            continue
        ins = node.get("inputs") or {}
        if not any(k in ins for k in OPT_MARKS):
            continue
        up = None
        for k, v in ins.items():
            if isinstance(v, list) and len(v) == 2:
                up = v
                break
        if not up:
            continue
        for other in prompt.values():
            if not isinstance(other, dict) or other is node:
                continue
            oi = other.get("inputs") or {}
            for k, v in list(oi.items()):
                if isinstance(v, list) and len(v) == 2 and str(v[0]) == str(nid):
                    oi[k] = list(up)
                    n += 1
        prompt.pop(nid, None)
    return n


def _apply_edits(prompt, edits):
    """按原值类型转换后写回"""
    changed = []
    for nid, kv in (edits or {}).items():
        nid = str(nid)
        if nid not in prompt:
            continue
        ins = prompt[nid].setdefault("inputs", {})
        for k, v in (kv or {}).items():
            if k == "__lm_loras" and prompt[nid].get("class_type") == LORA_MANAGER_LOADER_CLS:
                try:
                    arr = json.loads(v) if isinstance(v, str) else v
                except Exception:
                    continue
                if not isinstance(arr, list):
                    continue
                # 保留原条目上的 UI 辅助字段（expanded/selected/locked）
                prev_raw = ins.get("loras")
                prev_seq = prev_raw.get("__value__") if isinstance(prev_raw, dict) else (
                    prev_raw if isinstance(prev_raw, list) else [])
                prev_map = {}
                for pit in (prev_seq or []):
                    if isinstance(pit, dict) and pit.get("name"):
                        prev_map[_lm_stem(pit.get("name"))] = pit
                new_list = []
                for it in arr:
                    if not isinstance(it, dict):
                        continue
                    nm = _lm_stem(it.get("name"))
                    if not nm:
                        continue
                    try:
                        st = float(it.get("strength", 1.0))
                    except (TypeError, ValueError):
                        st = 1.0
                    try:
                        cs = float(it.get("clipStrength", st))
                    except (TypeError, ValueError):
                        cs = st
                    prev = prev_map.get(nm) or {}
                    new_list.append({
                        "name": nm,
                        "strength": round(st, 4),
                        "active": bool(it.get("active", True)),
                        "expanded": bool(prev.get("expanded", False)),
                        "clipStrength": round(cs, 4),
                        "selected": bool(prev.get("selected", False)),
                        "locked": bool(prev.get("locked", False)),
                    })
                ins["loras"] = {"__value__": new_list}
                ins["text"] = _lm_format_text(new_list)
                changed.append("%s.__lm_loras" % nid)
                continue
            if k == "__rg_power_loras" and prompt[nid].get("class_type") == POWER_LORA_CLS:
                try:
                    arr = json.loads(v) if isinstance(v, str) else v
                except Exception:
                    continue
                if not isinstance(arr, list):
                    continue
                oi = _object_info()
                # 清空旧的 lora_N 槽位，保留 model / clip / PowerLoraLoaderHeaderWidget 等非槽位键
                for old_k in [kk for kk, vv in ins.items() if kk.startswith("lora_") and isinstance(vv, dict)]:
                    del ins[old_k]
                idx_slot = 1
                for it in arr:
                    if not isinstance(it, dict):
                        continue
                    nm = _pl_resolve_name(it.get("name"), oi)
                    if not nm:
                        continue
                    try:
                        st = float(it.get("strength", 1.0))
                    except (TypeError, ValueError):
                        st = 1.0
                    try:
                        cs = float(it.get("clipStrength", st))
                    except (TypeError, ValueError):
                        cs = st
                    slot_obj = {
                        "on": bool(it.get("active", True)),
                        "lora": nm,
                        "strength": round(st, 4),
                    }
                    if abs(cs - st) > 1e-4:
                        slot_obj["strengthTwo"] = round(cs, 4)
                    ins["lora_%d" % idx_slot] = slot_obj
                    idx_slot += 1
                changed.append("%s.__rg_power_loras" % nid)
                continue
            old = ins.get(k)
            # 这个输入是「连线」（来自别的节点），不能被字面值覆盖，
            # 否则会把 ["741",0] 这类连接串当成数值塞进去 → ComfyUI 校验失败
            if isinstance(old, list) or _as_link(old) is not None:
                continue
            try:
                if isinstance(old, bool):
                    if isinstance(v, bool):
                        pass
                    else:
                        v = str(v).lower() in ("1", "true", "yes", "on")
                elif isinstance(old, int):
                    v = int(float(v))
                elif isinstance(old, float):
                    v = float(v)
            except (TypeError, ValueError):
                continue
            ins[k] = v
            changed.append("%s.%s" % (nid, k))
    return changed


def _randomize_seed(prompt):
    """所有含整数 seed / noise_seed 的节点都换种子（兼容 RandomNoise/Detailer 等）"""
    for nid, n in prompt.items():
        if not isinstance(n, dict):
            continue
        ins = n.setdefault("inputs", {})
        for k in ("seed", "noise_seed"):
            v = ins.get(k)
            if isinstance(v, int) and not isinstance(v, bool):
                ins[k] = random.randint(0, 2 ** 32 - 1)


# ---------------- ComfyUI 校验错误 → 字段定位（唯一实现） ----------------
# POST /prompt 校验失败回 400，响应体形如：
# {"error": {"type": "prompt_outputs_failed_validation", "message": ...},
#  "node_errors": {"120": {"errors": [{"type": "value_not_in_list",
#      "message": "Value not in list", "details": "unet_name: 'x' not in [...]",
#      "extra_info": {"input_name": "unet_name", "received_value": "x"}}],
#      "class_type": "UNETLoader"}}}
ERR_TYPE_MAP = {
    "value_not_in_list": "invalid_enum",
    "required_input_missing": "missing",
    "invalid_input_type": "invalid_value",
    "exception_during_validation": "invalid_value",
    "custom_validation_failed": "invalid_value",
    "value_smaller_than_min": "range",
    "value_bigger_than_max": "range",
}


def _field_errors(resp):
    """把 node_errors 摊平成 [{"node","key","msg","type"}]；每 (node,key) 至多一条"""
    out = []
    if not isinstance(resp, dict):
        return out
    ne = resp.get("node_errors")
    if not isinstance(ne, dict) or not ne:
        return out
    for nid, box in ne.items():
        errs = box.get("errors") if isinstance(box, dict) else None
        if not isinstance(errs, list):
            errs = [box] if isinstance(box, dict) and box.get("message") else []
        seen = set()
        for it in errs:
            if not isinstance(it, dict):
                continue
            info = it.get("extra_info")
            key = info.get("input_name") if isinstance(info, dict) else ""
            if not isinstance(key, str) or not key:
                det = it.get("details")
                key = det.split(":", 1)[0].strip() if isinstance(det, str) else ""
            key = str(key or "")
            node = str(nid)
            if (node, key) in seen:      # 同一字段只留第一条
                continue
            seen.add((node, key))
            msg = it.get("message")
            if not isinstance(msg, str) or not msg.strip():
                msg = it.get("type") or "校验失败"
            out.append({"node": node, "key": key, "msg": str(msg)[:160],
                        "type": ERR_TYPE_MAP.get(str(it.get("type") or ""), "invalid_value")})
    return out


# ---------------- 翻译（复用 prompt-assistant 的 PromptTranslate 节点）----------------
TRANSLATE_SERVICE = os.environ.get("TRANSLATE_SERVICE", "Deepseek/deepseek-v4-flash")


def _translate(text, target="English", service=None):
    # 1. 优先用 App/插件已配置的 AI 接口直接翻译（不依赖 ComfyUI 翻译插件，更快更通用）
    try:
        import ai_assist
        out, _err = ai_assist.translate_text(text, target=target)
        if out:
            return out
    except Exception:
        pass

    # 2. 若本机 ComfyUI 装了 PromptTranslate + ShowText|pysssss 插件，则回退走原生节点
    oi = _object_info()
    if "PromptTranslate" not in oi or "ShowText|pysssss" not in oi:
        raise RuntimeError("请先在 App「设置 → AI 提示词服务」填写接口后即可使用翻译")

    service = service or TRANSLATE_SERVICE
    graph = {
        "1": {"class_type": "PromptTranslate", "inputs": {
            "source_text": text, "target_language": target,
            "translate_service": service,
            "ollama_auto_unload": False, "seed": 0}},
        "2": {"class_type": "ShowText|pysssss", "inputs": {"text": ["1", 0]}},
    }
    r = json.loads(_post(COMFY + "/prompt", {
        "prompt": graph, "client_id": "trm-%d" % int(time.time())}).decode() or "{}")
    pid = r.get("prompt_id")
    if not pid:
        raise RuntimeError("提交失败")
    for _ in range(60):
        time.sleep(0.5)
        h = _get(COMFY + "/history/" + pid, timeout=10)
        if pid not in h:
            continue
        item = h[pid]
        for node in (item.get("outputs") or {}).values():
            t = node.get("text")
            if isinstance(t, list) and t:
                return t[0]
        for m in ((item.get("status") or {}).get("messages") or []):
            if m[0] == "execution_error":
                raise RuntimeError(str(m[1].get("exception_message"))[:200])
        return ""
    raise TimeoutError("翻译超时")


def prompt_from_image(rel):
    """从 PNG 元数据里读回 API 格式工作流"""
    src = _safe(rel)
    if not src:
        return None
    try:
        from PIL import Image
        with Image.open(src) as im:
            info = getattr(im, "info", None) or {}
            raw = info.get("prompt") or info.get("Prompt") or info.get("workflow")
            if not raw:
                return None
            d = json.loads(raw)
            # API 格式：{nodeId: {class_type, inputs}}
            if isinstance(d, dict) and d and all(isinstance(v, dict) for v in d.values()):
                if any("class_type" in v for v in d.values() if isinstance(v, dict)):
                    return d
    except Exception:
        return None
    return None


# ---------------- 出图标签（结果页「看标签」） ----------------
_TEXT_LABEL = {
    "character_tags": "角色",
    "clothing_tags": "服装",
    "outfit_tags": "服装",
    "pose_tags": "动作",
    "action_tags": "动作",
    "background_tags": "背景",
    "scene_tags": "背景",
    "quality_prompt": "画质",
    "artist_tags": "画师",
    "extra_prompt": "补充",
    "text": "提示词",
    "prompt": "提示词",
    "string_a": "提示词",
    "string_b": "提示词",
}
_MODEL_EXT = (".safetensors", ".ckpt", ".pt", ".pth", ".bin", ".gguf", ".onnx")


def _is_prompt_value(k, v):
    """判断某个输入是不是「提示词文本」，避免把模型文件名当标签列出来"""
    if not isinstance(v, str):
        return False
    t = v.strip()
    if not t or len(t) > 8000:
        return False
    if t.lower().endswith(_MODEL_EXT):
        return False
    if k in _TEXT_LABEL or k.endswith("_tags") or k.endswith("_prompt"):
        return True
    if k in ("value", "string", "string_c"):
        return len(t) > 3 and (" " in t or "," in t)
    return False


def prompt_texts(rel):
    """把出图内嵌工作流整理成可读的标签分组

    返回 None 表示这张图没有内嵌工作流。否则：
    {"texts": [{"label", "text"}], "negative": str, "params": {...}}
    """
    pr = prompt_from_image(rel)
    if not pr:
        return None

    def _order(key):
        return (0, int(key)) if str(key).isdigit() else (1, str(key))

    groups, negs, seen = [], [], set()
    params = {"model": "", "loras": [], "steps": None, "cfg": None,
              "sampler": "", "scheduler": ""}
    for nid in sorted(pr.keys(), key=_order):
        node = pr[nid]
        if not isinstance(node, dict):
            continue
        cls = node.get("class_type", "")
        ins = node.get("inputs") or {}
        title = ((node.get("_meta") or {}).get("title") or "")
        is_neg = ("负面" in title) or ("反向" in title) or ("negative" in title.lower())
        if cls in SAMPLERS and params["steps"] is None:
            params["steps"] = ins.get("steps")
            params["cfg"] = ins.get("cfg")
            params["sampler"] = ins.get("sampler_name", "")
            params["scheduler"] = ins.get("scheduler", "")
        if cls in ("UNETLoader", "CheckpointLoaderSimple") and not params["model"]:
            params["model"] = ins.get("unet_name") or ins.get("ckpt_name") or ""
        if cls in ("LoraLoader", "LoraLoaderModelOnly"):
            nm = ins.get("lora_name")
            if nm:
                params["loras"].append({"n": nm, "s": ins.get("strength_model", 1.0)})
        for k, v in ins.items():
            if not _is_prompt_value(k, v):
                continue
            text = v.strip()
            if text in seen:
                continue
            seen.add(text)
            if is_neg:
                negs.append(text)
            else:
                label = _TEXT_LABEL.get(k) or title or k
                groups.append({"label": label, "text": text})
    return {"texts": groups, "negative": (chr(10) + chr(10)).join(negs),
            "params": params}


# ---------------- 路由 ----------------
def handle(h, path, parsed):
    q = parse_qs(parsed.query)

    if path in ("/m", "/m/"):
        fp = os.path.join(HERE, "mobile.html")
        with open(fp, "rb") as f:
            h._send(200, f.read(), "text/html; charset=utf-8", {"Cache-Control": "no-store"})
        return

    if path == "/m/list":
        try:
            n = int((q.get("n") or ["48"])[0])
        except ValueError:
            n = 48
        try:
            o = int((q.get("o") or ["0"])[0])
        except ValueError:
            o = 0
        items, total = _scan(min(max(n, 1), 200), max(o, 0))
        h._send(200, json.dumps({"items": items, "total": total},
                                ensure_ascii=False).encode("utf-8"),
                "application/json; charset=utf-8", {"Cache-Control": "no-store"})
        return

    if path == "/m/meta":
        rel = (q.get("p") or [""])[0]
        pr = prompt_from_image(rel)
        if not pr:
            body = {"ok": False}
        else:
            model, loras, steps, cfg, sampler, sched = "", [], None, None, "", ""
            for n in pr.values():
                if not isinstance(n, dict):
                    continue
                ct = n.get("class_type", "")
                ins = n.get("inputs") or {}
                if ct in ("UNETLoader", "CheckpointLoaderSimple"):
                    model = ins.get("unet_name") or ins.get("ckpt_name") or model
                if ct in ("LoraLoader", "LoraLoaderModelOnly"):
                    nm = ins.get("lora_name")
                    if nm:
                        loras.append({"n": nm, "s": ins.get("strength_model", 1.0)})
                if ct in SAMPLERS and steps is None:
                    steps = ins.get("steps")
                    cfg = ins.get("cfg")
                    sampler = ins.get("sampler_name", "")
                    sched = ins.get("scheduler", "")
            body = {"ok": True, "model": model, "loras": loras, "steps": steps,
                    "cfg": cfg, "sampler": sampler, "scheduler": sched}
        h._send(200, json.dumps(body, ensure_ascii=False).encode("utf-8"),
                "application/json; charset=utf-8", {"Cache-Control": "no-store"})
        return

    if path == "/m/delete" and h.command == "POST":
        try:
            n = int(h.headers.get("Content-Length") or 0)
            body = json.loads(h.rfile.read(n).decode("utf-8") or "{}") if n else {}
            rel = body.get("p") or ""
            src = _safe(rel)
            if not src:
                h._send(200, json.dumps({"ok": False, "msg": "文件不存在"},
                                    ensure_ascii=True).encode("utf-8"), "application/json")
                return
            os.remove(src)
            h._send(200, b'{"ok":true}', "application/json")
        except Exception as e:
            h._send(200, json.dumps({"ok": False, "msg": str(e)[:120]},
                                    ensure_ascii=False).encode("utf-8"), "application/json")
        return

    if path == "/m/presets":
        h._send(200, json.dumps({"items": list_presets()}, ensure_ascii=False).encode("utf-8"),
                "application/json; charset=utf-8", {"Cache-Control": "no-store"})
        return

    if path == "/m/translate" and h.command == "POST":
        try:
            n = int(h.headers.get("Content-Length") or 0)
            body = json.loads(h.rfile.read(n).decode("utf-8") or "{}") if n else {}
            text = (body.get("text") or "").strip()
            if not text:
                h._send(200, json.dumps({"ok": False, "msg": "内容为空"},
                                        ensure_ascii=False).encode("utf-8"),
                        "application/json; charset=utf-8")
                return
            out = _translate(text, body.get("target") or "English")
            h._send(200, json.dumps({"ok": True, "text": out},
                                    ensure_ascii=False).encode("utf-8"),
                    "application/json; charset=utf-8")
        except Exception as e:
            h._send(200, json.dumps({"ok": False, "msg": str(e)[:200]},
                                    ensure_ascii=False).encode("utf-8"),
                    "application/json; charset=utf-8")
        return

    if path == "/m/tags":
        try:
            import tags
            f = (q.get("f") or ["quality"])[0]
            kw = (q.get("q") or [""])[0]
            try:
                lim = int((q.get("n") or ["60"])[0])
            except ValueError:
                lim = 60
            cat = (q.get("cat") or [None])[0] or None
            fav = (q.get("fav") or ["0"])[0] == "1"
            items = tags.search(f, kw, min(max(lim, 1), 200), cat=cat, fav=fav)
            body = {"items": items, "total": tags.count(f)}
        except Exception as e:
            body = {"items": [], "total": 0, "msg": str(e)[:120]}
        h._send(200, json.dumps(body, ensure_ascii=False).encode("utf-8"),
                "application/json; charset=utf-8", {"Cache-Control": "no-store"})
        return

    if path == "/m/facets":
        try:
            import tags
            body = tags.facets((q.get("f") or ["quality"])[0])
        except Exception as e:
            body = {"cats": [], "favGroups": [], "msg": str(e)[:120]}
        h._send(200, json.dumps(body, ensure_ascii=False).encode("utf-8"),
                "application/json; charset=utf-8", {"Cache-Control": "no-store"})
        return

    if path == "/m/from-image" and h.command == "POST":
        try:
            n = int(h.headers.get("Content-Length") or 0)
            body = json.loads(h.rfile.read(n).decode("utf-8") or "{}") if n else {}
            rel = body.get("p") or ""
            prompt = prompt_from_image(rel)
            if not prompt:
                h._send(200, json.dumps({"ok": False, "msg": "这张图没有内嵌工作流信息"},
                                        ensure_ascii=False).encode("utf-8"),
                        "application/json; charset=utf-8")
                return
            hsh = capture_prompt(prompt)
            name = ""
            if hsh:
                try:
                    with open(os.path.join(PRESET_DIR, hsh + ".json"), encoding="utf-8") as f:
                        name = json.load(f)["meta"]["name"]
                except Exception:
                    pass
            h._send(200, json.dumps({"ok": True, "hash": hsh, "name": name},
                                    ensure_ascii=False).encode("utf-8"),
                    "application/json; charset=utf-8")
        except Exception as e:
            h._send(200, json.dumps({"ok": False, "msg": str(e)[:160]},
                                    ensure_ascii=False).encode("utf-8"),
                    "application/json; charset=utf-8")
        return

    if path == "/m/form":
        try:
            data = _form((q.get("preset") or [None])[0])
        except Exception as e:
            data = {"ok": False, "msg": str(e)[:200]}
        h._send(200, json.dumps(data, ensure_ascii=False).encode("utf-8"),
                "application/json; charset=utf-8", {"Cache-Control": "no-store"})
        return

    if path == "/m/thumb":
        rel = (q.get("p") or [""])[0]
        src = _safe(rel)
        if not src:
            h._send(404, b"gone", "text/plain")
            return
        try:
            size = int((q.get("s") or ["420"])[0])
        except ValueError:
            size = 420
        data = _thumb(rel, src, size)
        if not data:
            h._send(500, b"thumb failed", "text/plain")
            return
        h._send(200, data, "image/jpeg", {"Cache-Control": "public, max-age=604800"})
        return

    if path == "/m/img":
        rel = (q.get("p") or [""])[0]
        src = _safe(rel)
        if not src:
            h._send(404, b"gone", "text/plain")
            return
        import mimetypes
        ctype = mimetypes.guess_type(src)[0] or "application/octet-stream"
        try:
            with open(src, "rb") as f:
                h._send(200, f.read(), ctype, {"Cache-Control": "public, max-age=86400"})
        except OSError:
            h._send(500, b"read failed", "text/plain")
        return

    if path == "/m/generate" and h.command == "POST":
        try:
            n = int(h.headers.get("Content-Length") or 0)
            body = json.loads(h.rfile.read(n).decode("utf-8") or "{}") if n else {}
            pset = body.get("preset")
            if pset:
                prompt = load_preset(pset)
            else:
                _, prompt = _last_prompt()
            if not prompt:
                h._send(200, json.dumps({"ok": False, "msg": "no history",
                                         "changed": [], "field_errors": []},
                                        ensure_ascii=False).encode("utf-8"),
                        "application/json; charset=utf-8")
                return
            edits = body.get("edits") or {}
            # 记录本次提交的关键内容，便于排查"改了却没生效"
            try:
                with open(os.path.join(HERE, "generate.log"), "a", encoding="utf-8") as lf:
                    sample = {}
                    for nid, kv in list(edits.items())[:40]:
                        for k, v in (kv or {}).items():
                            if isinstance(v, str) and len(v) > 6:
                                sample["%s.%s" % (nid, k)] = v[:60]
                    _line = "%s | preset=%s | n=%d | FULL %s" % (
                        time.strftime("%H:%M:%S"), body.get("preset") or "last",
                        sum(len(v or {}) for v in edits.values()),
                        json.dumps(edits, ensure_ascii=False))
                    lf.write(_line + chr(10))
            except Exception:
                pass
            if body.get("skip_optimizers"):
                try:
                    _bypass_optimizers(prompt)
                except Exception:
                    pass
            changed = _apply_edits(prompt, edits)
            if body.get("random_seed", True):
                _randomize_seed(prompt)
            if body.get("dry"):
                _ct = (prompt.get("298", {}).get("inputs") or {}).get("character_tags", "")
                h._send(200, json.dumps({"ok": True, "dry": True, "changed": changed,
                                         "field_errors": [],
                                         "character_tags": _ct[:120]},
                                        ensure_ascii=False).encode("utf-8"),
                        "application/json; charset=utf-8")
                return
            try:
                capture_prompt(prompt)   # 面板提交也进预设库
            except Exception:
                pass
            # ComfyUI 校验失败回 400，错误明细只在响应体里 → 必须读出来才能定位到字段
            _code = 200
            try:
                resp = json.loads(_post(COMFY + "/prompt", {
                    "prompt": prompt, "client_id": "gw"}).decode() or "{}")
            except urllib.error.HTTPError as e:
                _code = e.code
                try:
                    resp = json.loads(e.read().decode("utf-8", "replace") or "{}")
                except Exception:
                    resp = {}
            field_errors = _field_errors(resp)
            if not field_errors and _code >= 400:
                _eobj = resp.get("error")
                _emsg = _eobj.get("message") if isinstance(_eobj, dict) else _eobj
                field_errors = [{"node": "", "key": "", "msg": str(_emsg or "提交失败")[:160],
                                 "type": "server"}]
            ok = (not field_errors) and (not resp.get("node_errors"))
            _out = {"ok": ok, "changed": changed, "field_errors": field_errors, "resp": resp}
            if not ok:
                _out["msg"] = field_errors[0]["msg"] if field_errors else "提交失败"
            h._send(200, json.dumps(_out, ensure_ascii=False).encode("utf-8"),
                    "application/json; charset=utf-8")
        except Exception as e:
            h._send(200, json.dumps({"ok": False, "msg": str(e)[:200],
                                     "field_errors": [{"node": "", "key": "", "type": "server",
                                                       "msg": str(e)[:160]}]},
                                    ensure_ascii=False).encode("utf-8"),
                    "application/json; charset=utf-8")
        return

    if path == "/m/interrupt" and h.command == "POST":
        try:
            _post(COMFY + "/interrupt")
            h._send(200, b'{"ok":true}', "application/json")
        except Exception as e:
            h._send(200, json.dumps({"ok": False, "msg": str(e)[:120]}).encode(), "application/json")
        return

    if path == "/m/clear" and h.command == "POST":
        try:
            _post(COMFY + "/queue", {"clear": True})
            h._send(200, b'{"ok":true}', "application/json")
        except Exception as e:
            h._send(200, json.dumps({"ok": False, "msg": str(e)[:120]}).encode(), "application/json")
        return

    h._send(404, b"not found", "text/plain")
