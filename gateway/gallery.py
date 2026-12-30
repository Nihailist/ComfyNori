# -*- coding: utf-8 -*-
"""D 站画廊服务端逻辑（纯函数，不含 HTTP 路由）

三件事：
  search_posts()       搜 Danbooru /posts.json，把结果精简成画廊卡片
  map_to_fields()      把一张卡片拆成本 App 的 7 个提示词字段
  suggest_classifier() 给出 classify(tag) -> "clothing" / "pose" / "background" / None

几条约定的由来：
  * UA 用 ComfyNori/1.0，改成浏览器 UA 会被 Cloudflare 403；
  * 认证信息只在 danbooru_auth.json 里，源码不硬编码密钥；
  * 认证后约 10 次/秒，模块级 0.12 秒最小间隔（跨线程也生效）；
  * 任何异常都吞掉：网络失败返回 []，数据畸形返回默认字段，绝不抛给调用方。

标签形态：Danbooru 的 tag_string_* 是「空格分隔、标签内部用下划线」，
所以 search_posts() 原样保留（否则 hatsune_miku 会被拆成两个词、边界丢失），
真正把下划线换成空格是在 map_to_fields() 出字段时做的。
艺术家是例外，App 的 @artist 形式必须留着下划线。
"""

import hashlib
import json
import os
import threading
import time
import urllib.error
import urllib.parse
import urllib.request

import config

__all__ = ["search_posts", "map_to_fields", "suggest_classifier"]

HERE = os.path.dirname(os.path.abspath(__file__))
AUTH_FILE = os.path.join(HERE, "danbooru_auth.json")

API = "https://danbooru.donmai.us/posts.json"
UA = "ComfyNori/1.0"  # 别伪装浏览器，Cloudflare 会 403
ONLY = ("tag_string_character,tag_string_copyright,tag_string_artist,"
        "tag_string_general,rating,score,fav_count,preview_file_url,"
        "sample_url,file_url,image_width,image_height,id")

MIN_INTERVAL = 0.12  # 认证后约 10 次/秒，留一点余量
TIMEOUT = 20.0
MAX_LIMIT = 200
CACHE_TTL = 120.0  # 同一查询 2 分钟内直接吃缓存，省配额

QUALITY_PROMPT = ("score_7, newest, masterpiece, best quality, highres, "
                  "detail eyes, ultra detailed")
FALLBACK_EXTRA = "fullbody"
MAX_TAGS = 12

RATING_ALIAS = {
    "g": "general", "s": "sensitive", "q": "questionable", "e": "explicit",
    "general": "general", "sensitive": "sensitive",
    "questionable": "questionable", "explicit": "explicit",
}


# ---------------------------------------------------------------- 认证 / 限速

_AUTH = {"mtime": None, "qs": ""}
_AUTH_LOCK = threading.Lock()


def _auth_query():
    """读 danbooru_auth.json，返回 '&login=..&api_key=..'（没有配置就返回空串）"""
    try:
        mtime = os.path.getmtime(AUTH_FILE)
    except OSError:
        return ""
    with _AUTH_LOCK:
        if _AUTH["mtime"] == mtime:
            return _AUTH["qs"]
        qs = ""
        try:
            with open(AUTH_FILE, encoding="utf-8") as f:
                data = json.load(f) or {}
            login = str(data.get("login") or "").strip()
            key = str(data.get("api_key") or "").strip()
            if login and key:
                qs = "&login=%s&api_key=%s" % (
                    urllib.parse.quote(login, safe=""),
                    urllib.parse.quote(key, safe=""))
        except Exception:
            qs = ""
        _AUTH["mtime"], _AUTH["qs"] = mtime, qs
        return qs


_THROTTLE_LOCK = threading.Lock()
_LAST_CALL = [0.0]


def _throttle():
    """模块级最小间隔：串行化所有请求，0.12 秒一次"""
    with _THROTTLE_LOCK:
        gap = MIN_INTERVAL - (time.time() - _LAST_CALL[0])
        if gap > 0:
            time.sleep(gap)
        _LAST_CALL[0] = time.time()


_CACHE = {}
_CACHE_LOCK = threading.Lock()


