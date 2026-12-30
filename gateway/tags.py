# -*- coding: utf-8 -*-
"""从 comfyui-anima-tools 的数据文件里抽取标签库，供手机面板选择器使用"""
import json
import os
import json as _json
import re
import threading
import time as _time
import urllib.request as _url

import config

HERE = os.path.dirname(os.path.abspath(__file__))
BUILTIN_TAGS_FILE = os.path.join(HERE, "builtin_tags.json")
TAGPACKS_DIR = os.path.join(HERE, "tagpacks")


def _plugin_js_dir():
    return config.anima_js_dir()


def _has_anima_plugin():
    d = _plugin_js_dir()
    return bool(d and os.path.isfile(os.path.join(d, "data.js")))


def _artist_prefix():
    p = (config.artist_tag_prefix() or "auto").strip()
    if p.lower() in ("none", "off", "false", "0"):
        return ""
    if p.lower() == "auto":
        return "@" if _has_anima_plugin() else ""
    return p


def invalidate_artist_cache():
    with _LOCK:
        _INDEX.pop("artist", None)

_LOCK = threading.Lock()
_INDEX = {}

# (文件名, 变量名, 字段映射, 插入前缀)
SOURCES = {
    "artist":            ("data.js",                   "galleryData",          ("name",), "@"),
    "character":         ("character_data.js",         "characterData",        ("name", "name_zh", "tags"), ""),
    "clothing":          ("clothing_data.js",          "clothingData",         ("name", "name_zh", "tags"), ""),
    "pose":              ("pose_data.js",              "poseData",             ("name", "name_zh", "tags"), ""),
    "background":        ("background_data.js",        "backgroundData",       ("name", "name_zh", "tags"), ""),
    "qianteng":          ("qianteng_data.js",          "qiantengData",         ("name", "name_zh", "tags"), ""),
    "raven":             ("raven_data.js",             "ravenData",            ("name", "name_zh", "tags"), ""),
    "composition_style": ("composition_style_data.js", "compositionStyleData", ("name", "name_zh", "tags"), ""),
}

KIND_LABELS = [
    ("character",         "角色"),
    ("artist",            "画师"),
    ("clothing",          "服装"),
    ("pose",              "动作"),
    ("background",        "背景"),
    ("raven",             "渡鸦构图鉴"),
    ("qianteng",          "千藤衣柜"),
    ("composition_style", "构图风格"),
    ("my_tags",           "我的标签"),
    ("quality",           "画质"),
]
CORE_KINDS = {"character", "artist", "clothing", "pose", "background", "quality"}

# 插件内置分类顺序（与 anima_tag_selectors.js 对齐）
PLUGIN_CAT_ORDER = {
    "clothing": ["Dress & Gown", "Casual & Daily", "Uniform & Suit",
                 "Swimsuit & Lingerie", "Fantasy & Cosplay", "Revealing"],
    "background": ["Nature & Outdoors", "Urban & Daily",
                   "Fantasy & Sci-Fi", "Minimalist & Abstract"],
    "pose": ["Gestures & Arms", "Standing & Dynamic", "Sitting Poses",
             "Lying & Prone", "Adjusting & Dressing", "Props & Holding",
             "Duo & Interaction", "Daily & Miscellaneous"],
}

CHAR_GENDER_OPTS = [
    ("1girl", "女性 (1girl)"),
    ("1boy", "男性 (1boy)"),
]
CHAR_HAIR_OPTS = [
    ("black", "黑发"),
    ("blonde", "金发"),
    ("white", "白/银发"),
    ("brown", "棕发"),
    ("blue", "蓝/青发"),
    ("pink", "粉发"),
    ("red", "红发"),
    ("purple", "紫发"),
    ("green", "绿发"),
]
CHAR_EYE_OPTS = [
    ("blue", "蓝瞳"),
    ("red", "红瞳"),
    ("brown", "棕瞳"),
    ("green", "绿瞳"),
    ("yellow", "黄/金瞳"),
    ("purple", "紫瞳"),
    ("pink", "粉瞳"),
]

_TAG_ZH_BY_KIND = {}
_PREVIEW_BY_KIND = {}

QUALITY = [
    "masterpiece", "best quality", "highres", "ultra-detailed", "detailed eyes",
    "newest", "score_7", "score_6", "absurdres", "8k", "official art", "very aesthetic",
    "worst quality", "low quality", "blurry", "jpeg artifacts", "lowres", "bad anatomy",
    "extra digits", "missing fingers", "watermark", "text", "signature",
]


_ZH = {}


