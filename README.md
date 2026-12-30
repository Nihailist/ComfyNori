# ComfyNori

用 Android 手机操作自己电脑上的 ComfyUI。先在电脑上跑通常用工作流，再用手机改提示词、调 LoRA、提交任务、看预览和翻相册。生成任务仍由电脑执行，手机不需要下载模型。

> **早期试用版，功能还很不完善。** 主要面向有固定文生图工作流、愿意反馈问题的个人用户。复杂工作流可能漏掉参数、识别错节点，或出现改了参数却没有生效的情况。首次试用请用工作流副本，先出一张图核对结果。不要把它当作多人服务或直接暴露到公网。

[下载 Android APK](https://github.com/Nihailist/ComfyNori/releases/latest) · [网关设置与排错](docs/FRIEND_QUICKSTART.md) · [批量生成与看图](docs/mobile-workflow-tools.md) · [反馈问题](https://github.com/Nihailist/ComfyNori/issues)

## 先选一种用法

| 你想做什么 | 从哪里开始 |
| --- | --- |
| 先看界面 | 安装 APK，选择「跳过连接，先逛逛界面」。演示模式不会真实出图。 |
| 平时从 ComfyUI 网页启动和管理网关 | 按下面的方式 A 安装插件。 |
| 不想改动 ComfyUI 安装目录 | 按方式 B 单独运行网关。 |

安卓端、网关和插件都在**这一个仓库**。两种启动方式共用 `gateway/`，选一种就够了。手机和电脑第一次连接时，请使用同一个可信的家庭局域网。

## 第一次出图

### 1. 准备电脑和手机

- 电脑上已有能正常生成图片的 ComfyUI、模型和自定义节点。先在电脑上完整运行一次目标工作流，保留执行历史。仓库不含模型。
- 手机需要 Android 8.0 或更新版本。从 Release 的 **Assets** 下载以 `.apk` 结尾的文件。当前提供调试签名的试用包，GitHub 自动生成的 Source code 是源码。
- 保持电脑开机，确认电脑上能打开 ComfyUI。下文假设它运行在 `http://127.0.0.1:8188`。手机连接的是网关，默认端口为 **8090**。

### 2A. 随 ComfyUI 启动

在电脑上打开 ComfyUI 的 `custom_nodes` 目录，在该目录的终端执行以下命令。

```bash
git clone https://github.com/Nihailist/ComfyNori.git ComfyNori
```

也可以下载 [Release](https://github.com/Nihailist/ComfyNori/releases/latest) 中的 `ComfyNori-Gateway.zip`，解压后放进 `custom_nodes`。确认文件位置是 `custom_nodes/ComfyNori/__init__.py`，旁边能看到 `web/` 和 `gateway/`。不要只复制 `gateway/`，也不要同时保留两份插件。

重启 ComfyUI，刷新电脑上的网页，点击顶部 **📱 手机连接**。选择局域网监听，端口保留 `8090`，让「允许局域网免 Token」保持关闭。修改后点「保存并重启网关」。弹窗会显示连接码和二维码。

### 2B. 独立运行

将仓库下载到 `custom_nodes` 以外的目录，先启动 ComfyUI。独立网关需要 Python 3.10+ 和 Pillow。

**Windows** 用户可以双击 `gateway/一键启动网关.cmd`。首次运行按提示选择允许同 Wi-Fi 连接、网关端口和电脑上的 ComfyUI 地址。只用 App 时，网页密码可留空。保持窗口开启。

**命令行** 用户可在仓库根目录执行以下命令。Windows PowerShell 请把 `cp` 换成 `Copy-Item`。已有 `.env` 时跳过复制，避免覆盖现有设置。

```bash
python -m pip install -r requirements.txt
cp gateway/.env.example gateway/.env
python gateway/gateway.py
```

在**电脑浏览器**打开 [本机连接页](http://127.0.0.1:8090/connect)，查看二维码和连接码。改过网关端口时，链接也要用新端口。

### 3. 手机连接和验证

1. 用手机相机扫电脑上的二维码，或把完整连接码粘贴到 App，点「连接网关」。手动输入时使用电脑的局域网地址，例如 `http://192.168.1.23:8090`，并填写网关生成的 Token。
2. 打开工作流列表，选择刚在电脑上运行过的工作流。只改一个容易观察的参数，提交一次。
3. 在电脑端确认任务进入队列，再核对手机结果页的图片。若表单缺字段或改动无效，先回电脑端检查节点连接。

## 网关设置速查

插件模式优先用「手机连接」弹窗。独立模式编辑 `gateway/.env`，保存后停止并重新启动网关。更多细节见[配置指南](docs/FRIEND_QUICKSTART.md)。

| 项目 | 试用建议 | 作用 |
| --- | --- | --- |
| `COMFY_URL` | `http://127.0.0.1:8188` | 网关访问 ComfyUI 的地址。插件会读取实际端口。 |
| `GW_HOST` | `0.0.0.0` 或 `127.0.0.1` | 前者监听所有 IPv4 网卡，供局域网直连。后者只允许本机访问。两者都不是手机应填写的电脑 IP。 |
| `GW_PORT` | `8090` | 手机要连接的网关端口。修改后重新扫码。 |
| `GW_LAN_NO_AUTH` | `0` | 要求 App 携带 Token。旧安装还要检查 `app_settings.json` 里的 `lan_no_auth`。 |
| `GW_PASSWORD` | 仅使用 App 时留空 | 网页登录密码。已有配置可能仍生效。它与 App 的 Token 是两种凭据。 |
| `COMFY_OUTPUT_DIR` | 自动发现失败时填写 | 填电脑上实际保存生成结果的目录。 |
| `COMFY_WORKFLOWS_DIR` | 自动发现失败时填写 | 填电脑上的工作流目录。工作流文件和可执行的 API 图有区别。 |

## 能做什么，还有哪些限制

- **工作流与参数**　从可用的执行记录解析模型、提示词、LoRA、采样器和尺寸。可隐藏字段、收藏当前参数。隐藏字段仍参与生成。手机端没有完整的节点编辑器。
- **批量任务**　可按行替换提示词、重复生成和递增种子。一次最多提交 32 个任务，工作流自身的批大小会继续生效。提交中断后先看电脑队列，避免重复提交。
- **进度与恢复**　支持进度通知和部分工作流的实时预览。后台限制、断网以及 ComfyUI 清空历史都可能影响恢复。取消排队任务和多任务并发仍需进一步验证。
- **结果页**　可左右翻图、双指缩放、保存原图和尝试复用参数。图片缺少工作流元数据时可能无法复现。**删除会影响电脑上的原文件。**
- **可选联网功能**　使用云端 AI 写词、翻译、远程标签或灵感图源时，相关文本、标签或请求可能发送到所选服务。请先确认可以分享这些内容。

## 使用边界

网关按个人使用设计。持有连接码的人可能查看图片、提交任务或删除文件。局域网 HTTP 不加密，请限制在可信网络内使用。不要公开连接码、二维码、Token、配置文件或未打码日志。请勿将 8188 或 8090 直接映射到互联网。

## 更新和开发

旧内测仓库已保留为私有历史。使用旧克隆的用户请先备份修改和凭据，在新目录重新克隆，逐项迁移。不要把旧提交合并进公开仓库。

在通过 Git 安装的目录运行 `git status`。确认没有需要保留的本地改动后，用 `git pull --ff-only` 更新。插件模式重启 ComfyUI，独立模式重启网关。更新前备份个人配置及预设，避免用整份源码覆盖修改过的网关。

- `android/` 包含 Kotlin 和 Jetpack Compose 客户端。使用 JDK 17、Android SDK 35，在该目录执行 `./gradlew assembleDebug`，Windows 用 `.\gradlew.bat assembleDebug`。自行构建的签名可能与发布包不同。
- `gateway/` 包含 Python 服务和独立启动脚本。根目录的 `__init__.py` 与 `web/` 负责 ComfyUI 插件接入。Windows 下执行 `.\scripts\package-gateway.ps1` 可从当前提交生成精简网关压缩包。
- [接口说明](docs/api-v1.md) · [使用说明](docs/mobile-workflow-tools.md)

反馈时请说明手机型号、Android 版本、ComfyUI 版本、网关启动方式、工作流类型，以及哪一步与预期不同。若能提供脱敏后的最小工作流或截图，会更容易复现。