def _cache_get(key):
    with _CACHE_LOCK:
        row = _CACHE.get(key)
        if not row:
            return None
        if time.time() - row[0] > CACHE_TTL:
            _CACHE.pop(key, None)
            return None
        return row[1], [dict(x) for x in row[2]]  # 复制一份，别让调用方改坏缓存


def _cache_put(key, raw_count, items):
    with _CACHE_LOCK:
        if len(_CACHE) > 64:
            _CACHE.clear()
        _CACHE[key] = (time.time(), raw_count, [dict(x) for x in items])


# ---------------------------------------------------------------- 小工具


def _int(v, default=0):
    try:
        return int(v)
    except (TypeError, ValueError):
        return default


def _text(v):
    return "" if v is None else str(v)


def _raw_tokens(s):
    """Danbooru 风格 tag 串 -> 标签列表（空格/逗号分隔，标签内下划线保留）"""
    if not s:
        return []
    if isinstance(s, (list, tuple, set)):
        s = " ".join(_text(x) for x in s)
    return [t for t in _text(s).replace(",", " ").split() if t]


def _key(tag):
    """比较用的规范化键：小写、下划线转空格"""
    return " ".join(_text(tag).replace("_", " ").lower().split())


def _human(tag):
    """下划线 -> 空格（App 里给肉眼看的提示词）"""
    return " ".join(_text(tag).replace("_", " ").split())


def _artist_tokens(s):
    """艺术家标签：@tag 形式要保留下划线；'名字 (社团)' 这种带空格的再拼回去"""
    out, buf = [], ""
    for tok in _raw_tokens(s):
        # 括号没闭合、或下一个词是 '(xxx)'，说明是同一个标签，先并回去
        if buf and (buf.count("(") > buf.count(")") or tok[:1] in "([{"):
            buf = (buf + " " + tok).strip()
            continue
        if buf:
            out.append(buf)
        buf = tok
    if buf:
        out.append(buf)
    return [t.replace(" ", "_") for t in out]


def _join(tags, limit=MAX_TAGS):
    """去重 + 截断 + 逗号空格连接"""
    out = []
    for t in tags:
        t = (t or "").strip()
        if t and t not in out:
            out.append(t)
    return ", ".join(out[:max(0, limit)])


def _limit_fields(tags):
    out = []
    for t in tags:
        t = _human(t)
        if t and t not in out:
            out.append(t)
    return out


# ---------------------------------------------------------------- 分类规则

CLOTHING_WORDS = {
    "shirt", "skirt", "dress", "uniform", "coat", "glove", "sock", "boot",
    "hat", "ribbon", "necktie", "apron", "armor", "kimono", "hakama",
    "leotard", "swimsuit",
}
POSE_WORDS = {
    "standing", "sitting", "lying", "kneeling", "running", "jumping", "arm",
    "leg", "hand", "looking", "pose", "turning", "leaning",
}
BACKGROUND_WORDS = {
    "sky", "room", "city", "forest", "beach", "street", "indoors", "outdoors",
    "night", "day", "sunset", "cloud", "water", "table", "bed", "window",
    "shrine",
}


def _hit(words, table):
    """单词级命中（带单复数兜底：arms/arm、gloves/glove）"""
    for w in words:
        if w in table:
            return True
        if w.endswith("s") and w[:-1] in table:
            return True
        if (w + "s") in table:
            return True
    return False


def _fallback_classify(tag):
    """内置简易关键词规则：服装 -> 动作 -> 背景，命中不了返回 None"""
    words = [w for w in _text(tag).replace("_", " ").replace(",", " ").lower().split() if w]
    if not words:
        return None
    if _hit(words, CLOTHING_WORDS):
        return "clothing"
    if _hit(words, POSE_WORDS):
        return "pose"
    if _hit(words, BACKGROUND_WORDS):
        return "background"
    return None


_KINDS = {"clothing", "pose", "background"}
_KIND_ALIAS = {
    "clothing": "clothing", "clothes": "clothing", "cloth": "clothing",
    "wear": "clothing", "outfit": "clothing", "服装": "clothing",
    "pose": "pose", "action": "pose", "poses": "pose", "动作": "pose",
    "background": "background", "backgrounds": "background", "bg": "background",
    "scene": "background", "背景": "background",
}