def zh_map():
    """英文名 -> 中文名（插件自带的 zh_names.json）"""
    if _ZH:
        return _ZH
    pdir = _plugin_js_dir()
    if not pdir:
        return _ZH
    path = os.path.join(pdir, "zh_names.json")
    try:
        with open(path, encoding="utf-8-sig", errors="ignore") as f:
            d = json.load(f)
        if isinstance(d, dict):
            for k, v in d.items():
                if not v:
                    continue
                kk = str(k).strip().lower()
                vv = str(v).strip()
                _ZH[kk] = vv
                # 插件用下划线，角色库用空格，两种都注册
                _ZH[kk.replace("_", " ")] = vv
    except Exception:
        pass
    return _ZH


_BUILTIN_CACHE = {"loaded": False, "data": {}}


def _load_builtin_rows(kind):
    """没装 comfyui-anima-tools 时，使用仓库内置的精简通用双语标签库"""
    if not _BUILTIN_CACHE["loaded"]:
        _BUILTIN_CACHE["loaded"] = True
        try:
            with open(BUILTIN_TAGS_FILE, encoding="utf-8") as f:
                d = json.load(f)
            if isinstance(d, dict):
                _BUILTIN_CACHE["data"] = d
        except Exception:
            _BUILTIN_CACHE["data"] = {}
    rows = _BUILTIN_CACHE["data"].get(kind)
    return list(rows) if isinstance(rows, list) else []


def _load_tagpack_rows(kind):
    """可选：读取用户放在 gateway/tagpacks/<kind>.json 或 .csv 的自定义词表"""
    out = []
    if not os.path.isdir(TAGPACKS_DIR):
        return out
    jpath = os.path.join(TAGPACKS_DIR, kind + ".json")
    if os.path.isfile(jpath):
        try:
            with open(jpath, encoding="utf-8-sig") as f:
                d = json.load(f)
            if isinstance(d, list):
                out.extend(x for x in d if isinstance(x, dict))
        except Exception:
            pass
    cpath = os.path.join(TAGPACKS_DIR, kind + ".csv")
    if os.path.isfile(cpath):
        try:
            import csv
            with open(cpath, encoding="utf-8-sig", errors="ignore") as f:
                for row in csv.reader(f):
                    if not row:
                        continue
                    en = row[0].strip()
                    if not en or en.startswith("#"):
                        continue
                    zh = row[1].strip() if len(row) > 1 else ""
                    cat = row[2].strip() if len(row) > 2 else ""
                    item = {"name": en, "name_zh": zh, "tags": en}
                    if cat:
                        item["categories"] = [cat]
                    out.append(item)
        except Exception:
            pass
    return out


def _parse(fname, varname):
    pdir = _plugin_js_dir()
    if not pdir:
        return []
    path = os.path.join(pdir, fname)
    if not os.path.isfile(path):
        return []
    try:
        with open(path, encoding="utf-8-sig", errors="ignore") as f:
            s = f.read()
        pos = s.find(varname)
        if pos < 0:
            return []
        i = s.find("=", pos)
        a, b = s.find("[", i), s.rfind("]")
        if i < 0 or a < 0 or b <= a:
            return []
        return json.loads(s[a:b + 1])
    except Exception:
        return []


def _split_csv(text):
    return [p.strip() for p in str(text or "").replace("，", ",").split(",") if p.strip()]


def _build(kind):
    spec = SOURCES.get(kind)
    if not spec:
        return []
    fname, varname, fields, prefix = spec
    if kind == "artist":
        prefix = _artist_prefix()
    rows = _parse(fname, varname)
    if not rows:
        # 没装 comfyui-anima-tools 时：优先加载用户自定义 tagpacks，再用内置精简词库兜底
        rows = _load_tagpack_rows(kind) + _load_builtin_rows(kind)
    out = []
    zh_pairs = {}
    previews = {}
    for r in rows:
        if not isinstance(r, dict):
            continue
        tags = (r.get("tags") or "").strip().strip(",")
        tags_zh = (r.get("tags_zh") or "").strip()
        name = (r.get("name") or "").strip()
        name_zh = (r.get("name_zh") or "").strip()
        if tags and tags_zh:
            en_list = _split_csv(tags)
            zh_list = _split_csv(tags_zh)
            for idx, en_t in enumerate(en_list):
                if idx < len(zh_list):
                    ek = en_t.lower().replace("_", " ")
                    if ek not in zh_pairs:
                        zh_pairs[ek] = zh_list[idx]
        if kind == "artist":
            if not name:
                continue
            insert = prefix + name.lstrip("@") if prefix else name
            zh2 = name_zh or zh_map().get(name.lower(), "")
            disp = name + ("（%s）" % zh2 if zh2 else "")
            key = (name + " " + zh2).lower()
        elif kind == "character":
            cp = (r.get("copyright") or "").strip()
            if not name:
                continue
            zh = zh_map().get(name.lower(), "")
            insert = name
            main = name + ("（%s）" % zh if zh else "")
            disp = main + (" · " + cp if cp else "")
            key = " ".join([zh, name, cp, zh_map().get(cp.lower(), "")]).lower()
        else:
            insert = tags if tags else name
            if not insert:
                continue
            zh3 = name_zh or zh_map().get(name.lower(), "")
            base = name or (tags.split(",")[0].strip() if tags else "")
            if zh3 and zh3 != base:
                disp = (zh3 + "（" + base + "）")[:44] if base and base != insert else zh3[:44]
            else:
                disp = (base or insert)[:44]
            key = (" ".join([name, zh3, tags, tags_zh])).lower()
        cats = r.get("categories") or []
        if isinstance(cats, str):
            cats = [cats]
        cats = [str(c).strip() for c in cats if str(c).strip()]
        traits = r.get("traits") or []
        if isinstance(traits, str):
            traits = [traits]
        traits = [str(tr).strip() for tr in traits if str(tr).strip()]
        try:
            pop = int(r.get("post_count") or 0)
        except (TypeError, ValueError):
            pop = 0
        pv = (r.get("preview") or "").strip()
        if pv and insert.lower() not in previews:
            previews[insert.lower()] = pv
        ent = {"t": insert, "d": disp, "k": key, "c": cats, "tr": traits, "p": pop,
               "cp": (r.get("copyright") or "").strip(),
               "e": ((name or "") + " " + (tags or "")).lower().strip()}
        if kind == "character":
            ent["gd"] = (r.get("gender") or "").strip().lower()
            ent["hr"] = (r.get("hair") or "").strip().lower()
            ent["ey"] = (r.get("eye") or "").strip().lower()
        if pv:
            ent["pv"] = pv
        out.append(ent)
    _TAG_ZH_BY_KIND[kind] = zh_pairs
    _PREVIEW_BY_KIND[kind] = previews
    return out


