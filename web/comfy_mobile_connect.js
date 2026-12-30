import { app } from "../../scripts/app.js";

const STYLE_ID = "comfy-mobile-connect-style";
const MODAL_ID = "comfy-mobile-connect-modal";

function ensureStyles() {
    if (document.getElementById(STYLE_ID)) return;
    const style = document.createElement("style");
    style.id = STYLE_ID;
    style.textContent = `
        #${MODAL_ID} {
            position: fixed; inset: 0; z-index: 10050;
            background: rgba(12, 10, 20, 0.72);
            backdrop-filter: blur(6px);
            display: flex; align-items: center; justify-content: center;
            padding: 18px;
            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "Microsoft YaHei", sans-serif;
        }
        .cm-card {
            width: 100%; max-width: 480px; max-height: 90vh; overflow-y: auto;
            background: #1f1d2e; color: #e0def4;
            border: 1px solid #393552; border-radius: 18px;
            padding: 20px 22px; box-shadow: 0 24px 60px rgba(0,0,0,0.55);
        }
        .cm-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
        .cm-title { font-size: 17px; font-weight: 600; display: flex; align-items: center; gap: 8px; }
        .cm-badge {
            font-size: 11px; padding: 3px 8px; border-radius: 999px;
            background: rgba(156, 207, 216, 0.16); color: #9ccfd8;
        }
        .cm-badge.warn { background: rgba(246, 193, 119, 0.16); color: #f6c177; }
        .cm-badge.err  { background: rgba(235, 111, 146, 0.16); color: #eb6f92; }
        .cm-close {
            background: transparent; border: none; color: #908caa;
            font-size: 20px; cursor: pointer; padding: 2px 8px; border-radius: 8px;
        }
        .cm-close:hover { background: #26233a; color: #e0def4; }
        .cm-tabs { display: flex; gap: 8px; margin-bottom: 12px; }
        .cm-tab {
            flex: 1; padding: 8px 10px; border-radius: 10px; border: 1px solid #393552;
            background: #161420; color: #908caa; font-size: 13px; cursor: pointer;
        }
        .cm-tab.active {
            background: rgba(49, 116, 143, 0.28); border-color: #31748f; color: #e0def4; font-weight: 600;
        }
        .cm-qr-box {
            display: flex; flex-direction: column; align-items: center;
            background: #161420; border: 1px solid #2a273f; border-radius: 14px;
            padding: 16px; margin-bottom: 12px;
        }
        .cm-qr-box svg { border-radius: 10px; display: block; }
        .cm-qr-hint { margin-top: 10px; font-size: 12px; color: #9ccfd8; text-align: center; }
        .cm-code {
            width: 100%; box-sizing: border-box; padding: 10px 12px; border-radius: 10px;
            background: #161420; border: 1px solid #2a273f; color: #ebbcba;
            font-family: Consolas, monospace; font-size: 12px; word-break: break-all;
            user-select: all; margin-bottom: 10px;
        }
        .cm-row { display: flex; gap: 8px; margin-bottom: 10px; }
        .cm-btn {
            flex: 1; padding: 10px 12px; border: none; border-radius: 10px;
            background: #31748f; color: #fff; font-size: 13px; font-weight: 600; cursor: pointer;
        }
        .cm-btn:hover { filter: brightness(1.08); }
        .cm-btn.ghost {
            background: #26233a; color: #e0def4; border: 1px solid #393552; font-weight: 500;
        }
        .cm-btn.danger { background: rgba(235, 111, 146, 0.2); color: #eb6f92; border: 1px solid rgba(235,111,146,0.35); }
        .cm-sec {
            margin-top: 14px; padding-top: 14px; border-top: 1px solid #2a273f;
        }
        .cm-sec-title { font-size: 13px; font-weight: 600; margin-bottom: 10px; color: #e0def4; }
        .cm-lbl { display: block; font-size: 12px; color: #908caa; margin: 8px 0 4px; }
        .cm-input, .cm-select {
            width: 100%; box-sizing: border-box; padding: 9px 11px; border-radius: 9px;
            background: #161420; border: 1px solid #393552; color: #e0def4; font-size: 13px;
        }
        .cm-msg { font-size: 12px; color: #9ccfd8; min-height: 18px; text-align: center; margin-top: 6px; }
        .cm-msg.err { color: #eb6f92; }
        .cm-check { display: flex; align-items: center; gap: 8px; margin: 10px 0; font-size: 13px; color: #e0def4; }
    `;
    document.head.appendChild(style);
}

async function fetchJson(url, opts) {
    const r = await fetch(url, opts);
    return await r.json();
}

