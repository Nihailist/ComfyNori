# -*- coding: utf-8 -*-
"""监听 ComfyUI 的 WebSocket，实时记录执行阶段、单节点耗时、缓存命中与报错信息。

网关只做透传、不解析帧，所以这里单独开一条监控连接：
握手 → 循环读帧 → 维护一个进程内状态，供 /api/v1/progress 查询。
"""
import base64
import json
import os
import socket
import struct
import threading
import time

import config

COMFY_HOST = config.COMFY_HOST
COMFY_PORT = config.COMFY_PORT
# 所有经由网关提交的任务都用这个 id，监控线程也用同一个
CLIENT_ID = "gw"

STATE = {
    "running": False,
    "state": "idle",        # idle / running / done / error
    "node": "",
    "node_started": 0.0,
    "value": 0,
    "max": 0,
    "executed": [],
    "cached": [],
    "timings": {},          # {node_id: elapsed_seconds}
    "error": None,          # {"node": id, "node_type": cls, "message": str}
    "prompt_id": "",
    "started_at": 0.0,
    "finished_at": 0.0,
    "updated": 0.0,
}
_LOCK = threading.Lock()
_STARTED = False
_PREVIEW = {"bytes": b"", "ctype": "image/jpeg", "seq": 0}


def _clear_preview_locked():
    _PREVIEW["bytes"] = b""


def _on_binary(data):
    """解析 ComfyUI WebSocket 二进制预览帧（8 字节大端头：event_type + image_format）"""
    if not data or len(data) <= 8 or len(data) > 2 * 1024 * 1024:
        return
    try:
        ev_type, img_fmt = struct.unpack(">II", data[:8])
    except Exception:
        return
    if ev_type != 1:
        return
    img = data[8:]
    if not img:
        return
    ctype = "image/png" if img_fmt == 2 else "image/jpeg"
    with _LOCK:
        _PREVIEW["bytes"] = img
        _PREVIEW["ctype"] = ctype
        _PREVIEW["seq"] = int(_PREVIEW["seq"]) + 1


def latest_preview():
    start()
    with _LOCK:
        return _PREVIEW["bytes"], _PREVIEW["ctype"], int(_PREVIEW["seq"])


def _recv_exact(sock, n):
    buf = b""
    while len(buf) < n:
        chunk = sock.recv(n - len(buf))
        if not chunk:
            raise ConnectionError("closed")
        buf += chunk
    return buf


def _read_frame(sock):
    """读取一个服务端帧（不掩码），返回 (opcode, payload)"""
    b1, b2 = _recv_exact(sock, 2)
    opcode = b1 & 0x0F
    masked = (b2 & 0x80) != 0
    ln = b2 & 0x7F
    if ln == 126:
        ln = struct.unpack(">H", _recv_exact(sock, 2))[0]
    elif ln == 127:
        ln = struct.unpack(">Q", _recv_exact(sock, 8))[0]
    mask = _recv_exact(sock, 4) if masked else None
    data = _recv_exact(sock, ln) if ln else b""
    if mask:
        data = bytes(d ^ mask[i % 4] for i, d in enumerate(data))
    return opcode, data


def _send_frame(sock, opcode, payload=b""):
    """按 RFC 6455 发送客户端掩码帧（支持 Pong 0x0A 与 Text 0x01）"""
    if isinstance(payload, str):
        payload = payload.encode("utf-8")
    header = bytearray([0x80 | (opcode & 0x0F)])
    n = len(payload)
    if n < 126:
        header.append(0x80 | n)
    elif n < 65536:
        header.append(0x80 | 126)
        header += struct.pack(">H", n)
    else:
        header.append(0x80 | 127)
        header += struct.pack(">Q", n)
    mask = os.urandom(4)
    header += mask
    sock.sendall(bytes(header) + bytes(b ^ mask[i % 4] for i, b in enumerate(payload)))


def _send_pong(sock, payload=b""):
    _send_frame(sock, 0x0A, payload[:125])


def _finish_prev_node_locked(now):
    """把上一个正在执行的节点记入 executed 并记录实际耗时"""
    prev = STATE.get("node") or ""
    if not prev:
        return
    if prev not in STATE["executed"]:
        STATE["executed"].append(prev)
    ns = STATE.get("node_started") or 0.0
    if ns > 0 and prev not in STATE["timings"]:
        STATE["timings"][prev] = round(max(0.0, now - ns), 2)