MY_TAGS_URL = os.environ.get("ANIMA_MY_TAGS_URL", config.COMFY_URL + "/anima-tools/my-tags")
_MY_TAGS = {"t": 0.0, "d": {}, "miss_until": 0.0}
_MY_TAGS_LOCK = threading.Lock()


def _load_my_tags_raw():
    """读取插件的「我的标签」库（15 秒缓存；无插件时静默退避 120 秒）"""
    with _MY_TAGS_LOCK:
        now = _time.time()
        if now < _MY_TAGS["miss_until"]:
            return _MY_TAGS["d"] or {}
        if now - _MY_TAGS["t"] > 15:
            try:
                with _url.urlopen(MY_TAGS_URL, timeout=3) as r:
                    _MY_TAGS["d"] = _json.loads(r.read().decode("utf-8", "replace") or "{}")
                _MY_TAGS["t"] = now
            except Exception:
                _MY_TAGS["miss_until"] = now + 120.0
        return _MY_TAGS["d"] or {}


def _build_my_tags():
    d = _load_my_tags_raw()
    items = d.get("items") or []
    if not isinstance(items, list):
        return []
    out = []
    previews = {}
    for it in items:
        if not isinstance(it, dict):
            continue
        tags_str = (it.get("tags") or "").strip().strip(",")
        name = (it.get("name") or "").strip()
        insert = tags_str or name
        if not insert:
            continue
        path = [str(p).strip() for p in (it.get("path") or []) if str(p).strip()]
        cats = []
        if path:
            cats.append(path[0])
            if len(path) >= 2:
                cats.append(path[0] + " / " + path[1])
        else:
            cats.append("未分类")
        cover = (it.get("cover") or "").strip()
        if cover and insert.lower() not in previews:
            previews[insert.lower()] = "my_tags_cover:" + cover
        out.append({
            "t": insert,
            "d": (name or insert)[:44],
            "k": (" ".join([name, tags_str] + path)).lower(),
            "c": cats,
            "tr": [],
            "p": 0,
            "cp": "",
            "e": (name + " " + tags_str).lower().strip(),
            "pv": ("my_tags_cover:" + cover) if cover else "",
        })
    _PREVIEW_BY_KIND["my_tags"] = previews
    return out


def preview_url(kind, tag):
    """查询插件数据里自带的预览图地址（优先于 Danbooru）"""
    if kind == "my_tags":
        if "my_tags" not in _PREVIEW_BY_KIND:
            _build_my_tags()
    elif kind in SOURCES and kind not in _INDEX:
        load(kind)
    mp = _PREVIEW_BY_KIND.get(kind) or {}
    return mp.get((tag or "").strip().lower(), "")


def load(kind):
    if kind == "quality":
        return [{"t": q, "d": q, "k": q.lower(), "c": [], "tr": []} for q in QUALITY]
    if kind == "my_tags":
        return _build_my_tags()
    with _LOCK:
        if kind not in _INDEX:
            _INDEX[kind] = _build(kind)
        return _INDEX[kind]