def _kind(v):
    """把回调的返回值收敛成三选一或 None"""
    if not isinstance(v, str):
        return None
    k = v.strip().lower()
    k = _KIND_ALIAS.get(k, k)
    return k if k in _KINDS else None


_TAG_INDEX = {"tried": False, "map": {}}
_TAG_LOCK = threading.Lock()


def _row_names(row):
    """一行标签库的“名字”：'Miko & White Kimono（Miko&白色和服）' -> ['Miko', 'White Kimono']

    标签库的 t 字段是整个提示词打包（几十个标签混在一起，含头发/眼睛等外观词），
    直接拿它建索引会把 'long hair' 判成服装；所以只用行名，噪音小得多。
    """
    d = _text(row.get("d"))
    cut = d.find("（")
    if cut < 0:
        cut = d.find("(")
    if cut > 0:
        d = d[:cut]
    out = []
    for part in d.replace("/", "&").replace("·", "&").split("&"):
        part = part.strip()
        if part:
            out.append(part)
    return out


def _library_index():
    """从 tags.py 的标签库抽出 {规范化标签: clothing/pose/background}

    只读导入 tags，不碰它的文件；导入失败或标签库文件缺失都只是空表。
    """
    with _TAG_LOCK:
        if _TAG_INDEX["tried"]:
            return _TAG_INDEX["map"]
        _TAG_INDEX["tried"] = True
        try:
            import tags  # 同目录模块，仅读取
            for kind in ("clothing", "pose", "background"):
                try:
                    rows = tags.load(kind) or []
                except Exception:
                    rows = []
                for row in rows:
                    if not isinstance(row, dict):
                        continue
                    for name in _row_names(row):
                        key = _key(name)
                        if key and key not in _TAG_INDEX["map"]:
                            _TAG_INDEX["map"][key] = kind
        except Exception:
            pass
        return _TAG_INDEX["map"]


def suggest_classifier():
    """返回 classify(tag) -> "clothing"/"pose"/"background"/None

    优先用 tags.py 标签库的实名（精确匹配），没命中就退回内置关键词规则。
    反过来不行：标签库的行是「打包提示词」，命中面很宽，会把 long_hair 判成服装。
    """
    index = _library_index()

    def classify(tag):
        try:
            hit = index.get(_key(tag))
        except Exception:
            hit = None
        return hit or _fallback_classify(tag)

    return classify


# ---------------------------------------------------------------- 搜索


def _build_query(query, rating, safe_only):
    """拼 tags= 用的查询串（逗号分隔的短语自动把内部空格转下划线）"""
    raw_q = _text(query).strip()
    toks = []
    if "," in raw_q or "，" in raw_q:
        for seg in raw_q.replace("，", ",").split(","):
            s = "_".join(seg.strip().lstrip("@").split())
            if s:
                toks.append(s)
    else:
        for seg in raw_q.split():
            s = seg.strip().lstrip("@")
            if s:
                toks.append(s)
    if safe_only:
        # 安全模式统一锁死 general：调用方自己写的正向 rating: 先摘掉
        toks = [t for t in toks if not t.lower().startswith("rating:")]
        eff = "general"
    else:
        raw = _text(rating).strip().lower()
        eff = RATING_ALIAS.get(raw, raw)
    if eff and eff not in ("all", "*", "any") and not any(t.lower().startswith("rating:") for t in toks):
        toks.append("rating:" + eff.replace(" ", ""))
    return " ".join(toks)


