# Export the committed plugin from this repository without local settings.
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$files = @(
    "__init__.py", "requirements.txt", "README.md", "web/comfy_mobile_connect.js",
    "docs/FRIEND_QUICKSTART.md", "docs/api-v1.md", "docs/mobile-workflow-tools.md",
    "gateway/.env.example", "gateway/ai_assist.py", "gateway/api_v1.py",
    "gateway/builtin_tags.json", "gateway/config.py", "gateway/danbooru_auth.example.json",
    "gateway/gallery.py", "gateway/gateway.py", "gateway/mobile.html",
    "gateway/mobile.py", "gateway/monitor.py", "gateway/qr_svg.py",
    "gateway/tags.py", "gateway/zh_tags.py", "gateway/一键启动网关.cmd"
)
$zip = Join-Path $root "ComfyNori-Gateway.zip"
git -C $root archive --format=zip --prefix=ComfyNori/ --output=$zip HEAD -- $files
if ($LASTEXITCODE -ne 0) { throw "Could not export gateway from HEAD." }
Write-Output $zip