# ---------------- Danbooru 元数据（tag_meta.json，由 build_tag_meta.py 采集） ----------------
# 文件不存在 / 解析失败 / 内容为空时整段静默降级：_META_READY 为 False，
# search() 完全走原来那套逻辑，行为与没有这个文件时一致。
META_FILE = os.path.join(HERE, "tag_meta.json")
# quality 是人工排好的极性顺序（正向在前、负向在后），不按热度重排、也不滤弃用；
# artist / character 没采元数据。
META_KINDS = ("clothing", "pose", "background")

_META = {"loaded": False, "mtime": None, "tags": {}, "aliases": {}, "built_at": 0,
         "rec": {}, "browse": {}, "applied": set()}
_META_LOCK = threading.Lock()
_META_APPLY_LOCK = threading.Lock()
_WEIGHT_RE = re.compile(r":\s*-?\d+(?:\.\d+)?\s*$")
_WS_RE = re.compile(r"[\s_]+")


def _meta_load():
    """懒加载 tag_meta.json（mtime 变了就重读）；任何异常都降级成空表"""
    try:
        mtime = os.path.getmtime(META_FILE)
    except Exception:
        mtime = None
    if _META["loaded"] and mtime == _META["mtime"]:
        return _META
    with _META_LOCK:
        try:
            mtime = os.path.getmtime(META_FILE)
        except Exception:
            mtime = None
        if _META["loaded"] and mtime == _META["mtime"]:
            return _META
        tags_map, aliases, built = {}, {}, 0
        if mtime is not None:
            try:
                with open(META_FILE, encoding="utf-8") as f:
                    d = json.load(f)
                if isinstance(d, dict):
                    tm = d.get("tags")
                    if isinstance(tm, dict):
                        for k, v in tm.items():
                            if isinstance(v, dict):
                                tags_map[str(k).strip().lower()] = v
                    am = d.get("aliases")
                    if isinstance(am, dict):
                        for k, v in am.items():
                            if v:
                                aliases[str(k).strip().lower()] = str(v).strip().lower()
                    built = d.get("built_at") or 0
            except Exception:
                tags_map, aliases = {}, {}          # 损坏 -> 当成没有
        _META.update({"loaded": True, "mtime": mtime, "tags": tags_map,
                      "aliases": aliases, "built_at": built,
                      "rec": {}, "browse": {}, "applied": set()})
    return _META


def _norm_key(name):
    """标签 -> Danbooru 下划线名（与 build_tag_meta.norm_tag 保持一致）"""
    s = (name or "").strip()
    if not s:
        return ""
    s = s.replace("\\(", "(").replace("\\)", ")").replace("\\", "")
    s = _WEIGHT_RE.sub("", s).strip()
    for _ in range(2):
        if s.startswith("(") and s.count("(") > s.count(")"):
            s = s[1:].strip()
        elif s.endswith(")") and s.count(")") > s.count("("):
            s = s[:-1].strip()
    return _WS_RE.sub("_", s.lower()).strip("_")


def primary_tag(kind, text):
    """一条记录的主标签（下划线名）：quality 是整条，其余取逗号串的第一段

    服装/动作/背景库里的 t 常是一整串标签，Danbooru 元数据只按第一个标签建。
    """
    t = (text or "").strip()
    if not t:
        return ""
    if kind != "quality":
        for seg in t.split(","):
            if seg.strip():
                t = seg
                break
    return _norm_key(t)


def _meta_one(key):
    """按规范名查一条元数据；跟一次别名（旧名 -> 现名）"""
    if not key:
        return None
    info = _META["tags"].get(key)
    if info is not None:
        return info
    bare = key.strip("()_")
    if bare and bare != key:
        info = _META["tags"].get(bare)
        if info is not None:
            return info
        key = bare
    new = _META["aliases"].get(key)
    if new:
        return _META["tags"].get(new) or _META["tags"].get(new.strip("()_"))
    return None


def tag_meta(name):
    """查单个标签的 Danbooru 元数据 -> {"count","category","deprecated"}

    没有元数据（或 tag_meta.json 缺失）时返回 None。空格/下划线两种写法都认，
    别名会自动跟到现名。
    """
    if not _meta_load()["tags"] and not _META["aliases"]:
        return None
    return _meta_one(_norm_key(name))


def _kind_map(kind):
    """每条记录的 (热度, 是否弃用)，按 id(记录) 缓存（记录常驻 _INDEX，id 稳定）"""
    cm = _META["rec"].get(kind)
    if cm is not None:
        return cm
    _meta_load()
    cm = {}
    if kind in META_KINDS and (_META["tags"] or _META["aliases"]):
        for x in load(kind):
            info = _meta_one(primary_tag(kind, x.get("t") or ""))
            if info is None:
                cm[id(x)] = (-1, False)             # -1 = 没有元数据
                continue
            try:
                c = int(info.get("count") or 0)
            except (TypeError, ValueError):
                c = 0
            cm[id(x)] = (c, bool(info.get("deprecated")))
    _META["rec"][kind] = cm
    return cm