def _fetch(url, timeout=TIMEOUT, err_out=None):
    """GET 一个 JSON；429/5xx 重试一次，把具体失败原因写入 err_out 供调用方区分"""
    for attempt in (0, 1):
        try:
            _throttle()
            req = urllib.request.Request(
                url, headers={"User-Agent": UA, "Accept": "application/json"})
            with config.urlopen_remote(req, timeout=timeout) as resp:
                return json.loads(resp.read().decode("utf-8", "replace") or "[]")
        except urllib.error.HTTPError as exc:
            code = getattr(exc, "code", 0) or 0
            detail = ""
            try:
                body = exc.read().decode("utf-8", "replace")
                j = json.loads(body) if body.strip().startswith("{") else {}
                detail = str(j.get("message") or j.get("error") or body[:160]).strip()
            except Exception:
                detail = str(exc)[:120]
            if attempt == 0 and code in (429, 500, 502, 503, 504):
                time.sleep(0.6)
                continue
            if isinstance(err_out, dict):
                err_out["status"] = code
                err_out["detail"] = detail
                if code == 422 and ("more than" in detail.lower() or "tag" in detail.lower()):
                    err_out["tag_limit"] = True
                    err_out["error"] = "标签数量超过 Danbooru 账号限制"
                elif code == 429:
                    err_out["error"] = "Danbooru 请求过于频繁，请稍后重试"
                elif code == 403:
                    err_out["error"] = "Danbooru 拒绝访问（HTTP 403），可检查账号配置"
                else:
                    err_out["error"] = "Danbooru 返回错误（HTTP %d）" % code
            return None
        except Exception as exc:  # noqa: BLE001
            if isinstance(err_out, dict):
                low = str(exc).lower()
                err_out["status"] = 0
                err_out["detail"] = str(exc)[:120]
                if "timed out" in low or "timeout" in low:
                    err_out["error"] = "连接 Danbooru 超时，请稍后重试"
                else:
                    err_out["error"] = "无法连接 Danbooru，请检查网关网络"
            return None
    return None


def _card(row):
    """一条 /posts.json 记录 -> 画廊卡片"""
    if not isinstance(row, dict):
        return None
    pid = _int(row.get("id"))
    if pid <= 0:
        return None
    thumb = _text(row.get("preview_file_url")).strip()
    sample = _text(row.get("sample_url")).strip()
    if not thumb and not sample:
        return None  # 审核中/被隐藏的图，卡片没东西可显示
    rating = _text(row.get("rating")).strip().lower()
    return {
        "id": pid,
        "rating": rating[:1] or "g",
        "score": _int(row.get("score")),
        "fav": _int(row.get("fav_count")),
        "w": _int(row.get("image_width")),
        "h": _int(row.get("image_height")),
        "thumb": thumb,
        "sample": sample,
        # 大图源：优先 sample（约 800px），再退原图，最后才是 180px 预览
        "big": sample or _text(row.get("file_url")).strip() or thumb,
        "full": _text(row.get("file_url")).strip() or sample or thumb,
        # 以下保持 Danbooru 原样（空格分隔、内部下划线），下划线在出字段时才转空格
        "character": _text(row.get("tag_string_character") or "").strip(),
        "copyright": _text(row.get("tag_string_copyright") or "").strip(),
        "artist": _text(row.get("tag_string_artist") or "").strip(),
        "general": _text(row.get("tag_string_general") or "").strip(),
    }


# Danbooru 的 order:score / favcount 会 500（站点限制），
# 所以"热门"用 score 下限过滤 + 本地按分排序
ORDER_MAP = {
    "new": "id_desc",       # 最新
    "hot": None,            # 热门：score:>=N + 本地排序
    "score": None,          # 兼容旧参数，等同 hot
    "random": None,         # 随机：按随机页码取
}

_HOT_FLOOR = {}
_HOT_FLOOR_LOCK = threading.Lock()
_HOT_FLOOR_TTL = 600.0


def _hot_floor_get(fkey):
    with _HOT_FLOOR_LOCK:
        row = _HOT_FLOOR.get(fkey)
        if not row:
            return None
        if time.time() - row[0] > _HOT_FLOOR_TTL:
            _HOT_FLOOR.pop(fkey, None)
            return None
        return row[1]


def _hot_floor_put(fkey, floor):
    with _HOT_FLOOR_LOCK:
        if len(_HOT_FLOOR) > 64:
            _HOT_FLOOR.clear()
        _HOT_FLOOR[fkey] = (time.time(), floor)


