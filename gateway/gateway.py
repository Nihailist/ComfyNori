#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""ComfyUI 网关：Cookie 登录 + 反向代理（HTTP/WebSocket）+ 诊断探针"""
import base64
import hashlib
import hmac
import http.server
import json
import os
import select
import socket
import socketserver
import sys
import time
import urllib.error
import urllib.request
from urllib.parse import parse_qs, urlparse

import config

COMFY_HOST = config.COMFY_HOST
COMFY_PORT = config.COMFY_PORT
HOST = config.GW_HOST
PORT = config.GW_PORT

PASSWORD = config.GW_PASSWORD   # 必填（网页登录用），App 使用 .api_token
COOKIE_NAME = "comfy_sess"
COOKIE_MAX_AGE = 30 * 24 * 3600
WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

HERE = os.path.dirname(os.path.abspath(__file__))
SECRET_FILE = os.path.join(HERE, ".gateway_secret")
BEACON_LOG = os.path.join(HERE, "beacon.log")

GIF = base64.b64decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7")


def load_secret():
    if os.path.exists(SECRET_FILE):
        with open(SECRET_FILE, "rb") as f:
            return f.read()
    s = os.urandom(32)
    with open(SECRET_FILE, "wb") as f:
        f.write(s)
    return s


SECRET = load_secret()


def sign(ts):
    msg = ("%s.%s" % (ts, hashlib.sha256(PASSWORD.encode()).hexdigest()[:16])).encode()
    return hmac.new(SECRET, msg, hashlib.sha256).hexdigest()


def make_cookie():
    ts = str(int(time.time()))
    return "%s.%s" % (ts, sign(ts))


def cookie_valid(value):
    if not value or "." not in value:
        return False
    ts, sig = value.split(".", 1)
    if not ts.isdigit():
        return False
    if time.time() - int(ts) > COOKIE_MAX_AGE:
        return False
    return hmac.compare_digest(sig, sign(ts))


LOGIN_HTML = """<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>登录 · ComfyNori</title>
<style>
 *{box-sizing:border-box}
 body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;
   background:#0f1115;color:#e8ebf0;font-family:-apple-system,"Microsoft YaHei",sans-serif;padding:20px}
 .box{width:100%;max-width:340px;background:#171a21;border:1px solid #272c37;
   border-radius:16px;padding:26px 22px}
 h1{margin:0 0 6px;font-size:18px;font-weight:600}
 p{margin:0 0 20px;font-size:13px;color:#8b94a5}
 input{width:100%;padding:14px;border-radius:11px;border:1px solid #2c3340;
   background:#0d1016;color:#e8ebf0;font-size:16px;outline:none}
 button{width:100%;margin-top:14px;padding:14px;border:none;border-radius:11px;
   background:linear-gradient(135deg,#3d7bff,#5b9bff);color:#fff;font-size:16px;
   font-weight:600;cursor:pointer}
 .err{margin-top:14px;font-size:13px;color:#ff5c5c;min-height:18px}
</style></head>
<body>
 <form class="box" method="POST" action="/login">
   <h1>ComfyNori</h1>
   <p>请输入访问密码</p>
   <input type="password" name="p" placeholder="密码" autofocus>
   <button type="submit">进入</button>
   <div class="err">__ERR__</div>
 </form>
</body></html>
"""