def _meta_ready(kind):
    """这类标签要不要按热度重排：类在名单里 且 至少有记录查到了元数据"""
    if kind not in META_KINDS:
        return False
    return any(c >= 0 for c, _ in _kind_map(kind).values())


def _browse_order(kind):
    """浏览排序：有元数据的按 post_count 降序，没有的保持原顺序排后面，弃用的剔除"""
    out = _META["browse"].get(kind)
    if out is not None:
        return out
    data = load(kind)
    if _meta_ready(kind):
        heat = _kind_map(kind)
        out = [x for x in sorted(data, key=lambda x: (
            (0, -heat[id(x)][0]) if heat.get(id(x), (-1, False))[0] >= 0 else (1, 0)))
               if not heat.get(id(x), (-1, False))[1]]
    else:
        out = list(data)
    # 多样性：同一首标签最多连出 2 条，完全重复的记录只留一条
    try:
        seen_t = set()
        head_count = {}
        diverse = []
        rest = []
        for x in out:
            key = (x.get("t") or "").strip().lower()
            if key and key in seen_t:
                continue
            if key:
                seen_t.add(key)
            first = key.split(",")[0].strip() if key else ""
            if head_count.get(first, 0) < 2:
                head_count[first] = head_count.get(first, 0) + 1
                diverse.append(x)
            else:
                rest.append(x)
        out = diverse + rest
    except Exception:
        pass
    _META["browse"][kind] = out
    return out


def _replace_first_seg(text, new_seg):
    """把逗号串里的第一个非空段换成新名字，保留前后的空格和逗号"""
    start = 0
    for seg in text.split(","):
        if seg.strip():
            lead = len(seg) - len(seg.lstrip())
            core = seg.strip()
            return text[:start + lead] + new_seg + text[start + lead + len(core):]
        start += len(seg) + 1
    return text


def _apply_aliases(kind):
    """主标签命中别名的记录：把 t 里的旧名换成现名（保留原 d 中文名）

    每类只跑一次；改的是 _INDEX 里常驻的那份记录，所以对 count/categories 也一致。
    """
    if kind in _META["applied"]:
        return
    with _META_APPLY_LOCK:                  # 多个 HTTP 线程同时进来也只跑一次
        if kind in _META["applied"]:
            return
        _META["applied"].add(kind)
        aliases = _META["aliases"]
        if not aliases or kind not in META_KINDS:
            return
        for x in load(kind):
            t = x.get("t") or ""
            if not t:
                continue
            new = aliases.get(primary_tag(kind, t))
            if new:
                x["t"] = _replace_first_seg(t, new.replace("_", " "))


FAV_URL = os.environ.get("ANIMA_FAV_URL", config.COMFY_URL + "/anima-tools/favorites")

_FAV = {"t": 0.0, "d": {}, "miss_until": 0.0}
_FAV_LOCK = threading.Lock()


def favorites(kind):
    """读取插件的收藏夹（30 秒缓存；无插件时静默退避 120 秒）

    分组可能挂在每个类别下面，也可能在顶层共用；一条收藏可同时属于多个分组（groupIds），
    这里保留全部 groupIds 并补齐默认分组，与插件端完全对齐。
    """
    with _FAV_LOCK:
        now = _time.time()
        if now >= _FAV["miss_until"] and now - _FAV["t"] > 30:
            try:
                with _url.urlopen(FAV_URL, timeout=3) as r:
                    _FAV["d"] = _json.loads(r.read().decode() or "{}")
                _FAV["t"] = now
            except Exception:
                _FAV["miss_until"] = now + 120.0
        d = _FAV["d"] or {}
        v = d.get(kind)
        if not v:
            # 插件有的版本用复数键（artists / characters）
            for alt in (kind + "s", kind.rstrip("s")):
                if alt and alt != kind and isinstance(d.get(alt), dict):
                    v = d.get(alt)
                    break
        v = v if isinstance(v, dict) else {}
    gmap = {}
    for src in (v.get("groups"), d.get("groups")):
        if not isinstance(src, list):
            continue
        for g in src:
            if not isinstance(g, dict):
                continue
            gid = g.get("id")
            if gid is None:
                continue
            k = str(gid)
            if k not in gmap:
                nm = g.get("name") or k
                if k == "default" and nm == "Default Favorites":
                    nm = "默认收藏"
                gmap[k] = nm
    items = v.get("items")
    if not isinstance(items, list):
        items = []
    out = []
    for it in items:
        if not isinstance(it, dict):
            continue
        content = (it.get("customContent") or "").strip()
        if not content:
            content = (it.get("name") or "").strip()
        if not content:
            continue
        raw_gids = it.get("groupIds")
        if isinstance(raw_gids, list) and raw_gids:
            gks = [str(gid) for gid in raw_gids if gid is not None and str(gid)]
        else:
            gks = ["default"]
        if not gks:
            gks = ["default"]
        for gk in gks:
            if gk not in gmap:
                gmap[gk] = "默认收藏" if gk == "default" else ("分组 " + gk[:6])
        first_gk = gks[0]
        out.append({"t": content,
                    "d": (it.get("nickname") or it.get("name") or content)[:44],
                    "g": gmap.get(first_gk, ""),
                    "gk": first_gk,
                    "gks": gks})
    return {"groups": [{"id": k, "name": nm} for k, nm in gmap.items()],
            "items": out}