def _fetch_with_tag_fallback(q, eff_pg, n, safe_only=False, meta=None):
    """执行 /posts.json 请求；遇到 Danbooru 422 标签数超限时自动精简重试并记录提示"""
    err = {}
    url = "%s?limit=%d&page=%d&only=%s&tags=%s%s" % (
        API, n, eff_pg, ONLY,
        urllib.parse.quote(q, safe=""), _auth_query())
    data = _fetch(url, err_out=err)
    if isinstance(data, list):
        return data, False

    # 非 422 标签限制错误：原样透传错误原因
    if not err.get("tag_limit"):
        if isinstance(meta, dict) and err.get("error"):
            meta["error"] = err["error"]
            meta["status"] = err.get("status", 0)
        return None, False

    # Danbooru 普通/未登录账号单次最多 2 个标签：依次剥离 metatag 与多余标签后重试
    toks = [t for t in q.split() if t]
    user_toks = [t for t in toks if not t.lower().startswith(("order:", "score:", "rating:", "id:"))]
    rating_toks = [t for t in toks if t.lower().startswith("rating:")]
    cursor_toks = [t for t in toks if t.lower().startswith("id:")]

    plans = []
    # 计划 1：去掉 order:/score:，保留用户标签 + rating/cursor（若总数 <= 2）
    p1 = user_toks + rating_toks + cursor_toks
    if p1 and p1 != toks:
        plans.append((p1, False, "已自动省去排序/分数条件以适配标签上限"))
    # 计划 2：去掉 rating: 改客户端本地过滤，把 2 个额度都留给用户标签
    if user_toks:
        p2 = user_toks[:2]
        notice2 = ("Danbooru 账号限 2 个标签，已保留前 2 个：" + " ".join(p2)
                   if len(user_toks) > 2 else "已改用本地分级过滤以适配 2 标签上限")
        if p2 != p1 and p2 != toks:
            plans.append((p2, safe_only, notice2))
        if len(user_toks) > 1:
            p3 = user_toks[:1]
            plans.append((p3, safe_only, "已精简为单个主标签：" + p3[0]))

    for cand_toks, local_safe, notice in plans:
        cand_q = " ".join(cand_toks)
        cand_pg = 1 if any(t.startswith("id:") for t in cand_toks) else eff_pg
        err2 = {}
        url2 = "%s?limit=%d&page=%d&only=%s&tags=%s%s" % (
            API, n, cand_pg, ONLY,
            urllib.parse.quote(cand_q, safe=""), _auth_query())
        data2 = _fetch(url2, err_out=err2)
        if isinstance(data2, list):
            if isinstance(meta, dict):
                meta["notice"] = notice
                meta["effective_query"] = " ".join(
                    t for t in cand_toks if not t.lower().startswith(("order:", "score:", "rating:", "id:"))
                )
            return data2, local_safe
        if not err2.get("tag_limit") and err2.get("error"):
            if isinstance(meta, dict):
                meta["error"] = err2["error"]
            return None, False

    if isinstance(meta, dict) and err.get("error"):
        meta["error"] = err["error"]
    return None, False


SAFEBOORU_API = "https://safebooru.org/index.php?page=dapi&s=post&q=index&json=1"


def _safebooru_card(row):
    if not isinstance(row, dict):
        return None
    pid = _int(row.get("id"))
    if pid <= 0:
        return None
    directory = _text(row.get("directory")).strip()
    image = _text(row.get("image")).strip()
    sample_url = _text(row.get("sample_url")).strip()
    preview_url = _text(row.get("preview_url")).strip()
    file_url = _text(row.get("file_url")).strip()
    if not file_url and directory and image:
        file_url = "https://safebooru.org/images/%s/%s" % (directory, image)
    if not sample_url and row.get("sample") and directory and image:
        stem = os.path.splitext(image)[0]
        sample_url = "https://safebooru.org/samples/%s/sample_%s.jpg" % (directory, stem)
    if not preview_url and directory and image:
        stem = os.path.splitext(image)[0]
        preview_url = "https://safebooru.org/thumbnails/%s/thumbnail_%s.jpg" % (directory, stem)
    thumb = preview_url or sample_url or file_url
    if not thumb:
        return None
    tags_str = _text(row.get("tags")).strip()
    return {
        "id": pid,
        "rating": "g",
        "score": _int(row.get("score")),
        "fav": 0,
        "w": _int(row.get("width")),
        "h": _int(row.get("height")),
        "thumb": thumb,
        "sample": sample_url or file_url or thumb,
        "big": sample_url or file_url or thumb,
        "full": file_url or sample_url or thumb,
        "character": "",
        "copyright": "",
        "artist": "",
        "general": tags_str,
    }


