# -*- coding: utf-8 -*-
"""ComfyNori-Gateway: ComfyUI 自定义节点入口

随 ComfyUI 自动在独立子进程中托管 ComfyNori 网关（不污染 ComfyUI 的 sys.path），
并在 ComfyUI 网页顶栏挂载「📱 手机连接」按钮，支持扫码直连与隧道/反代可视化配置。
"""
import atexit
import importlib.util
import json
import os
import socket
import subprocess
import sys
import threading
import time

NODE_CLASS_MAPPINGS = {}
NODE_DISPLAY_NAME_MAPPINGS = {}
WEB_DIRECTORY = "./web"

__all__ = ["NODE_CLASS_MAPPINGS", "NODE_DISPLAY_NAME_MAPPINGS", "WEB_DIRECTORY"]

PLUGIN_DIR = os.path.dirname(os.path.abspath(__file__))
GW_DIR = os.path.join(PLUGIN_DIR, "gateway")
SETTINGS_FILE = os.path.join(GW_DIR, "app_settings.json")
TOKEN_FILE = os.path.join(GW_DIR, ".api_token")
LOG_FILE = os.path.join(GW_DIR, "gateway.log")

_LOCK = threading.Lock()
_PROC = None
_LOG_FH = None
_MODE = "stopped"   # running | external | stopped | error
_LAST_ERR = ""
_QR_MOD = None


def _load_qr_module():
    global _QR_MOD
    if _QR_MOD is not None:
        return _QR_MOD
    path = os.path.join(GW_DIR, "qr_svg.py")
    if not os.path.isfile(path):
        return None
    spec = importlib.util.spec_from_file_location("_comfy_phone_gw_qr_svg", path)
    if not spec or not spec.loader:
        return None
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    _QR_MOD = mod
    return mod


def _load_settings():
    try:
        with open(SETTINGS_FILE, encoding="utf-8") as f:
            d = json.load(f)
        if isinstance(d, dict):
            return d
    except Exception:
        pass
    return {}


def _save_settings(patch):
    cur = _load_settings()
    for k, v in (patch or {}).items():
        if v is None:
            cur.pop(k, None)
        else:
            cur[k] = v
    os.makedirs(GW_DIR, exist_ok=True)
    with open(SETTINGS_FILE, "w", encoding="utf-8") as f:
        json.dump(cur, f, ensure_ascii=False, indent=2)
    return cur


def _get_token():
    os.makedirs(GW_DIR, exist_ok=True)
    if os.path.isfile(TOKEN_FILE):
        try:
            with open(TOKEN_FILE, encoding="utf-8") as f:
                t = f.read().strip()
            if t:
                return t
        except Exception:
            pass
    t = os.urandom(24).hex()
    with open(TOKEN_FILE, "w", encoding="utf-8") as f:
        f.write(t)
    return t


def _reset_token():
    t = os.urandom(24).hex()
    os.makedirs(GW_DIR, exist_ok=True)
    with open(TOKEN_FILE, "w", encoding="utf-8") as f:
        f.write(t)
    return t


def _get_lan_ip():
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
    return "127.0.0.1"


def _port_open(host, port):
    probe_host = "127.0.0.1" if host in ("0.0.0.0", "::", "") else host
    try:
        with socket.create_connection((probe_host, int(port)), timeout=0.6):
            return True
    except Exception:
        return False