def _cat_en(c):
    m = re.search(r"\(([^)]+)\)\s*$", str(c or "").strip())
    return m.group(1).strip() if m else str(c or "").strip()


def _cat_zh(c):
    s = re.sub(r"\s*\([^)]*\)\s*$", "", str(c or "").strip()).strip()
    return s or str(c or "").strip()


def _match_cat(item_cats, wanted):
    if not wanted:
        return True
    w_low = str(wanted).strip().lower()
    w_en = _cat_en(wanted).lower()
    for c in (item_cats or []):
        cs = str(c).strip()
        if cs.lower() == w_low or _cat_en(cs).lower() == w_en or _cat_zh(cs).lower() == w_low:
            return True
    return False


def _ordered_categories(kind, data):
    from collections import Counter
    cnt = Counter()
    seen = []
    by_en = {}
    for x in data:
        for c in x.get("c") or []:
            if c not in cnt:
                seen.append(c)
            cnt[c] += 1
            en = _cat_en(c)
            if en not in by_en:
                by_en[en] = c
    ordered = []
    added = set()
    for en in PLUGIN_CAT_ORDER.get(kind, []):
        full = by_en.get(en)
        if full and full not in added:
            ordered.append((full, cnt[full]))
            added.add(full)
    for c in seen:
        if c not in added:
            ordered.append((c, cnt[c]))
            added.add(c)
    return ordered


def categories(kind):
    data = load(kind)
    if kind == "character":
        from collections import Counter
        cnt = Counter(x.get("cp", "").lower() for x in data if x.get("cp"))
        return [c for c, _ in cnt.most_common(30) if c]
    if kind == "my_tags":
        return [opt["value"] for opt in _my_tags_cat_options(data)]
    return [c for c, _ in _ordered_categories(kind, data)]


def _my_tags_cat_options(data):
    from collections import Counter
    d = _load_my_tags_raw()
    cnt = Counter()
    for x in data:
        for c in x.get("c") or []:
            cnt[c] += 1
    opts = []
    seen = set()
    for cg in (d.get("categories") or []):
        if not isinstance(cg, dict):
            continue
        name = str(cg.get("name") or "").strip()
        if name and name not in seen:
            seen.add(name)
            opts.append({"value": name, "label": name, "count": cnt.get(name, 0)})
        for ch in (cg.get("children") or []):
            ch_s = str(ch or "").strip()
            if name and ch_s:
                full = name + " / " + ch_s
                if full not in seen:
                    seen.add(full)
                    opts.append({"value": full, "label": full, "count": cnt.get(full, 0)})
    for c, n in cnt.items():
        if c not in seen:
            seen.add(c)
            opts.append({"value": c, "label": c, "count": n})
    return opts