class Handler(http.server.BaseHTTPRequestHandler):
    server_version = "ComfyNori/2.0"
    protocol_version = "HTTP/1.1"

    def _send(self, code, data, ctype, extra=None):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        try:
            self.wfile.write(data)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def _login_page(self, err=""):
        body = LOGIN_HTML.replace("__ERR__", err or "")
        self._send(200, body.encode("utf-8"), "text/html; charset=utf-8",
                   {"Cache-Control": "no-store"})

    def _get_cookie(self):
        raw = self.headers.get("Cookie") or ""
        for part in raw.split(";"):
            k, _, v = part.strip().partition("=")
            if k == COOKIE_NAME:
                return v
        return None

    def _authed(self):
        return cookie_valid(self._get_cookie())

    def _is_https(self):
        xfp = (self.headers.get("X-Forwarded-Proto") or "").lower()
        if xfp == "https":
            return True
        for hdr in ("Origin", "Referer"):
            if (self.headers.get(hdr) or "").lower().startswith("https://"):
                return True
        return False

    def _cookie_attrs(self, val, max_age=COOKIE_MAX_AGE):
        sec = "; Secure" if self._is_https() else ""
        return "%s=%s; Path=/; Max-Age=%d; HttpOnly%s; SameSite=Lax" % (
            COOKIE_NAME, val, max_age, sec)

    def _want_html(self):
        return "text/html" in (self.headers.get("Accept") or "")

    def _is_loopback(self):
        try:
            ip = (self.client_address[0] or "").strip()
            return ip in ("127.0.0.1", "::1", "::ffff:127.0.0.1")
        except Exception:
            return False

    def _connect_page(self):
        import api_v1
        tok = api_v1.get_token()
        lan_ip = config.get_lan_ip()
        uri = config.build_connect_uri(tok, host=lan_ip, port=PORT)
        addr = "http://%s:%d" % (lan_ip, PORT)
        esc = lambda s: (str(s).replace("&", "&amp;").replace("<", "&lt;")
                         .replace(">", "&gt;").replace('"', "&quot;"))
        qr_html = ""
        try:
            import qr_svg
            qr_html = '<div class="qr">%s<div class="qr-cap">用手机相机扫码可直接唤起 ComfyNori 自动填入</div></div>' % qr_svg.render_svg(uri, size_px=216)
        except Exception:
            qr_html = ""
        html = """<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>手机连接 · ComfyNori</title>
<style>
 *{box-sizing:border-box}
 body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;
   background:#191724;color:#e0def4;font-family:-apple-system,"Microsoft YaHei",sans-serif;padding:20px}
 .card{width:100%%;max-width:480px;background:#1f1d2e;border:1px solid #393552;
   border-radius:18px;padding:24px}
 h1{margin:0 0 6px;font-size:20px;font-weight:600}
 p.sub{margin:0 0 18px;font-size:13px;color:#908caa;line-height:1.5}
 .qr{display:flex;flex-direction:column;align-items:center;margin:4px 0 16px;padding:16px;
   background:#161420;border:1px solid #2a273f;border-radius:14px}
 .qr svg{border-radius:10px;display:block}
 .qr-cap{margin-top:10px;font-size:12px;color:#9ccfd8;text-align:center}
 .lbl{font-size:12px;color:#908caa;margin:14px 0 6px}
 .code{width:100%%;padding:12px 14px;border-radius:10px;background:#161420;
   border:1px solid #2a273f;color:#ebbcba;font-family:Consolas,monospace;
   font-size:13px;word-break:break-all;user-select:all}
 button{width:100%%;margin-top:14px;padding:12px;border:none;border-radius:11px;
   background:#31748f;color:#fff;font-size:15px;font-weight:600;cursor:pointer}
 button:hover{filter:brightness(1.08)}
 .ok{margin-top:10px;font-size:13px;color:#9ccfd8;min-height:18px;text-align:center}
 .tip{margin-top:16px;padding-top:14px;border-top:1px solid #2a273f;font-size:12px;color:#908caa;line-height:1.6}
</style></head>
<body>
 <div class="card">
   <h1>连接 ComfyNori App</h1>
   <p class="sub">手机扫码或复制下方「一键连接码」到 App 连接页，即可自动填入地址与令牌。</p>
   %s
   <div class="lbl">一键连接码（推荐）</div>
   <div class="code" id="uri">%s</div>
   <button onclick="copyText('uri')">复制一键连接码</button>
   <div class="lbl">局域网地址</div>
   <div class="code" id="addr">%s</div>
   <div class="lbl">API 令牌 (Token)</div>
   <div class="code" id="tok">%s</div>
   <div class="ok" id="msg"></div>
   <div class="tip">
     • 请确保手机与电脑连接在同一个 Wi-Fi / 局域网下。<br>
     • 若手机无法访问，请检查 Windows 防火墙是否放行端口 %d，且 .env 中 GW_HOST=0.0.0.0。
   </div>
 </div>
 <script>
 function copyText(id){
   var t=document.getElementById(id).textContent;
   navigator.clipboard.writeText(t).then(function(){
     document.getElementById('msg').textContent='已复制到剪贴板，发到手机粘贴即可';
   }).catch(function(){
     document.getElementById('msg').textContent='请手动全选复制上方文本';
   });
 }
 </script>
</body></html>""" % (qr_html, esc(uri), esc(addr), esc(tok), PORT)
        self._send(200, html.encode("utf-8"), "text/html; charset=utf-8",
                   {"Cache-Control": "no-store"})

    def do_GET(self):
        parsed = urlparse(self.path)
        path = parsed.path

        if path == "/connect":
            if self._is_loopback() or self._authed():
                self._connect_page()
            else:
                self._send(403, b"forbidden: open /connect on localhost or login first",
                           "text/plain; charset=utf-8")
            return

        if path.startswith("/api/v1"):
            import api_v1
            api_v1.handle(self, path, parsed)
            return

        # App 内 WebView 一键登录：用 API Token 换 Cookie（纯局域网免密直连也可直接换 Cookie）
        if path == "/app-login":
            import api_v1
            from urllib.parse import parse_qs as _pq
            tok = (_pq(parsed.query).get("t") or [""])[0]
            expected = api_v1.get_token()
            ok = (bool(tok) and hmac.compare_digest(tok, expected)) or (
                not tok and config.lan_no_auth() and config.is_direct_lan_request(self)
            )
            if not ok:
                self._send(401, b"bad token", "text/plain; charset=utf-8")
                return
            ck = make_cookie()
            self._send(302, b"", "text/plain", {
                "Location": "/",
                "Set-Cookie": self._cookie_attrs(ck),
            })
            return

        if path == "/logout":
            self._send(302, b"", "text/plain",
                       {"Location": "/login",
                        "Set-Cookie": "%s=; Path=/; Max-Age=0" % COOKIE_NAME})
            return

        if path == "/login":
            if self._authed():
                self._send(302, b"", "text/plain", {"Location": "/"})
            else:
                self._login_page()
            return

        if path == "/ws" or path.startswith("/ws/"):
            if not self._authed():
                self._send(401, b"unauthorized", "text/plain; charset=utf-8")
                return
            self._handle_ws()
            return

        if not self._authed():
            if self._want_html():
                self._login_page()
            else:
                self._send(401, b"unauthorized", "text/plain; charset=utf-8")
            return

        if path == "/m" or path.startswith("/m/"):
            import mobile
            mobile.handle(self, path, parsed)
            return

        self._proxy("GET")

    def do_POST(self):
        _p = urlparse(self.path)
        if _p.path.startswith("/api/v1"):
            import api_v1
            api_v1.handle(self, _p.path, _p)
            return
        if _p.path == "/login":
            return self._do_login()
        if not self._authed():
            self._send(401, b"unauthorized", "text/plain; charset=utf-8")
            return
        p = urlparse(self.path)
        if p.path.startswith("/m/"):
            import mobile
            mobile.handle(self, p.path, p)
            return
        self._proxy("POST")

    def _do_login(self):
        try:
            length = max(0, int(self.headers.get("Content-Length") or 0))
        except ValueError:
            length = 0
        body = self.rfile.read(length).decode("utf-8", "ignore") if length else ""
        pwd = (parse_qs(body).get("p") or [""])[0]
        if PASSWORD and hmac.compare_digest(pwd, PASSWORD):
            ck = self._cookie_attrs(make_cookie())
            ua = self.headers.get("User-Agent") or ""
            loc = "/m" if "Mobile" in ua else "/"
            self._send(302, b"", "text/plain", {"Location": loc, "Set-Cookie": ck})
        else:
            time.sleep(0.4)
            self._login_page("密码不正确" if PASSWORD else "服务端未配置 GW_PASSWORD")

    def _proxy(self, method):
        target = "http://%s:%d%s" % (COMFY_HOST, COMFY_PORT, self.path)
        length = int(self.headers.get("Content-Length") or 0)
        body = self.rfile.read(length) if length else None

        # 捕获每一次提交的工作流，存成可选预设（带上 extra_data 以识别 ComfyUI 真实工作流名）
        if method == "POST" and urlparse(self.path).path == "/prompt" and body:
            try:
                import mobile
                _p = json.loads(body.decode("utf-8"))
                if isinstance(_p.get("prompt"), dict):
                    mobile.capture_prompt(_p["prompt"], extra_data=_p.get("extra_data"))
            except Exception:
                pass

        req = urllib.request.Request(target, data=body, method=method)
        for h in ("Content-Type", "Accept", "Range"):
            v = self.headers.get(h)
            if v:
                req.add_header(h, v)
        req.add_header("Origin", "http://%s:%d" % (COMFY_HOST, COMFY_PORT))
        try:
            with urllib.request.urlopen(req, timeout=300) as r:
                data = r.read()
                ctype = r.headers.get("Content-Type", "application/octet-stream")
                hdrs = {}
                for k, v in r.headers.items():
                    if k.lower() in ("content-length", "transfer-encoding",
                                     "connection", "content-encoding"):
                        continue
                    hdrs[k] = v
                self._send(r.status, data, ctype, hdrs)
        except urllib.error.HTTPError as e:
            try:
                data = e.read()
            except Exception:
                data = b""
            self._send(e.code, data, "application/json")
        except Exception as e:
            try:
                with open(os.path.join(HERE, "proxy_error.log"), "a", encoding="utf-8") as f:
                    f.write("%s %s %s -> %r\n" % (time.strftime("%H:%M:%S"), method, self.path, e))
            except Exception:
                pass
            self._send(502, ("upstream error: %s" % e).encode(), "text/plain; charset=utf-8")

    def _handle_ws(self):
        key = self.headers.get("Sec-WebSocket-Key")
        if not key:
            self._send(400, b"missing key", "text/plain")
            return
        try:
            up = socket.create_connection((COMFY_HOST, COMFY_PORT), timeout=10)
        except OSError as e:
            self._send(502, ("connect failed: %s" % e).encode(), "text/plain")
            return
        req = ("GET %s HTTP/1.1\r\nHost: %s:%d\r\nUpgrade: websocket\r\n"
               "Connection: Upgrade\r\nSec-WebSocket-Key: %s\r\n"
               "Sec-WebSocket-Version: 13\r\nOrigin: http://%s:%d\r\n\r\n") % (
            self.path, COMFY_HOST, COMFY_PORT, key, COMFY_HOST, COMFY_PORT)
        try:
            up.sendall(req.encode())
            up.settimeout(10)
            buf = b""
            while b"\r\n\r\n" not in buf:
                chunk = up.recv(4096)
                if not chunk:
                    break
                buf += chunk
        except OSError:
            up.close()
            self._send(502, b"handshake failed", "text/plain")
            return
        head, _, rest = buf.partition(b"\r\n\r\n")
        if not head.startswith(b"HTTP/1.1 101"):
            up.close()
            self._send(502, b"upstream refused", "text/plain")
            return
        accept = base64.b64encode(hashlib.sha1((key + WS_GUID).encode()).digest()).decode()
        self.send_response(101, "Switching Protocols")
        self.send_header("Upgrade", "websocket")
        self.send_header("Connection", "Upgrade")
        self.send_header("Sec-WebSocket-Accept", accept)
        self.end_headers()
        try:
            self.wfile.flush()
        except OSError:
            pass
        client = self.connection
        self.close_connection = True
        try:
            if rest:
                client.sendall(rest)
            up.settimeout(None)
            client.settimeout(None)
            while True:
                r, _, _ = select.select([client, up], [], [], 120)
                if not r:
                    continue
                for s in r:
                    data = s.recv(65536)
                    if not data:
                        raise ConnectionError("closed")
                    (up if s is client else client).sendall(data)
        except Exception:
            pass
        finally:
            try:
                up.close()
            except Exception:
                pass

    def log_message(self, fmt, *args):
        pass


