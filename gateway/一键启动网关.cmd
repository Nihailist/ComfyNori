@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion
title ComfyNori Gateway
cd /d "%~dp0"

echo ==============================================================
echo   ComfyNori 手机网关 - 一键启动
echo ==============================================================
echo.

:: 1. 自动查找可用的 Python
set "PY="
python -c "import sys; sys.exit(sys.version_info < (3,10))" >nul 2>nul && set "PY=python"
if not defined PY (
    py -3 -c "import sys; sys.exit(sys.version_info < (3,10))" >nul 2>nul && set "PY=py -3"
)
if not defined PY (
    for %%P in (
        "%~dp0..\python_embeded\python.exe"
        "%~dp0..\..\python_embeded\python.exe"
        "%LOCALAPPDATA%\Programs\Python\Python312\python.exe"
        "%LOCALAPPDATA%\Programs\Python\Python311\python.exe"
        "%LOCALAPPDATA%\Programs\Python\Python310\python.exe"
    ) do (
        if not defined PY if exist %%P set PY=%%P
    )
)
if not defined PY (
    echo [错误] 未检测到 Python 3。请先安装 Python 3.10+ 或将其加入 PATH。
    echo 下载地址: https://www.python.org/downloads/
    pause
    exit /b 1
)

:: 2. 检查 Pillow 依赖
%PY% -c "import PIL" >nul 2>nul
if errorlevel 1 (
    echo [提示] 正在安装唯一依赖 Pillow（用于生成相册缩略图）...
    %PY% -m pip install -q Pillow
    if errorlevel 1 (
        echo [警告] Pillow 安装失败，请手动执行: pip install Pillow
    )
)

:: 3. 首次运行向导：若不存在 .env，交互式创建
if not exist "%~dp0.env" (
    echo [首次运行配置] 未找到 .env，下面 4 步帮您快速生成配置：
    echo.
    set /p "INPUT_HOST=1. 允许同 Wi-Fi 手机直连？回车默认是 (0.0.0.0)，输入 n 则仅本机: "
    if /i "!INPUT_HOST!"=="n" (
        set "GW_HOST=127.0.0.1"
    ) else (
        set "GW_HOST=0.0.0.0"
    )

    set /p "INPUT_PORT=2. 网关端口（直接回车默认 8090）: "
    if "!INPUT_PORT!"=="" set "INPUT_PORT=8090"

    set /p "INPUT_COMFY=3. 本机 ComfyUI 地址（直接回车默认 http://127.0.0.1:8188）: "
    if "!INPUT_COMFY!"=="" set "INPUT_COMFY=http://127.0.0.1:8188"

    set "INPUT_PWD="
    set /p "INPUT_PWD=4. 手机浏览器网页版登录密码（可选，回车关闭密码登录）: "


    (
        echo # 由一键启动脚本自动生成，可随时用记事本修改
        echo GW_HOST=!GW_HOST!
        echo GW_PORT=!INPUT_PORT!
        echo GW_PASSWORD=!INPUT_PWD!
        echo GW_LAN_NO_AUTH=0
        echo COMFY_URL=!INPUT_COMFY!
        echo # 可选：若未能自动识别 ComfyUI 目录，取消下行注释并填入 ComfyUI 路径
        echo # COMFY_DIR=D:\ComfyUI
        echo ARTIST_TAG_PREFIX=auto
        echo ALLOW_REMOTE=1
        echo SAFEBOORU_FALLBACK=1
    ) > "%~dp0.env"
    echo.
    echo [完成] 已写入 gateway\.env
    echo.
)

echo 正在启动网关...（保持此窗口开启即可，按 Ctrl+C 可停止）
echo.
%PY% gateway.py

echo.
echo 网关已退出，按任意键关闭窗口...
pause >nul