def facet_groups(kind):
    """返回结构化筛选组（与 comfyui-anima-tools 插件分类/特征/属性完全对齐）"""
    from collections import Counter
    data = load(kind)
    if not data:
        return []
    if kind == "character":
        groups = []
        cp_cnt = Counter(x.get("cp", "").lower() for x in data if x.get("cp"))
        zm = zh_map()
        series_opts = []
        for c, n in cp_cnt.most_common(30):
            if not c:
                continue
            zh = zm.get(c, "")
            lbl = (zh + " · " + c) if zh and zh.lower() != c else c
            series_opts.append({"value": c, "label": lbl, "count": n})
        if series_opts:
            groups.append({"id": "series", "label": "热门作品", "options": series_opts})

        gd_cnt = Counter(x.get("gd", "") for x in data if x.get("gd"))
        gd_opts = [{"value": k, "label": lbl, "count": gd_cnt[k]}
                   for k, lbl in CHAR_GENDER_OPTS if gd_cnt.get(k, 0) > 0]
        if gd_opts:
            groups.append({"id": "gender", "label": "性别", "options": gd_opts})

        hr_cnt = Counter(x.get("hr", "") for x in data if x.get("hr"))
        hr_opts = [{"value": k, "label": lbl, "count": hr_cnt[k]}
                   for k, lbl in CHAR_HAIR_OPTS if hr_cnt.get(k, 0) > 0]
        if hr_opts:
            groups.append({"id": "hair", "label": "发色", "options": hr_opts})

        ey_cnt = Counter(x.get("ey", "") for x in data if x.get("ey"))
        ey_opts = [{"value": k, "label": lbl, "count": ey_cnt[k]}
                   for k, lbl in CHAR_EYE_OPTS if ey_cnt.get(k, 0) > 0]
        if ey_opts:
            groups.append({"id": "eye", "label": "瞳色", "options": ey_opts})
        return groups

    if kind == "my_tags":
        opts = _my_tags_cat_options(data)
        return [{"id": "cat", "label": "分类", "options": opts}] if opts else []

    groups = []
    cat_list = _ordered_categories(kind, data)
    if cat_list:
        groups.append({
            "id": "cat",
            "label": "分类",
            "options": [{"value": c, "label": _cat_zh(c), "count": n} for c, n in cat_list],
        })
    tr_cnt = Counter()
    for x in data:
        for tr in x.get("tr") or []:
            tr_cnt[tr] += 1
    if tr_cnt:
        tz = _TAG_ZH_BY_KIND.get(kind) or {}
        zm = zh_map()
        tr_opts = []
        for tr, n in tr_cnt.most_common(40):
            lk = tr.lower().replace("_", " ")
            zh = tz.get(lk) or zm.get(lk) or ""
            lbl = zh if zh else tr
            tr_opts.append({"value": tr, "label": lbl, "count": n})
        groups.append({
            "id": "trait",
            "label": "细分" if kind in ("raven", "qianteng", "composition_style") else "特征",
            "options": tr_opts,
        })
    return groups


def available_kinds():
    """返回可用的标签库列表（只列出有数据的库，避免未装插件时出现空白分类）"""
    out = []
    for kid, label in KIND_LABELS:
        try:
            n = len(load(kid))
        except Exception:
            n = 0
        if n > 0:
            out.append({"id": kid, "name": label, "count": n})
    return out


_ZH_RE = __import__("re").compile(r"^(.+?)（(.+?)）(.*)$")


def _zh_first(text):
    """把"英文（中文）"改成"中文（英文）"，让中文名排在前面"""
    if not text:
        return text
    m = _ZH_RE.match(text)
    if not m:
        return text
    en, zh, rest = m.group(1), m.group(2), m.group(3)
    return zh + "（" + en + "）" + rest


def search_page(kind, q="", limit=60, offset=0, cat=None, fav=False, g=None,
                trait=None, gender=None, hair=None, eye=None, series=None):
    """分页搜索标签，返回 (items, total)"""
    off = max(int(offset or 0), 0)
    lim = max(int(limit or 60), 1)
    # 收藏优先判断，不能被"无关键词直接返回"挡掉
    if fav:
        items = favorites(kind)["items"]
        if g:
            gs = str(g)
            items = [x for x in items if gs in (x.get("gks") or [str(x.get("gk") or "")])]
        if q:
            ql0 = q.lower().strip()
            items = [x for x in items if ql0 in (x["d"] + " " + x["t"]).lower()]
        total = len(items)
        return items[off:off + lim], total

    data = load(kind)
    # tag_meta.json 存在时：别名纠正 + 按 Danbooru post_count 排热度；否则完全走老逻辑
    enhanced = _meta_ready(kind)
    if enhanced:
        _apply_aliases(kind)

    has_filter = bool(cat or trait or gender or hair or eye or series)
    if not q and not has_filter:
        full = _browse_order(kind) if enhanced else data
        total = len(full)
        out = full[off:off + lim]
        if kind == "character":
            return [{**x, "d": _zh_first(x.get("d"))} for x in out], total
        return out, total

    if kind == "character":
        sr = series or cat
        if sr:
            sr_l = sr.lower()
            data = [x for x in data if (x.get("cp") or "").lower() == sr_l]
        if gender:
            gl = gender.lower()
            data = [x for x in data if (x.get("gd") or "") == gl]
        if hair:
            hl = hair.lower()
            data = [x for x in data if (x.get("hr") or "") == hl]
        if eye:
            el = eye.lower()
            data = [x for x in data if (x.get("ey") or "") == el]
    else:
        if cat:
            data = [x for x in data if _match_cat(x.get("c"), cat)]
        if trait:
            tl = trait.lower()
            data = [x for x in data if any(t.lower() == tl for t in (x.get("tr") or []))]

    ql = q.lower().strip()
    hits = [x for x in data if (not ql) or ql in x["k"]]
    if enhanced and not ql:
        # 纯浏览（带筛选）：弃用的不展示；显式搜索时仍可命中
        heat = _kind_map(kind)
        hits = [x for x in hits if not heat.get(id(x), (-1, False))[1]]

    def rank(x):
        if not ql:
            return 0
        e = x.get("e", "")
        if e.startswith(ql) or any(w.startswith(ql) for w in e.replace(",", " ").split()):
            return 0
        if ql in e:
            return 1
        return 2

    if enhanced:
        heat = _kind_map(kind)

        def key(x):
            c = heat.get(id(x), (-1, False))[0]
            hot = (0, -c) if c >= 0 else (1, 0)      # 有元数据的在前，同分按 post_count 降
            return (rank(x),) + hot + (-int(x.get("p") or 0), len(x.get("e", "")))
    else:
        def key(x):
            return (rank(x), -int(x.get("p") or 0), len(x.get("e", "")))

    hits.sort(key=key)
    total = len(hits)
    page = hits[off:off + lim]
    if kind == "character":
        return [{**x, "d": _zh_first(x.get("d"))} for x in page], total
    return page, total