def _on_message(msg):
    t = msg.get("type")
    d = msg.get("data") or {}
    now = time.time()
    with _LOCK:
        if t == "execution_start":
            _clear_preview_locked()
            STATE.update({
                "running": True,
                "state": "running",
                "node": "",
                "node_started": 0.0,
                "value": 0,
                "max": 0,
                "executed": [],
                "cached": [],
                "timings": {},
                "error": None,
                "prompt_id": str(d.get("prompt_id") or ""),
                "started_at": now,
                "finished_at": 0.0,
                "updated": now,
            })
        elif t == "executing":
            node = d.get("node")
            new_id = "" if node is None else str(node)
            if STATE["node"] and STATE["node"] != new_id:
                _finish_prev_node_locked(now)
            if node is None:
                STATE["running"] = False
                if STATE["state"] != "error":
                    STATE["state"] = "done"
                STATE["node"] = ""
                STATE["node_started"] = 0.0
                STATE["value"] = 0
                STATE["max"] = 0
                STATE["finished_at"] = now
            else:
                if STATE["started_at"] <= 0:
                    STATE["started_at"] = now
                STATE["running"] = True
                STATE["state"] = "running"
                if STATE["node"] != new_id:
                    STATE["node"] = new_id
                    STATE["node_started"] = now
                    STATE["value"] = 0
                    STATE["max"] = 0
            STATE["updated"] = now
        elif t == "progress":
            new_id = str(d.get("node") or STATE["node"] or "")
            if STATE["node"] and new_id and STATE["node"] != new_id:
                _finish_prev_node_locked(now)
                STATE["node_started"] = now
            elif new_id and not STATE["node"]:
                STATE["node_started"] = now
            if STATE["started_at"] <= 0:
                STATE["started_at"] = now
            STATE["running"] = True
            STATE["state"] = "running"
            STATE["node"] = new_id
            STATE["value"] = int(d.get("value") or 0)
            STATE["max"] = int(d.get("max") or 0)
            STATE["updated"] = now
        elif t == "execution_cached":
            nodes = d.get("nodes") or []
            for n in nodes:
                sn = str(n)
                if sn not in STATE["cached"]:
                    STATE["cached"].append(sn)
                if sn not in STATE["executed"]:
                    STATE["executed"].append(sn)
            STATE["updated"] = now
        elif t == "executed":
            node = d.get("node")
            if node is not None:
                sn = str(node)
                if sn not in STATE["executed"]:
                    STATE["executed"].append(sn)
                if sn == STATE["node"] and STATE["node_started"] > 0:
                    STATE["timings"][sn] = round(max(0.0, now - STATE["node_started"]), 2)
            STATE["updated"] = now
        elif t == "execution_error":
            err_node = str(d.get("node_id") or STATE["node"] or "")
            err_type = str(d.get("node_type") or "")
            err_msg = str(d.get("exception_message") or d.get("exception_type") or "执行出错").strip()
            STATE["running"] = False
            STATE["state"] = "error"
            STATE["node"] = ""
            STATE["node_started"] = 0.0
            STATE["finished_at"] = now
            _clear_preview_locked()
            STATE["error"] = {
                "node": err_node,
                "node_type": err_type,
                "message": err_msg[:260],
            }
            STATE["updated"] = now
        elif t == "execution_interrupted":
            STATE["running"] = False
            STATE["state"] = "idle"
            STATE["node"] = ""
            STATE["node_started"] = 0.0
            STATE["value"] = 0
            STATE["max"] = 0
            STATE["finished_at"] = now
            _clear_preview_locked()
            STATE["updated"] = now


def _loop():
    while True:
        try:
            sock = socket.create_connection((COMFY_HOST, COMFY_PORT), timeout=10)
            sock.settimeout(None)
            key = base64.b64encode(os.urandom(16)).decode()
            req = ("GET /ws?clientId=" + CLIENT_ID + " HTTP/1.1" + chr(13) + chr(10) +
                   "Host: %s:%d" + chr(13) + chr(10) + "Upgrade: websocket" + chr(13) + chr(10) +
                   "Connection: Upgrade" + chr(13) + chr(10) +
                   "Sec-WebSocket-Key: %s" + chr(13) + chr(10) +
                   "Sec-WebSocket-Version: 13" + chr(13) + chr(10) + chr(13) + chr(10)) % (COMFY_HOST, COMFY_PORT, key)
            sock.sendall(req.encode())
            head = b""
            while b"\r\n\r\n" not in head:
                head += sock.recv(1024)
            while True:
                opcode, data = _read_frame(sock)
                if opcode == 1:
                    try:
                        _on_message(json.loads(data.decode("utf-8")))
                    except Exception:
                        pass
                elif opcode == 2:      # binary preview image frame
                    try:
                        _on_binary(data)
                    except Exception:
                        pass
                elif opcode == 9:      # ping -> 必须回复 Pong (0x0A)
                    _send_pong(sock, data)
                elif opcode == 8:      # close
                    break
        except Exception:
            pass
        with _LOCK:
            if STATE["running"]:
                STATE["running"] = False
                STATE["node"] = ""
                STATE["node_started"] = 0.0
                STATE["updated"] = time.time()
        time.sleep(3)


def start():
    global _STARTED
    if _STARTED:
        return
    _STARTED = True
    t = threading.Thread(target=_loop, name="comfy-ws-monitor", daemon=True)
    t.start()


def snapshot():
    start()
    now = time.time()
    with _LOCK:
        node_elapsed = 0.0
        if STATE["running"] and STATE["node"] and STATE["node_started"] > 0:
            node_elapsed = round(max(0.0, now - STATE["node_started"]), 1)
        total_elapsed = 0.0
        if STATE["started_at"] > 0:
            end_t = now if STATE["running"] else (STATE["finished_at"] or now)
            total_elapsed = round(max(0.0, end_t - STATE["started_at"]), 1)
        return {
            "running": bool(STATE["running"]),
            "state": STATE["state"],
            "node": STATE["node"],
            "value": int(STATE["value"]),
            "max": int(STATE["max"]),
            "executed": list(STATE["executed"]),
            "cached": list(STATE["cached"]),
            "timings": dict(STATE["timings"]),
            "error": dict(STATE["error"]) if isinstance(STATE["error"], dict) else None,
            "prompt_id": STATE["prompt_id"],
            "node_elapsed": node_elapsed,
            "total_elapsed": total_elapsed,
            "preview_seq": int(_PREVIEW["seq"]) if _PREVIEW["bytes"] else 0,
            "updated": STATE["updated"],
        }