class Server(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True
    # 关键：默认 backlog 只有 5，浏览器并发拉上百个模块时会被内核拒绝
    request_queue_size = 512

    def handle_error(self, request, client_address):
        exc = sys.exc_info()[1]
        if isinstance(exc, (ConnectionResetError, ConnectionAbortedError,
                            BrokenPipeError, TimeoutError, socket.timeout)):
            return
        super().handle_error(request, client_address)


def main():
    # pythonw 无控制台时 sys.stdout 为 None，重定向到日志文件
    try:
        if sys.stdout is None:
            _log = open(os.path.join(HERE, "gateway.log"), "a", buffering=1, encoding="utf-8")
            sys.stdout = _log
            sys.stderr = _log
    except Exception:
        pass
    srv = Server((HOST, PORT), Handler)
    try:
        import api_v1
        tok = api_v1.get_token()
        lan_ip = config.get_lan_ip()
        uri = config.build_connect_uri(tok, host=lan_ip, port=PORT)
        out_d = config.comfy_output_dir() or "(自动探测中)"
        wf_d = config.comfy_workflows_dir() or "(通过 ComfyUI 实时读取)"
        print("=" * 62, flush=True)
        print("  ComfyNori Gateway 已启动", flush=True)
        print("  监听地址 : http://%s:%d" % (HOST, PORT), flush=True)
        print("  ComfyUI  : %s" % config.COMFY_URL, flush=True)
        print("  输出目录 : %s" % out_d, flush=True)
        print("  工作流   : %s" % wf_d, flush=True)
        if HOST in ("0.0.0.0", "::"):
            print("  局域网   : http://%s:%d" % (lan_ip, PORT), flush=True)
        print("  手机连码 : %s" % uri, flush=True)
        print("  电脑查看 : http://127.0.0.1:%d/connect" % PORT, flush=True)
        print("=" * 62, flush=True)
    except Exception:
        print("ComfyUI gateway on http://%s:%d" % (HOST, PORT), flush=True)
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        srv.shutdown()


def _boot_monitor():
    """启动时就连上 ComfyUI 的 WS，避免漏掉任务开头的事件"""
    try:
        import monitor
        monitor.start()
    except Exception:
        pass


def _start_parent_watchdog():
    """被 ComfyUI 插件作为子进程托管时，监控父进程存活，父进程退出则自动收尾"""
    raw_pid = (os.environ.get("GW_PARENT_PID") or "").strip()
    if not raw_pid.isdigit():
        return
    parent_pid = int(raw_pid)
    if parent_pid <= 0:
        return
    import threading

    def _pid_alive(pid):
        if os.name == "nt":
            try:
                import ctypes
                k32 = ctypes.windll.kernel32
                h = k32.OpenProcess(0x100000, False, pid)  # SYNCHRONIZE
                if not h:
                    return False
                try:
                    res = k32.WaitForSingleObject(h, 0)
                    return res == 0x102  # WAIT_TIMEOUT -> still alive
                finally:
                    k32.CloseHandle(h)
            except Exception:
                return True
        try:
            os.kill(pid, 0)
            return True
        except OSError:
            return False

    def _watch():
        while True:
            time.sleep(3)
            if not _pid_alive(parent_pid):
                os._exit(0)

    threading.Thread(target=_watch, name="gw-parent-watchdog", daemon=True).start()


if __name__ == "__main__":
    _start_parent_watchdog()
    _boot_monitor()
    main()
