# -*- coding: utf-8 -*-
"""网关统一配置与 ComfyUI 路径自发现（纯标准库，零外部依赖）

加载优先级：系统环境变量 > gateway/.env > 自动探测 > 安全默认值
"""
import json
import os
import socket
import time
import urllib.request
from urllib.parse import urlparse

HERE = os.path.dirname(os.path.abspath(__file__))
ENV_FILE = os.path.join(HERE, ".env")
APP_SETTINGS_FILE = os.path.join(HERE, "app_settings.json")
DANBOORU_AUTH_FILE = os.path.join(HERE, "danbooru_auth.json")


def _load_dotenv(path=ENV_FILE):
    """轻量读取 .env 文件，不覆盖已存在的系统环境变量"""
    if not os.path.isfile(path):
        return
    try:
        with open(path, encoding="utf-8-sig") as f:
            for raw in f:
                line = raw.strip()
                if not line or line.startswith("#") or "=" not in line:
                    continue
                k, v = line.split("=", 1)
                k = k.strip()
                if k.startswith("export "):
                    k = k[7:].strip()
                v = v.strip()
                if len(v) >= 2 and v[0] == v[-1] and v[0] in ("'", '"'):
                    v = v[1:-1]
                if k and k not in os.environ:
                    os.environ[k] = v
    except Exception:
        pass


_load_dotenv()


def _parse_comfy_endpoint():
    raw_url = (os.environ.get("COMFY_URL") or "").strip().rstrip("/")
    env_host = (os.environ.get("COMFY_HOST") or "").strip()
    env_port = (os.environ.get("COMFY_PORT") or "").strip()

    if raw_url:
        if "://" not in raw_url:
            raw_url = "http://" + raw_url
        p = urlparse(raw_url)
        host = p.hostname or env_host or "127.0.0.1"
        port = p.port or (443 if p.scheme == "https" else 80)
        url = "%s://%s:%d" % (p.scheme or "http", host, port)
        return url, host, port

    host = env_host or "127.0.0.1"
    try:
        port = int(env_port) if env_port else 8188
    except ValueError:
        port = 8188
    return "http://%s:%d" % (host, port), host, port


_BOOT_SETTINGS = {}
try:
    with open(APP_SETTINGS_FILE, encoding="utf-8") as _f:
        _d = json.load(_f)
        if isinstance(_d, dict):
            _BOOT_SETTINGS = _d
except Exception:
    _BOOT_SETTINGS = {}

COMFY_URL, COMFY_HOST, COMFY_PORT = _parse_comfy_endpoint()
GW_HOST = (os.environ.get("GW_HOST") or str(_BOOT_SETTINGS.get("gw_host") or "") or "0.0.0.0").strip() or "0.0.0.0"
try:
    GW_PORT = int(os.environ.get("GW_PORT") or _BOOT_SETTINGS.get("gw_port") or "8090")
except ValueError:
    GW_PORT = 8090
GW_PASSWORD = os.environ.get("GW_PASSWORD") or str(_BOOT_SETTINGS.get("gw_password") or "")

# 画师标签前缀：auto（检测到 Anima 插件/工作流用 @，否则空）| @ | artist: | none
ARTIST_TAG_PREFIX = (os.environ.get("ARTIST_TAG_PREFIX") or "auto").strip()

_PROBE_CACHE = {"ts": 0.0, "root": "", "output": "", "user": ""}


def _probe_comfy_dirs(ttl=30.0):
    """通过 ComfyUI /system_stats 的启动参数探测根目录 / 输出目录 / 用户目录"""
    now = time.time()
    if _PROBE_CACHE["ts"] > 0 and (now - _PROBE_CACHE["ts"]) < ttl:
        return _PROBE_CACHE

    root = ""
    out_dir = ""
    user_dir = ""

    env_dir = (os.environ.get("COMFY_DIR") or "").strip()
    if env_dir and os.path.isdir(env_dir):
        root = os.path.abspath(env_dir)

    try:
        req = urllib.request.Request(COMFY_URL + "/system_stats")
        with urllib.request.urlopen(req, timeout=3) as r:
            st = json.loads(r.read().decode("utf-8", "replace"))
        sys_info = st.get("system") or {}
        argv = sys_info.get("argv") or []
        for idx, tok in enumerate(argv):
            if not isinstance(tok, str):
                continue
            if tok in ("--output-directory", "-o") and idx + 1 < len(argv):
                out_dir = argv[idx + 1]
            elif tok.startswith("--output-directory="):
                out_dir = tok.split("=", 1)[1]
            elif tok == "--user-directory" and idx + 1 < len(argv):
                user_dir = argv[idx + 1]
            elif tok.startswith("--user-directory="):
                user_dir = tok.split("=", 1)[1]
            elif tok == "--base-directory" and idx + 1 < len(argv):
                if not root:
                    root = argv[idx + 1]
            elif tok.startswith("--base-directory="):
                if not root:
                    root = tok.split("=", 1)[1]
        if not root and argv and isinstance(argv[0], str):
            p0 = os.path.abspath(argv[0])
            if os.path.isfile(p0):
                root = os.path.dirname(p0)
            elif os.path.isdir(p0):
                root = p0
    except Exception:
        pass

    _PROBE_CACHE.update(ts=now, root=root, output=out_dir, user=user_dir)
    return _PROBE_CACHE