def search(kind, q="", limit=60, cat=None, fav=False, g=None,
           trait=None, gender=None, hair=None, eye=None, series=None):
    items, _ = search_page(kind, q=q, limit=limit, offset=0, cat=cat, fav=fav, g=g,
                           trait=trait, gender=gender, hair=hair, eye=eye, series=series)
    return items


def count(kind):
    return len(load(kind))


def facets(kind):
    """返回某类别的筛选项：分类 + 结构化筛选组 + 收藏分组 + 可用标签库"""
    out = {"cats": [], "favGroups": [], "groups": [], "kinds": []}
    try:
        out["cats"] = categories(kind)
    except Exception:
        pass
    try:
        out["groups"] = facet_groups(kind)
    except Exception:
        pass
    try:
        out["kinds"] = available_kinds()
    except Exception:
        pass
    if kind in ("artist", "character", "clothing", "background", "pose",
                "qianteng", "raven", "composition_style", "lora"):
        try:
            out["favGroups"] = favorites(kind)["groups"]
        except Exception:
            pass
    return out


# ---------------- 角色官方标签库（来自 anima-tools 插件） ----------------
_OFFICIAL = {"data": None, "path": None}
_OFFICIAL_LOCK = threading.Lock()


def _official_data():
    """懒加载；文件更新后自动重新读取（按 mtime 判断）"""
    import os as _os
    import json as _json
    pdir = _plugin_js_dir()
    cands = [os.path.join(pdir, "character_official_data.json")] if pdir else []
    with _OFFICIAL_LOCK:
        for p in cands:
            try:
                if not _os.path.isfile(p):
                    continue
                mtime = _os.path.getmtime(p)
                if _OFFICIAL["data"] is not None and _OFFICIAL.get("mtime") == mtime:
                    return _OFFICIAL["data"]
                with open(p, encoding="utf-8") as f:
                    _OFFICIAL["data"] = _json.load(f)
                _OFFICIAL["path"] = p
                _OFFICIAL["mtime"] = mtime
                return _OFFICIAL["data"]
            except Exception:
                continue
        if _OFFICIAL["data"] is None:
            _OFFICIAL["data"] = {}
        return _OFFICIAL["data"]


def official_tags(name, copyright=""):
    """查角色的官方外观标签（含 1girl 之类）"""
    d = _official_data()
    if not d:
        return []
    key = "%s||%s" % (name or "", copyright or "")
    item = d.get(key)
    if not item:
        # 退一步：只按名字匹配
        for k, v in d.items():
            if k.split("||")[0] == name:
                item = v
                break
    if not item:
        return []
    tags_list = item.get("tags") or []
    trig = item.get("trigger") or ""
    out = []
    if trig:
        out.append(trig)
    out.extend(tags_list)
    # 去重保序
    seen, res = set(), []
    for t in out:
        t = (t or "").strip()
        if t and t not in seen:
            seen.add(t)
            res.append(t)
    return res


# ---------------- 角色默认服装（用户自己绑定） ----------------
CHAR_OUTFIT_FILE = __import__("os").path.join(
    __import__("os").path.dirname(__import__("os").path.abspath(__file__)),
    "character_outfits.json")
_OUTFIT_LOCK = threading.Lock()


def _load_outfits():
    import json as _json
    try:
        with open(CHAR_OUTFIT_FILE, encoding="utf-8") as f:
            return _json.load(f)
    except Exception:
        return {}


def outfit_for(name, copyright=""):
    with _OUTFIT_LOCK:
        d = _load_outfits()
        return d.get("%s||%s" % (name or "", copyright or ""), "")


def set_outfit(name, copyright, tags_text):
    import json as _json
    with _OUTFIT_LOCK:
        d = _load_outfits()
        key = "%s||%s" % (name or "", copyright or "")
        if (tags_text or "").strip():
            d[key] = tags_text.strip()
        else:
            d.pop(key, None)
        with open(CHAR_OUTFIT_FILE, "w", encoding="utf-8") as f:
            _json.dump(d, f, ensure_ascii=False, indent=1)
        return d.get(key, "")
