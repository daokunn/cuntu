@echo off
chcp 65001 >nul
title 寸图 - 推送到 GitHub
cd /d "%~dp0"

echo ============================================
echo   寸图 - 推送到 GitHub
echo ============================================
echo.
echo 仓库地址：https://github.com/daokunn/cuntu
echo.

git rev-parse --is-inside-work-tree >nul 2>&1
if errorlevel 1 (
  echo [错误] 当前目录不是 Git 仓库。
  pause
  exit /b 1
)

rem 若尚未关联远程仓库则添加
git remote get-url origin >nul 2>&1
if errorlevel 1 (
  git remote add origin https://github.com/daokunn/cuntu.git
  echo [信息] 已关联远程仓库 origin
)

echo.
echo [步骤 1/2] 拉取远程（若仓库为空可跳过报错）
git branch -M main

echo.
echo [步骤 2/2] 推送到 GitHub
echo 首次推送会弹出 GitHub 登录窗口，请用 daokunn 账号登录授权。
echo.
git push -u origin main

if errorlevel 1 (
  echo.
  echo [提示] 推送失败，常见原因：
  echo   1. 仓库 cuntu 还没创建 —— 请先到 https://github.com/new 创建一个空仓库
  echo      （不要勾选 README / LICENSE，保持完全空白）
  echo   2. 未登录 GitHub —— 弹窗中用 daokunn 账号登录即可
  echo   3. 若使用私人令牌，在弹窗用户名填 daokunn、密码填 Personal Access Token
) else (
  echo.
  echo [成功] 已推送：https://github.com/daokunn/cuntu
)

echo.
pause