def comfy_root_dir():
    env_dir = (os.environ.get("COMFY_DIR") or "").strip()
    if env_dir and os.path.isdir(env_dir):
        return os.path.abspath(env_dir)
    return _probe_comfy_dirs().get("root") or ""


def comfy_output_dir():
    cands = []
    env_out = (os.environ.get("COMFY_OUTPUT_DIR") or "").strip()
    if env_out:
        cands.append(env_out)
    p = _probe_comfy_dirs()
    if p.get("output"):
        cands.append(p["output"])
    if p.get("root"):
        cands.append(os.path.join(p["root"], "output"))
    env_u = (os.environ.get("COMFY_USERDATA") or "").strip()
    if env_u:
        # <root>/user/default/workflows -> <root>/output
        cands.append(os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(env_u))), "output"))
    for c in cands:
        if c and os.path.isdir(c):
            return os.path.abspath(c)
    return env_out or (os.path.join(p["root"], "output") if p.get("root") else "")


def comfy_workflows_dir():
    cands = []
    for k in ("COMFY_WORKFLOWS_DIR", "COMFY_USERDATA"):
        v = (os.environ.get(k) or "").strip()
        if v:
            cands.append(v)
    p = _probe_comfy_dirs()
    if p.get("user"):
        cands.append(os.path.join(p["user"], "default", "workflows"))
        cands.append(os.path.join(p["user"], "workflows"))
    if p.get("root"):
        cands.append(os.path.join(p["root"], "user", "default", "workflows"))
    out_d = comfy_output_dir()
    if out_d and os.path.isdir(out_d):
        cands.append(os.path.join(os.path.dirname(os.path.abspath(out_d)),
                                  "user", "default", "workflows"))
    for c in cands:
        if c and os.path.isdir(c):
            return os.path.abspath(c)
    return ""


def anima_js_dir():
    env_a = (os.environ.get("ANIMA_JS_DIR") or "").strip()
    if env_a and os.path.isdir(env_a):
        return os.path.abspath(env_a)
    root = comfy_root_dir()
    if root:
        cand = os.path.join(root, "custom_nodes", "comfyui-anima-tools", "js")
        if os.path.isdir(cand):
            return cand
    return ""


def pa_config_path():
    env_p = (os.environ.get("PA_CONFIG") or "").strip()
    if env_p and os.path.isfile(env_p):
        return os.path.abspath(env_p)
    p = _probe_comfy_dirs()
    cands = []
    if p.get("user"):
        cands.append(os.path.join(p["user"], "default", "prompt-assistant", "config", "config.json"))
    if p.get("root"):
        cands.append(os.path.join(p["root"], "user", "default", "prompt-assistant", "config", "config.json"))
    for c in cands:
        if c and os.path.isfile(c):
            return os.path.abspath(c)
    return ""


def get_lan_ip():
    """探测本机优先局域网 IPv4（仅用于向用户展示手机连接地址，不发网络包）"""
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            s.connect(("10.255.255.255", 1))
            ip = s.getsockname()[0]
            if ip and not ip.startswith("127."):
                return ip
        finally:
            s.close()
    except Exception:
        pass
    try:
        ip = socket.gethostbyname(socket.gethostname())
        if ip and not ip.startswith("127."):
            return ip
    except Exception:
        pass
    return "127.0.0.1"


def build_connect_uri(token, host=None, port=None):
    """生成可供 Android App 连接页一键粘贴拆分的局域网连接码"""
    h = host or (get_lan_ip() if GW_HOST in ("0.0.0.0", "::", "") else GW_HOST)
    p = port or GW_PORT
    return "comfy://http://%s:%d#%s" % (h, int(p), token)


