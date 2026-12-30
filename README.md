# ComfyNori

用 Android 手机控制电脑上的 ComfyUI。选一个平时用的工作流，在手机上改提示词、调 LoRA、提交任务，再左右滑动查看生成的图片。**电脑负责出图，手机不用装模型。**

> **早期试用版** · 功能还不完善，复杂工作流可能缺少参数或修改不生效。建议先用工作流副本生成一张图，确认结果符合预期后再批量生成。

## 下载

| 设备 | 安装包 | 要求 |
| --- | --- | --- |
| 手机 | [ComfyNori 安卓版 APK](https://github.com/Nihailist/ComfyNori/releases/download/v0.6.5/ComfyNori-v0.6.5-debug.apk) | Android 8.0 及以上，当前为调试版 |
| 电脑 | [ComfyNori 网关 ZIP](https://github.com/Nihailist/ComfyNori/releases/download/v0.6.5/ComfyNori-Gateway.zip) | 已安装 ComfyUI，能正常出图 |

只想看看界面？安装 APK 后选择「跳过连接，先逛逛界面」，即可离线体验。

## 第一次出图

### 1. 在电脑上安装网关

网关负责把手机上的操作转发给 ComfyUI。推荐把它作为插件安装，之后启动 ComfyUI 就会一起启动网关。

1. 解压网关 ZIP，把里面的 `ComfyNori` 文件夹放进 `ComfyUI/custom_nodes/`。
2. 确认能找到 `ComfyUI/custom_nodes/ComfyNori/__init__.py`。
3. 重启 ComfyUI，刷新网页，在电脑上运行一次你想用的工作流。

<details>
<summary>不想安装插件？也可以单独启动网关</summary>

将网关 ZIP 解压到 `custom_nodes` 以外的目录。先启动 ComfyUI，再双击 `gateway/一键启动网关.cmd`（Windows）。首次运行需要 Python 3.10 及以上版本，脚本会检查并尝试安装 Pillow。

按提示允许同 Wi-Fi 连接，默认网关端口为 `8090`。保持窗口开启，在电脑上打开 [连接页](http://127.0.0.1:8090/connect) 获取二维码，直接进入第 3 步。

其他系统可在解压后的 `ComfyNori` 目录依次运行以下命令，随后在电脑上打开上面的连接页。

```bash
python3 -m pip install -r requirements.txt
python3 gateway/gateway.py
```

两种方式选一种即可。需要改端口或目录时，请参阅[独立运行指南](docs/FRIEND_QUICKSTART.md#独立模式)。

</details>

### 2. 在电脑上设置连接

让手机和电脑连到同一个可信的家庭局域网。点击 ComfyUI 网页顶部的 **📱 手机连接**，按下表设置。

| 设置项 | 建议值 |
| --- | --- |
| 监听地址 | 局域网直连 `0.0.0.0` |
| 网关端口 | `8090` |
| 允许局域网免 Token | 关闭，扫码会自动填入令牌 |
| 网页密码、外部隧道地址 | 只用手机 App 在家连接时可留空 |

点击 **保存并重启网关**，打开局域网二维码。

### 3. 在手机上生成图片

1. 用手机相机扫码，或把电脑显示的完整连接码粘贴到 App，点 **连接网关**。
2. 选择刚在电脑上运行过的工作流，改一句提示词，点击生成。
3. 在结果页点开图片，左右滑动切换，双击放大或复原。

## 常见问题

**手机连不上？** 手动连接时请填电脑的局域网地址，例如 `http://192.168.1.23:8090`，把示例 IP 换成你电脑的 IP。手机连接网关端口 `8090`，ComfyUI 默认端口 `8188` 留给电脑使用。

**提示 401？** 重新扫码或复制完整连接码，保留 `#` 后面的 Token。即使 App 提示可留空，新网关默认也需要令牌。

**看不到工作流？** 确认电脑上已成功生成过图片，保留执行历史，再刷新手机上的工作流列表。

> 请勿分享二维码、连接码或带有令牌的截图，也不要将网关直接开放到公网。手机相册里的删除操作会删除电脑上的原文件。

[网关设置与排错](docs/FRIEND_QUICKSTART.md) · [参数收藏、批量生成与看图](docs/mobile-workflow-tools.md) · [全部版本](https://github.com/Nihailist/ComfyNori/releases) · [反馈问题](https://github.com/Nihailist/ComfyNori/issues)