def _detect_comfy_env():
    """读取 ComfyUI 当前真实端口与路径，自动注入网关子进程，零手工配置"""
    env = os.environ.copy()
    comfy_port = 8188
    try:
        from comfy.cli_args import args as comfy_args
        if getattr(comfy_args, "port", None):
            comfy_port = int(comfy_args.port)
    except Exception:
        pass
    env.setdefault("COMFY_URL", "http://127.0.0.1:%d" % comfy_port)
    env.setdefault("COMFY_HOST", "127.0.0.1")
    env.setdefault("COMFY_PORT", str(comfy_port))

    try:
        import folder_paths
        out_dir = folder_paths.get_output_directory()
        if out_dir:
            env.setdefault("COMFY_OUTPUT_DIR", out_dir)
        base_dir = getattr(folder_paths, "base_path", None)
        if base_dir:
            env.setdefault("COMFY_DIR", base_dir)
        user_dir = folder_paths.get_user_directory() if hasattr(folder_paths, "get_user_directory") else None
        if user_dir:
            wf_dir = os.path.join(user_dir, "default", "workflows")
            if os.path.isdir(wf_dir):
                env.setdefault("COMFY_WORKFLOWS_DIR", wf_dir)
    except Exception:
        pass

    st = _load_settings()
    gw_host = str(st.get("gw_host") or env.get("GW_HOST") or "0.0.0.0").strip()
    try:
        gw_port = int(st.get("gw_port") or env.get("GW_PORT") or 8090)
    except ValueError:
        gw_port = 8090
    env["GW_HOST"] = gw_host
    env["GW_PORT"] = str(gw_port)
    if st.get("gw_password"):
        env["GW_PASSWORD"] = str(st["gw_password"])
    env["GW_PARENT_PID"] = str(os.getpid())
    env["PYTHONUTF8"] = "1"
    return env, gw_host, gw_port


def _stop_gateway_locked():
    global _PROC, _LOG_FH, _MODE
    proc = _PROC
    _PROC = None
    if proc is not None and proc.poll() is None:
        try:
            proc.terminate()
            proc.wait(timeout=3)
        except Exception:
            try:
                proc.kill()
            except Exception:
                pass
    if _LOG_FH is not None:
        try:
            _LOG_FH.close()
        except Exception:
            pass
        _LOG_FH = None
    _MODE = "stopped"


def start_gateway(force_restart=False):
    global _PROC, _LOG_FH, _MODE, _LAST_ERR
    with _LOCK:
        st = _load_settings()
        if not force_restart and st.get("auto_start") is False:
            _MODE = "stopped"
            return _MODE

        if force_restart:
            _stop_gateway_locked()

        if _PROC is not None and _PROC.poll() is None:
            _MODE = "running"
            return _MODE

        env, gw_host, gw_port = _detect_comfy_env()

        # 若端口已被外部独立网关占用，直接礼貌复用，不抢端口
        if _port_open(gw_host, gw_port):
            _MODE = "external"
            _LAST_ERR = ""
            print("[ComfyNori-Gateway] 检测到端口 %d 已有运行中的网关，直接复用。" % gw_port)
            return _MODE

        gw_script = os.path.join(GW_DIR, "gateway.py")
        if not os.path.isfile(gw_script):
            _MODE = "error"
            _LAST_ERR = "找不到 gateway/gateway.py"
            return _MODE

        try:
            _get_token()
            _LOG_FH = open(LOG_FILE, "a", encoding="utf-8", buffering=1)
            kwargs = {
                "cwd": GW_DIR,
                "env": env,
                "stdout": _LOG_FH,
                "stderr": subprocess.STDOUT,
            }
            if os.name == "nt":
                kwargs["creationflags"] = getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000)
            _PROC = subprocess.Popen([sys.executable, gw_script], **kwargs)
            time.sleep(0.35)
            if _PROC.poll() is not None:
                _MODE = "error"
                _LAST_ERR = "网关子进程启动后立即退出，请查看 gateway/gateway.log"
            else:
                _MODE = "running"
                _LAST_ERR = ""
                lan = _get_lan_ip()
                print("[ComfyNori-Gateway] 已启动网关 http://%s:%d（局域网 http://%s:%d）"
                      % (gw_host, gw_port, lan, gw_port))
        except Exception as e:
            _MODE = "error"
            _LAST_ERR = str(e)[:160]
        return _MODE