async function openConnectModal() {
    ensureStyles();
    const existing = document.getElementById(MODAL_ID);
    if (existing) existing.remove();

    const overlay = document.createElement("div");
    overlay.id = MODAL_ID;
    overlay.innerHTML = `<div class="cm-card"><div class="cm-msg">正在读取手机网关状态…</div></div>`;
    overlay.addEventListener("click", (e) => {
        if (e.target === overlay) overlay.remove();
    });
    document.body.appendChild(overlay);

    let activeTab = "lan";
    let state = null;

    function render() {
        if (!state) return;
        const hasPublic = Boolean(state.public_uri && state.public_qr_svg);
        if (activeTab === "public" && !hasPublic) activeTab = "lan";

        const badgeClass = state.mode === "running" || state.mode === "external"
            ? "" : (state.mode === "error" ? "err" : "warn");
        const badgeText = {
            running: "运行中",
            external: "外部网关运行中",
            stopped: "已停止",
            error: "启动异常",
        }[state.mode] || state.mode;

        const curQr = activeTab === "public" ? state.public_qr_svg : state.lan_qr_svg;
        const curUri = activeTab === "public" ? state.public_uri : state.lan_uri;
        const curHint = activeTab === "public"
            ? "外网隧道二维码：手机扫码或复制连接码，出门也能连回家"
            : "局域网二维码：手机与电脑连同一 Wi-Fi，扫码即可自动填入";

        overlay.innerHTML = `
            <div class="cm-card">
                <div class="cm-head">
                    <div class="cm-title">
                        <span>📱 ComfyNori 手机连接</span>
                        <span class="cm-badge ${badgeClass}">${badgeText}</span>
                    </div>
                    <button class="cm-close" id="cm-close" title="关闭">×</button>
                </div>

                ${hasPublic ? `
                <div class="cm-tabs">
                    <button class="cm-tab ${activeTab === "lan" ? "active" : ""}" id="cm-tab-lan">局域网直连</button>
                    <button class="cm-tab ${activeTab === "public" ? "active" : ""}" id="cm-tab-pub">外网隧道</button>
                </div>` : ""}

                <div class="cm-qr-box">
                    ${curQr || '<div style="padding:24px;color:#908caa">暂无二维码</div>'}
                    <div class="cm-qr-hint">${curHint}</div>
                </div>

                <div class="cm-code" id="cm-uri-text"></div>
                <div class="cm-row">
                    <button class="cm-btn" id="cm-copy">复制一键连接码</button>
                    <button class="cm-btn ghost" id="cm-restart">重启网关</button>
                </div>
                <div class="cm-msg ${state.error ? "err" : ""}" id="cm-msg">${state.error || ""}</div>

                <div class="cm-sec">
                    <div class="cm-sec-title">网络监听与外网隧道设置</div>
                    <label class="cm-lbl">监听模式</label>
                    <select class="cm-select" id="cm-host">
                        <option value="0.0.0.0" ${state.gw_host === "0.0.0.0" ? "selected" : ""}>局域网可连 (0.0.0.0 · 推荐同 Wi-Fi 直连)</option>
                        <option value="127.0.0.1" ${state.gw_host === "127.0.0.1" ? "selected" : ""}>仅本机反代 (127.0.0.1 · 配合 FRP / Caddy 使用)</option>
                    </select>

                    <label class="cm-lbl">网关端口（默认 8090，反代/FRP 转发到此端口）</label>
                    <input class="cm-input" id="cm-port" type="number" min="1024" max="65535" value="${state.gw_port}">

                    <label class="cm-lbl">外部隧道 / 公网反代地址（可选，如 https://example.com:59644）</label>
                    <input class="cm-input" id="cm-pub" type="text" placeholder="留空仅生成局域网二维码" value="${state.public_url || ""}">

                    <label class="cm-lbl">手机浏览器网页版密码（可选，App 用 Token 免密码）</label>
                    <input class="cm-input" id="cm-pwd" type="password" placeholder="${state.has_password ? "已设置，留空不修改" : "选填"}">

                    <label class="cm-check">
                        <input type="checkbox" id="cm-lan-noauth" ${state.lan_no_auth === true ? "checked" : ""}>
                        <span>允许局域网免 Token（仅限完全可信的私有网络）</span>
                    </label>

                    <label class="cm-check">
                        <input type="checkbox" id="cm-auto" ${state.auto_start ? "checked" : ""}>
                        <span>随 ComfyUI 自动启动手机网关</span>
                    </label>

                    <div class="cm-row">
                        <button class="cm-btn" id="cm-save">保存并重启网关</button>
                        <button class="cm-btn danger" id="cm-reset-tok">重置 Token</button>
                    </div>
                </div>
            </div>
        `;

        const uriEl = overlay.querySelector("#cm-uri-text");
        if (uriEl) uriEl.textContent = curUri;

        const msgEl = overlay.querySelector("#cm-msg");
        const setMsg = (t, isErr = false) => {
            if (!msgEl) return;
            msgEl.textContent = t;
            msgEl.className = "cm-msg" + (isErr ? " err" : "");
        };

        overlay.querySelector("#cm-close")?.addEventListener("click", () => overlay.remove());
        overlay.querySelector("#cm-tab-lan")?.addEventListener("click", () => { activeTab = "lan"; render(); });
        overlay.querySelector("#cm-tab-pub")?.addEventListener("click", () => { activeTab = "public"; render(); });

        overlay.querySelector("#cm-copy")?.addEventListener("click", async () => {
            try {
                await navigator.clipboard.writeText(curUri);
                setMsg("已复制一键连接码，打开 App 连接页粘贴即可");
            } catch {
                setMsg("请手动选中上方连接码复制", true);
            }
        });

        overlay.querySelector("#cm-restart")?.addEventListener("click", async () => {
            setMsg("正在重启网关…");
            try {
                state = await fetchJson("/comfy-mobile/restart", {
                    method: "POST",
                    headers: { "Content-Type": "application/json" },
                    body: "{}",
                });
                render();
                overlay.querySelector("#cm-msg").textContent = "网关已重启";
            } catch (e) {
                setMsg("重启失败：" + e, true);
            }
        });

        overlay.querySelector("#cm-save")?.addEventListener("click", async () => {
            setMsg("正在保存配置并应用…");
            const payload = {
                gw_host: overlay.querySelector("#cm-host")?.value || "0.0.0.0",
                gw_port: parseInt(overlay.querySelector("#cm-port")?.value || "8090", 10) || 8090,
                public_url: (overlay.querySelector("#cm-pub")?.value || "").trim(),
                gw_password: (overlay.querySelector("#cm-pwd")?.value || "").trim(),
                lan_no_auth: Boolean(overlay.querySelector("#cm-lan-noauth")?.checked),
                auto_start: Boolean(overlay.querySelector("#cm-auto")?.checked),
                restart: true,
            };
            try {
                state = await fetchJson("/comfy-mobile/config", {
                    method: "POST",
                    headers: { "Content-Type": "application/json" },
                    body: JSON.stringify(payload),
                });
                if (state.public_uri) activeTab = "public";
                render();
                overlay.querySelector("#cm-msg").textContent = "配置已保存并生效";
            } catch (e) {
                setMsg("保存失败：" + e, true);
            }
        });

        overlay.querySelector("#cm-reset-tok")?.addEventListener("click", async () => {
            if (!confirm("确定重置 API Token？重置后旧手机需重新扫码连接。")) return;
            try {
                state = await fetchJson("/comfy-mobile/reset-token", { method: "POST" });
                render();
                overlay.querySelector("#cm-msg").textContent = "已重置 Token 并更新二维码";
            } catch (e) {
                setMsg("重置失败：" + e, true);
            }
        });
    }

    try {
        state = await fetchJson("/comfy-mobile/status");
        render();
    } catch (e) {
        overlay.querySelector(".cm-card").innerHTML =
            `<div class="cm-msg err">读取网关状态失败：${e}</div>`;
    }
}