def public_url():
    """可选外部隧道 / 反向代理公网地址（例如 https://example.com:59644）"""
    st = load_app_settings()
    u = str(st.get("public_url") if "public_url" in st else (os.environ.get("GW_PUBLIC_URL") or "")).strip().rstrip("/")
    if u and "://" not in u:
        u = "https://" + u
    return u


def build_public_connect_uri(token):
    u = public_url()
    if not u:
        return ""
    return "comfy://%s#%s" % (u, token)


def lan_no_auth():
    """是否允许纯局域网直连（不经过反代）免填 API Token，默认关闭"""
    st = load_app_settings()
    if "lan_no_auth" in st:
        return bool(st["lan_no_auth"])
    env_v = (os.environ.get("GW_LAN_NO_AUTH") or "").strip().lower()
    return env_v in ("1", "true", "yes", "on")


def is_direct_lan_request(handler):
    """判断请求是否来自纯局域网/本机直连（绝不放行任何带反代转发头的流量）"""
    try:
        hdrs = handler.headers
        for hk in ("X-Forwarded-For", "X-Real-IP", "Forwarded", "CF-Connecting-IP"):
            if hdrs.get(hk):
                return False
        ip = (handler.client_address[0] or "").strip()
        if ip.startswith("::ffff:"):
            ip = ip[7:]
        if ip in ("127.0.0.1", "::1"):
            return True
        import ipaddress
        addr = ipaddress.ip_address(ip)
        return bool(addr.is_private or addr.is_loopback or addr.is_link_local)
    except Exception:
        return False


# ---------------- 运行时可调设置（App 设置页读写，gateway/app_settings.json） ----------------

def load_app_settings():
    try:
        with open(APP_SETTINGS_FILE, encoding="utf-8") as f:
            d = json.load(f)
        if isinstance(d, dict):
            return d
    except Exception:
        pass
    return {}


def save_app_settings(patch):
    cur = load_app_settings()
    for k, v in (patch or {}).items():
        if v is None:
            cur.pop(k, None)
        else:
            cur[k] = v
    with open(APP_SETTINGS_FILE, "w", encoding="utf-8") as f:
        json.dump(cur, f, ensure_ascii=False, indent=2)
    return cur


def _has_danbooru_auth_file():
    try:
        with open(DANBOORU_AUTH_FILE, encoding="utf-8") as f:
            d = json.load(f) or {}
        return bool(str(d.get("login") or "").strip() and str(d.get("api_key") or "").strip())
    except Exception:
        return False


def inspire_source():
    """返回灵感画廊当前图源：off | safebooru | danbooru

    新部署默认 off（不发外网请求，由用户在 App 设置页自主选择开启）；
    老用户若已配置过 danbooru_auth.json 且尚未改过 app_settings.json，则无缝延续 danbooru。
    """
    st = load_app_settings()
    src = str(st.get("inspire_source") or "").strip().lower()
    if src in ("off", "safebooru", "danbooru"):
        return src
    env_src = (os.environ.get("INSPIRE_SOURCE") or "").strip().lower()
    if env_src in ("off", "safebooru", "danbooru"):
        return env_src
    if _has_danbooru_auth_file():
        return "danbooru"
    return "off"


def http_proxy():
    """可选外网代理（例如 http://127.0.0.1:7897），供灵感画廊与外网预览图使用"""
    st = load_app_settings()
    if "http_proxy" in st:
        return str(st.get("http_proxy") or "").strip()
    return (os.environ.get("GW_HTTP_PROXY") or os.environ.get("HTTP_PROXY") or "").strip()


def artist_tag_prefix():
    """画师标签插入前缀：auto | @ | artist: | none"""
    st = load_app_settings()
    if "artist_prefix" in st and st.get("artist_prefix") is not None:
        return str(st.get("artist_prefix")).strip() or "auto"
    return ARTIST_TAG_PREFIX or "auto"


def urlopen_remote(req, timeout=20):
    """带可选 HTTP/HTTPS 代理的外网请求封装"""
    px = http_proxy()
    if px:
        if "://" not in px:
            px = "http://" + px
        opener = urllib.request.build_opener(
            urllib.request.ProxyHandler({"http": px, "https": px})
        )
        return opener.open(req, timeout=timeout)
    return urllib.request.urlopen(req, timeout=timeout)