def _status_payload():
    with _LOCK:
        proc_alive = _PROC is not None and _PROC.poll() is None
        mode = _MODE
        if mode == "running" and not proc_alive:
            mode = "stopped"
    st = _load_settings()
    gw_host = str(st.get("gw_host") or "0.0.0.0").strip()
    try:
        gw_port = int(st.get("gw_port") or 8090)
    except ValueError:
        gw_port = 8090
    if mode == "stopped" and _port_open(gw_host, gw_port):
        mode = "external"

    tok = _get_token()
    lan_ip = _get_lan_ip()
    lan_addr = "http://%s:%d" % (lan_ip, gw_port)
    lan_uri = "comfy://%s#%s" % (lan_addr, tok)

    pub_url = str(st.get("public_url") or "").strip().rstrip("/")
    if pub_url and "://" not in pub_url:
        pub_url = "https://" + pub_url
    pub_uri = ("comfy://%s#%s" % (pub_url, tok)) if pub_url else ""

    lan_qr, pub_qr = "", ""
    try:
        qr = _load_qr_module()
        if qr:
            lan_qr = qr.render_svg(lan_uri, size_px=208)
            if pub_uri:
                pub_qr = qr.render_svg(pub_uri, size_px=208)
    except Exception:
        pass

    return {
        "ok": True,
        "mode": mode,
        "error": _LAST_ERR,
        "gw_host": gw_host,
        "gw_port": gw_port,
        "public_url": pub_url,
        "auto_start": st.get("auto_start", True) is not False,
        "lan_no_auth": bool(st.get("lan_no_auth", False)),
        "has_password": bool(st.get("gw_password")),
        "lan_addr": lan_addr,
        "token": tok,
        "lan_uri": lan_uri,
        "public_uri": pub_uri,
        "lan_qr_svg": lan_qr,
        "public_qr_svg": pub_qr,
    }


def _register_routes():
    try:
        from aiohttp import web
        from server import PromptServer
        routes = PromptServer.instance.routes
    except Exception:
        return

    @routes.get("/comfy-mobile/status")
    async def cm_status(request):
        return web.json_response(_status_payload())

    @routes.post("/comfy-mobile/config")
    async def cm_config(request):
        try:
            body = await request.json()
        except Exception:
            body = {}
        patch = {}
        if "gw_host" in body:
            h = str(body.get("gw_host") or "0.0.0.0").strip()
            if h in ("0.0.0.0", "127.0.0.1"):
                patch["gw_host"] = h
        if "gw_port" in body:
            try:
                p = int(body.get("gw_port"))
                if 1024 <= p <= 65535:
                    patch["gw_port"] = p
            except (TypeError, ValueError):
                pass
        if "public_url" in body:
            patch["public_url"] = str(body.get("public_url") or "").strip().rstrip("/")
        if "gw_password" in body and str(body.get("gw_password") or "").strip():
            patch["gw_password"] = str(body.get("gw_password")).strip()
        if "auto_start" in body:
            patch["auto_start"] = bool(body.get("auto_start"))
        if "lan_no_auth" in body:
            patch["lan_no_auth"] = bool(body.get("lan_no_auth"))
        _save_settings(patch)

        if body.get("restart", True):
            if patch.get("auto_start") is False:
                with _LOCK:
                    _stop_gateway_locked()
            else:
                start_gateway(force_restart=True)
        return web.json_response(_status_payload())

    @routes.post("/comfy-mobile/restart")
    async def cm_restart(request):
        try:
            body = await request.json()
        except Exception:
            body = {}
        if body.get("stop"):
            with _LOCK:
                _stop_gateway_locked()
        else:
            start_gateway(force_restart=True)
        return web.json_response(_status_payload())

    @routes.post("/comfy-mobile/reset-token")
    async def cm_reset_token(request):
        _reset_token()
        return web.json_response(_status_payload())


def _boot():
    atexit.register(lambda: _stop_gateway_locked())
    _register_routes()
    # 延迟 1 秒在后台拉起，避免拖慢 ComfyUI 启动主线程
    threading.Timer(1.0, start_gateway).start()


if os.environ.get("COMFY_MOBILE_NO_AUTOBOOT") != "1":
    _boot()