app.registerExtension({
    name: "ComfyNori.ConnectButton",
    async setup() {
        const makeBtn = () => {
            const btn = document.createElement("button");
            btn.textContent = "📱 手机连接";
            btn.title = "查看 ComfyNori 手机扫码连接与隧道设置";
            btn.style.cssText = [
                "padding: 5px 11px",
                "border-radius: 8px",
                "border: 1px solid rgba(156, 207, 216, 0.45)",
                "background: rgba(49, 116, 143, 0.28)",
                "color: #e0def4",
                "font-size: 12px",
                "font-weight: 600",
                "cursor: pointer",
                "margin: 0 4px",
            ].join(";");
            btn.onclick = () => openConnectModal();
            return btn;
        };

        // 1. 优先挂载到 ComfyUI 新版顶部菜单栏
        try {
            if (app.menu?.settingsGroup?.element) {
                app.menu.settingsGroup.element.before(makeBtn());
                return;
            }
        } catch {}

        // 2. 回退挂载到旧版右侧悬浮菜单
        const legacyMenu = document.querySelector(".comfy-menu");
        if (legacyMenu) {
            const b = makeBtn();
            b.style.width = "100%";
            b.style.margin = "6px 0";
            legacyMenu.appendChild(b);
            return;
        }

        // 3. 兜底：轻量右下角入口（确保任何前端版本都能点到）
        const fab = makeBtn();
        fab.style.position = "fixed";
        fab.style.right = "16px";
        fab.style.bottom = "16px";
        fab.style.zIndex = "9999";
        document.body.appendChild(fab);
    },
});