def _search_safebooru(query="", page=1, limit=20, order="new", meta=None):
    n = max(1, min(_int(limit, 20), 60))
    pg = max(1, _int(page, 1))
    pid = pg - 1
    q_clean = _build_query(query, "general", False)
    toks = [t for t in q_clean.split() if not t.lower().startswith("rating:")]
    if str(order or "").lower() in ("hot", "score") and not any(t.startswith("sort:") for t in toks):
        toks.append("sort:score:desc")
    q_sb = " ".join(toks)
    ck = hashlib.md5(("sb|%s|%d|%d" % (q_sb, pid, n)).encode("utf-8", "replace")).hexdigest()
    cached = _cache_get(ck)
    if cached is not None:
        raw_count, items = cached
        if isinstance(meta, dict):
            meta["raw"] = raw_count
        return items
    url = "%s&limit=%d&pid=%d&tags=%s" % (SAFEBOORU_API, n, pid, urllib.parse.quote(q_sb, safe=""))
    err = {}
    data = _fetch(url, err_out=err)
    if not isinstance(data, list):
        if isinstance(meta, dict):
            msg = err.get("error") or "连接 Safebooru 失败"
            meta["error"] = msg.replace("Danbooru", "Safebooru")
        return []
    out = []
    for row in data:
        c = _safebooru_card(row)
        if c:
            out.append(c)
    if isinstance(meta, dict):
        meta["raw"] = len(data)
    _cache_put(ck, len(data), out)
    return out


def search_posts(query="", page=1, limit=20, rating="general", safe_only=True,
                 order="new", min_score=0, before_id=0, meta=None, source=None):
    """搜灵感图站（支持 danbooru / safebooru / off），返回精简后的画廊卡片列表"""
    eff_source = (source or config.inspire_source() or "off").strip().lower()
    if eff_source == "off":
        if isinstance(meta, dict):
            meta["disabled"] = True
        return []
    if eff_source == "safebooru":
        return _search_safebooru(query=query, page=page, limit=limit, order=order, meta=meta)
    try:
        n = max(1, min(_int(limit, 20), MAX_LIMIT))
        pg = max(1, _int(page, 1))
        q_base = _build_query(query, rating, safe_only)
        _key = str(order or "new").lower()
        _ord = ORDER_MAP.get(_key, "id_desc")
        _floor = _int(min_score, 0)
        has_kw = bool(str(query or "").strip())
        fkey = (q_base, str(rating or "").lower())

        if _key in ("hot", "score") and _floor <= 0:
            if has_kw:
                if pg == 1 and _int(before_id, 0) <= 0:
                    floors_to_try = (300, 50, 0)
                else:
                    remembered = _hot_floor_get(fkey)
                    floors_to_try = (remembered if remembered is not None else 300,)
            else:
                floors_to_try = (300,)
        else:
            floors_to_try = (_floor,)

        for idx, cur_floor in enumerate(floors_to_try):
            q = q_base
            eff_pg = pg
            if _ord:
                q = (q + " order:" + _ord).strip()
            if cur_floor > 0:
                q = (q + " score:>=%d" % cur_floor).strip()
            # 游标分页：取 id 小于上一页最后一条的（可按 id 无限往下翻）
            if _int(before_id, 0) > 0:
                q = (q + " id:<%d" % _int(before_id, 0)).strip()
                eff_pg = 1          # 有游标时页码必须归 1，否则偏移叠加会跳页

            key = hashlib.md5(
                ("%s|%d|%d" % (q, eff_pg, n)).encode("utf-8", "replace")).hexdigest()
            cached = _cache_get(key)
            if cached is not None:
                raw_count, cached_items = cached
                if cached_items or idx == len(floors_to_try) - 1:
                    if isinstance(meta, dict):
                        meta["raw"] = raw_count
                    if cached_items and _key in ("hot", "score") and _floor <= 0 and has_kw and pg == 1:
                        _hot_floor_put(fkey, cur_floor)
                    return cached_items
                continue

            step_meta = {}
            data, local_safe = _fetch_with_tag_fallback(
                q, eff_pg, n, safe_only=safe_only, meta=step_meta)
            raw_count = len(data) if isinstance(data, list) else 0
            if isinstance(data, list) and isinstance(meta, dict):
                meta["raw"] = raw_count      # 原始行数（过滤前），用于判断还有没有下一页
                if step_meta.get("notice"):
                    meta["notice"] = step_meta["notice"]
                if step_meta.get("effective_query"):
                    meta["effective_query"] = step_meta["effective_query"]
            if (not data or not isinstance(data, list)) and eff_pg > 1 and not step_meta.get("error"):
                # D 站偶发返回空页（限流/抖动），重试一次
                import time as _t
                _t.sleep(0.8)
                data, local_safe = _fetch_with_tag_fallback(
                    q, eff_pg, n, safe_only=safe_only, meta=step_meta)
                if isinstance(data, list):
                    raw_count = len(data)
                    if isinstance(meta, dict):
                        meta["raw"] = raw_count
            if not isinstance(data, list):
                if idx < len(floors_to_try) - 1 and not step_meta.get("error"):
                    continue
                if isinstance(meta, dict) and step_meta.get("error"):
                    meta["error"] = step_meta["error"]
                return []

            out = []
            for row in data:
                card = _card(row)
                if not card:
                    continue
                if local_safe and card.get("rating") != "g":
                    continue
                out.append(card)
                if len(out) >= n:
                    break
            if not out and idx < len(floors_to_try) - 1:
                continue
            if _key in ("hot", "score"):
                out.sort(key=lambda x: (x.get("score") or 0), reverse=True)
            if out:                      # 空结果不缓存，避免把偶发故障固定下来
                _cache_put(key, raw_count, out)
                if _key in ("hot", "score") and _floor <= 0 and has_kw and pg == 1:
                    _hot_floor_put(fkey, cur_floor)
            return out
        return []
    except Exception as exc:
        if isinstance(meta, dict):
            meta["error"] = "搜索异常: %s" % str(exc)[:80]
        return []


# ---------------------------------------------------------------- 映射


def _empty_fields():
    return {
        "quality_prompt": QUALITY_PROMPT,
        "artist_tags": "",
        "character_tags": "",
        "clothing_tags": "",
        "pose_tags": "",
        "background_tags": "",
        "extra_prompt": "",
    }


def map_to_fields(post, classify=None):
    """一条画廊卡片 -> App 的 7 个提示词字段（畸形输入也返回完整字典）"""
    out = _empty_fields()
    try:
        if not isinstance(post, dict):
            post = {}

        # 艺术家：@tag，保留下划线
        out["artist_tags"] = _join(
            ["@" + t for t in _artist_tokens(post.get("artist"))])

        # 角色 + 作品：空格分隔，逗号连接
        chars = (_raw_tokens(post.get("character"))
                 + _raw_tokens(post.get("copyright")))
        out["character_tags"] = _join(_limit_fields(chars))

        # 通用标签：按回调/规则归类
        buckets = {"clothing": [], "pose": [], "background": []}
        extra = []
        for tok in _raw_tokens(post.get("general")):
            if callable(classify):
                try:
                    kind = _kind(classify(tok))
                except Exception:
                    kind = None
            else:
                kind = _fallback_classify(tok)
            if kind:
                buckets[kind].append(tok)
            else:
                extra.append(tok)

        out["clothing_tags"] = _join(_limit_fields(buckets["clothing"]))
        out["pose_tags"] = _join(_limit_fields(buckets["pose"]))
        out["background_tags"] = _join(_limit_fields(buckets["background"]))
        out["extra_prompt"] = _join(_limit_fields(extra)) or FALLBACK_EXTRA
    except Exception:
        return _empty_fields() | {"extra_prompt": FALLBACK_EXTRA}
    return out
