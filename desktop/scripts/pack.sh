#!/bin/bash
#
# pack.sh — AgentRT Desktop 一键打包脚本
#
# 用法:
#   ./scripts/pack.sh [平台] [选项...]
#
# 平台:
#   mac-arm64     macOS ARM (M1/M2/M3/M4)
#   mac-x64       macOS Intel
#   mac           自动检测当前 Mac 架构
#   win-x64       Windows 64位
#   linux-x64     Linux 64位
#   linux-arm64   Linux ARM64
#   all           打包所有平台（需要交叉编译环境）
#
# 选项:
#   --skip-jre       跳过 JRE 下载（假设已手动放置或不需要本地模式）
#   --skip-chatmsg   跳过 chatmsg 构建（假设已手动放置）
#   --skip-jar       跳过 JAR 复制（假设已手动放置）
#   --skip-install   跳过 npm install（假设依赖已安装）
#   --dev            开发打包（不包含 JRE，仅远程模式可用）
#   --local-jdk <path> 使用本地 JDK 代替下载（如 --local-jdk /Users/x/program/jdk17）
#   --sign           启用 macOS 签名（需要 APPLE_SIGN_IDENTITY_HASH 环境变量）
#
# 示例:
#   ./scripts/pack.sh mac              # Mac 当前架构，全量打包
#   ./scripts/pack.sh mac --dev        # Mac 开发包（无 JRE）
#   ./scripts/pack.sh win-x64          # Windows 打包
#   ./scripts/pack.sh mac-arm64 --skip-jre  # Mac ARM，跳过 JRE
#   ./scripts/pack.sh mac --local-jdk /Users/x/program/jdk17  # 使用本地 JDK
#   ./scripts/pack.sh mac --sign       # Mac 签名打包
#

set -e

# ── 颜色输出 ──────────────────────────────────────────────────────────────

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[0;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

info()  { echo -e "${BLUE}[INFO]${NC} $1"; }
ok()    { echo -e "${GREEN}[OK]${NC} $1"; }
warn()  { echo -e "${YELLOW}[WARN]${NC} $1"; }
err()   { echo -e "${RED}[ERROR]${NC} $1"; }

# ── 路径 ───────────────────────────────────────────────────────────────────

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
DESKTOP_DIR="$(dirname "$SCRIPT_DIR")"
PROJECT_DIR="$(dirname "$DESKTOP_DIR")"
CHATMSG_DIR="$PROJECT_DIR/chatmsg"
AGT2JAVA_DIR="$PROJECT_DIR/agt2java"
RESOURCES_DIR="$DESKTOP_DIR/resources"

# ── 参数解析 ─────────────────────────────────────────────────────────────

PLATFORM=""
SKIP_JRE=false
SKIP_CHATMSG=false
SKIP_JAR=false
SKIP_INSTALL=false
DEV_MODE=false
LOCAL_JDK_PATH=""
SIGN=false

# 解析参数 — --local-jdk 需要捕获下一个参数作为路径
PREV_ARG=""
for arg in "$@"; do
  if [ "$PREV_ARG" = "--local-jdk" ]; then
    LOCAL_JDK_PATH="$arg"
    PREV_ARG=""
    continue
  fi

  case "$arg" in
    --skip-jre)     SKIP_JRE=true;     ;;
    --skip-chatmsg) SKIP_CHATMSG=true;  ;;
    --skip-jar)     SKIP_JAR=true;      ;;
    --skip-install) SKIP_INSTALL=true;  ;;
    --dev)          DEV_MODE=true;      ;;
    --local-jdk)    PREV_ARG="--local-jdk"; continue ;;  # 下一个参数是路径，跳过后续重置
    --sign)         SIGN=true;          ;;
    mac-arm64|mac-x64|mac|win-x64|win|linux-x64|linux-arm64|linux|all)
      PLATFORM="$arg"; ;;
    *)
      err "未知参数: $arg"
      echo "用法: $0 [平台] [选项...]"
      echo "平台: mac-arm64 | mac-x64 | mac | win-x64 | linux-x64 | linux-arm64 | all"
      echo "选项: --skip-jre | --skip-chatmsg | --skip-jar | --skip-install | --dev | --local-jdk <path> | --sign"
      exit 1 ;;
  esac
  PREV_ARG=""
done

# ── 平台解析 ─────────────────────────────────────────────────────────────

# 自动检测当前平台
if [ -z "$PLATFORM" ]; then
  ARCH=$(uname -m)
  OS=$(uname -s)
  if [ "$OS" = "Darwin" ]; then
    if [ "$ARCH" = "arm64" ]; then PLATFORM="mac-arm64"; else PLATFORM="mac-x64"; fi
  elif [ "$OS" = "Linux" ]; then
    if [ "$ARCH" = "aarch64" ]; then PLATFORM="linux-arm64"; else PLATFORM="linux-x64"; fi
  elif [[ "$OS" == MINGW* ]] || [[ "$OS" == CYGWIN* ]]; then
    PLATFORM="win-x64"
  else
    err "无法检测平台: OS=$OS, ARCH=$ARCH"
    exit 1
  fi
  info "自动检测平台: $PLATFORM"
fi

# mac → 自动检测架构
if [ "$PLATFORM" = "mac" ]; then
  ARCH=$(uname -m)
  if [ "$ARCH" = "arm64" ]; then PLATFORM="mac-arm64"; else PLATFORM="mac-x64"; fi
fi

# win → win-x64
if [ "$PLATFORM" = "win" ]; then PLATFORM="win-x64"; fi

# linux → linux-x64
if [ "$PLATFORM" = "linux" ]; then
  ARCH=$(uname -m)
  if [ "$ARCH" = "aarch64" ]; then PLATFORM="linux-arm64"; else PLATFORM="linux-x64"; fi
fi

# 映射到 JRE 平台名和 Forge make 平台
case "$PLATFORM" in
  mac-arm64)  JRE_PLATFORM="mac-arm64";  FORGE_PLATFORM="darwin"; FORGE_ARCH="arm64"; ;;
  mac-x64)    JRE_PLATFORM="mac-x64";    FORGE_PLATFORM="darwin"; FORGE_ARCH="x64";   ;;
  win-x64)    JRE_PLATFORM="win-x64";    FORGE_PLATFORM="win32";  FORGE_ARCH="x64";   ;;
  linux-x64)  JRE_PLATFORM="linux-x64";  FORGE_PLATFORM="linux";  FORGE_ARCH="x64";   ;;
  linux-arm64) JRE_PLATFORM="linux-arm64"; FORGE_PLATFORM="linux"; FORGE_ARCH="arm64"; ;;
  all)        JRE_PLATFORM="";           FORGE_PLATFORM="";        FORGE_ARCH="";       ;;
  *)          err "不支持的平台: $PLATFORM"; exit 1 ;;
esac

info "╔══════════════════════════════════════════╗"
info "║  AgentRT Desktop 一键打包               ║"
info "╚══════════════════════════════════════════╝"
info "平台:       $PLATFORM"
info "开发模式:   $DEV_MODE"
info "跳过 JRE:   $SKIP_JRE"
info "本地 JDK:   ${LOCAL_JDK_PATH:-无}"
info "跳过 chatmsg: $SKIP_CHATMSG"
info "跳过 JAR:   $SKIP_JAR"
info "签名:       $SIGN"
echo ""

# ── Step 0: 前置检查 ────────────────────────────────────────────────────

info "Step 0: 前置检查..."

# 检查 Node.js
if ! command -v node &> /dev/null; then
  err "Node.js 未安装"
  exit 1
fi
ok "Node.js: $(node --version)"

# 检查 Java（仅本地模式需要）
if [ "$DEV_MODE" = false ] && [ "$SKIP_JRE" = false ]; then
  if ! command -v java &> /dev/null; then
    warn "Java 未安装 — 打包仍可进行，但需要通过 bundle-jre.sh 嵌入 JRE"
  else
    ok "Java: $(java -version 2>&1 | head -1)"
  fi
fi

# 检查 chatmsg 目录
if [ "$SKIP_CHATMSG" = false ]; then
  if [ ! -d "$CHATMSG_DIR" ]; then
    err "chatmsg 目录不存在: $CHATMSG_DIR"
    exit 1
  fi
  ok "chatmsg 目录存在"
fi

# 检查 agt2java 目录
if [ "$SKIP_JAR" = false ]; then
  if [ ! -d "$AGT2JAVA_DIR" ]; then
    err "agt2java 目录不存在: $AGT2JAVA_DIR"
    exit 1
  fi
  ok "agt2java 目录存在"
fi

# 检查 macOS 签名环境变量
if [ "$SIGN" = true ]; then
  if [ -z "$APPLE_SIGN_IDENTITY_HASH" ]; then
    err "macOS 签名需要 APPLE_SIGN_IDENTITY_HASH 环境变量"
    err "  在 Keychain Access 中查找 'Developer ID Application' 证书的 SHA-1 hash"
    err "  例: export APPLE_SIGN_IDENTITY_HASH=ABC123DEF456..."
    exit 1
  fi
  ok "签名身份已设置: APPLE_SIGN_IDENTITY_HASH"

  if [ -z "$APPLE_ID" ] || [ -z "$APPLE_APP_SPECIFIC_PASSWORD" ] || [ -z "$APPLE_TEAM_ID" ]; then
    err "macOS 公证需要以下环境变量:"
    err "  APPLE_ID          — Apple ID (邮箱)"
    err "  APPLE_APP_SPECIFIC_PASSWORD — App-Specific Password (https://appleid.apple.com > 安全 > App 专用密码)"
    err "  APPLE_TEAM_ID     — Developer Portal Team ID (https://developer.apple.com/account)"
    exit 1
  fi
  ok "公证凭证已设置: APPLE_ID, APPLE_TEAM_ID"
fi

echo ""

# ── Step 1: npm install ─────────────────────────────────────────────────

if [ "$SKIP_INSTALL" = false ]; then
  info "Step 1: 安装依赖..."
  cd "$DESKTOP_DIR"
  npm install 2>&1 | tail -1
  ok "依赖安装完成"
else
  info "Step 1: 跳过 npm install"
fi

echo ""

# ── Step 2: 构建 agt2java fat JAR ──────────────────────────────────────

if [ "$SKIP_JAR" = false ]; then
  info "Step 2: 构建 agt2java fat JAR..."

  cd "$AGT2JAVA_DIR"

  # 检查是否已有 fat JAR
  JAR_FILE=$(find target/ -name "agentrt-*-exec.jar" -type f 2>/dev/null | head -1)

  if [ -n "$JAR_FILE" ]; then
    # 智能缓存：比较源码最新修改时间 vs JAR 修改时间
    JAR_MTIME=$(stat -f %m "$JAR_FILE" 2>/dev/null || stat -c %Y "$JAR_FILE" 2>/dev/null)
    SRC_NEWEST=$(find src/ -type f -newer "$JAR_FILE" -print -quit 2>/dev/null)

    if [ -n "$SRC_NEWEST" ]; then
      warn "源码已更新（$(stat -f %Sm -t '%Y-%m-%d %H:%M' "$SRC_NEWEST" 2>/dev/null || stat -c %y "$SRC_NEWEST" 2>/dev/null)），重新构建 JAR..."
      mvn clean package -DskipTests 2>&1 | tail -5
      JAR_FILE=$(find target/ -name "agentrt-*-exec.jar" -type f 2>/dev/null | head -1)
      if [ -z "$JAR_FILE" ]; then
        err "fat JAR 构建失败"
        exit 1
      fi
      ok "fat JAR 重新构建完成: $JAR_FILE"
    else
      ok "fat JAR 已存在且源码无变更: $JAR_FILE ($(du -sh "$JAR_FILE" | cut -f1))"
    fi
  else
    info "执行 mvn clean package..."
    mvn clean package -DskipTests 2>&1 | tail -5
    JAR_FILE=$(find target/ -name "agentrt-*-exec.jar" -type f 2>/dev/null | head -1)
    if [ -z "$JAR_FILE" ]; then
      err "fat JAR 构建失败"
      exit 1
    fi
    ok "fat JAR 构建完成: $JAR_FILE"
  fi

  # 复制到 resources/backend/
  mkdir -p "$RESOURCES_DIR/backend"
  cp "$JAR_FILE" "$RESOURCES_DIR/backend/agentrt-exec.jar"
  ok "JAR 复制到 resources/backend/agentrt-exec.jar"
else
  # 检查 JAR 是否已手动放置
  if [ ! -f "$RESOURCES_DIR/backend/agentrt-exec.jar" ]; then
    err "resources/backend/agentrt-exec.jar 不存在！"
    err "请手动放置 JAR 或去掉 --skip-jar 参数"
    exit 1
  fi
  info "Step 2: 跳过 JAR 构建（已手动放置）"
fi

echo ""

# ── Step 3: 构建 chatmsg SPA ──────────────────────────────────────────

if [ "$SKIP_CHATMSG" = false ]; then
  info "Step 3: 构建 chatmsg SPA..."

  cd "$CHATMSG_DIR"

  # 安装 chatmsg 依赖
  if [ ! -d "node_modules" ]; then
    info "安装 chatmsg 依赖..."
    npm install 2>&1 | tail -1
  fi

  # 构建 SPA（不是 library 模式）
  info "执行 npm run build (SPA 模式)..."
  npm run build 2>&1 | tail -5

  # 复制到 resources/chatmsg/
  mkdir -p "$RESOURCES_DIR/chatmsg"
  rm -rf "$RESOURCES_DIR/chatmsg"/*

  if [ -f "$CHATMSG_DIR/dist/index.html" ]; then
    cp -r "$CHATMSG_DIR/dist/"* "$RESOURCES_DIR/chatmsg/"
    ok "chatmsg SPA 复制到 resources/chatmsg/"
    ok "大小: $(du -sh "$RESOURCES_DIR/chatmsg" | cut -f1)"
  else
    err "chatmsg SPA 构建失败 — dist/index.html 不存在"
    exit 1
  fi
else
  if [ ! -f "$RESOURCES_DIR/chatmsg/index.html" ]; then
    err "resources/chatmsg/index.html 不存在！"
    err "请手动放置 chatmsg SPA 或去掉 --skip-chatmsg 参数"
    exit 1
  fi
  info "Step 3: 跳过 chatmsg 构建（已手动放置）"
fi

echo ""

# ── Step 4: 下载 JRE ──────────────────────────────────────────────────

if [ "$DEV_MODE" = false ] && [ "$SKIP_JRE" = false ]; then
  if [ -n "$LOCAL_JDK_PATH" ]; then
    info "Step 4: 使用本地 JDK 嵌入 JRE..."
  else
    info "Step 4: 下载并嵌入 JRE..."
  fi

  cd "$DESKTOP_DIR"

  if [ "$PLATFORM" = "all" ]; then
    # 打包所有平台 — local-jdk 仅适用于当前架构，其他平台仍需下载
    if [ -n "$LOCAL_JDK_PATH" ]; then
      warn "打包所有平台时，--local-jdk 仅用于当前平台，其他平台仍需下载 JRE"
      info "嵌入本地 JDK for $JRE_PLATFORM..."
      ./scripts/bundle-jre.sh "$JRE_PLATFORM" --local-jdk "$LOCAL_JDK_PATH"
      for p in mac-arm64 mac-x64 win-x64 linux-x64 linux-arm64; do
        if [ "$p" != "$JRE_PLATFORM" ]; then
          info "下载 JRE for $p..."
          ./scripts/bundle-jre.sh "$p"
        fi
      done
    else
      for p in mac-arm64 mac-x64 win-x64 linux-x64 linux-arm64; do
        info "下载 JRE for $p..."
        ./scripts/bundle-jre.sh "$p"
      done
    fi
  else
    if [ -n "$LOCAL_JDK_PATH" ]; then
      ./scripts/bundle-jre.sh "$JRE_PLATFORM" --local-jdk "$LOCAL_JDK_PATH"
    else
      ./scripts/bundle-jre.sh "$JRE_PLATFORM"
    fi
  fi

  ok "JRE 嵌入完成"
else
  if [ "$DEV_MODE" = true ]; then
    info "Step 4: 跳过 JRE（开发模式 — 仅远程模式可用）"
  else
    info "Step 4: 跳过 JRE（--skip-jre）"
  fi
fi

echo ""

# ── Step 5: 资源汇总 ──────────────────────────────────────────────────

info "Step 5: 资源汇总..."

cd "$DESKTOP_DIR"

echo "┌─────────────────────────────────────┐"
echo "│ 打包资源清单                         │"
echo "├─────────────────────────────────────┤"

# JAR
if [ -f "resources/backend/agentrt-exec.jar" ]; then
  echo "│ JAR:  ✅ $(du -sh resources/backend/agentrt-exec.jar | cut -f1)"
else
  echo "│ JAR:  ❌ 未放置"
fi

# JRE
JRE_BIN=""
case "$PLATFORM" in
  mac-arm64|mac-x64) JRE_BIN="resources/backend/jre/bin/java"; ;;
  win-x64)           JRE_BIN="resources/backend/jre/bin/java.exe"; ;;
  linux-x64|linux-arm64) JRE_BIN="resources/backend/jre/bin/java"; ;;
  all) JRE_BIN="resources/backend/jre/bin/java"; ;;
esac
if [ -n "$JRE_BIN" ] && [ -f "$JRE_BIN" ]; then
  echo "│ JRE:  ✅ $(du -sh resources/backend/jre | cut -f1)"
elif [ "$DEV_MODE" = true ]; then
  echo "│ JRE:  ⏭ 开发模式跳过"
elif [ "$SKIP_JRE" = true ]; then
  echo "│ JRE:  ⏭ 手动跳过"
else
  echo "│ JRE:  ❌ 未放置"
fi

# chatmsg
if [ -f "resources/chatmsg/index.html" ]; then
  echo "│ chatmsg: ✅ $(du -sh resources/chatmsg | cut -f1)"
else
  echo "│ chatmsg: ❌ 未放置"
fi

# static (tray icons)
if [ -f "resources/static/tray-16.png" ]; then
  echo "│ static:  ✅ $(du -sh resources/static | cut -f1)"
else
  echo "│ static:  ❌ 未放置"
fi

echo "└─────────────────────────────────────┘"

# 检查关键资源
MISSING=false
if [ ! -f "resources/backend/agentrt-exec.jar" ]; then MISSING=true; fi
if [ ! -f "resources/chatmsg/index.html" ]; then MISSING=true; fi
if [ "$DEV_MODE" = false ] && [ "$SKIP_JRE" = false ] && [ ! -f "$JRE_BIN" ]; then MISSING=true; fi

if [ "$MISSING" = true ]; then
  err "关键资源缺失，无法打包！"
  exit 1
fi

echo ""

# ── Step 6: Electron Forge 打包 ──────────────────────────────────────

info "Step 6: Electron Forge 打包..."

cd "$DESKTOP_DIR"

# 构建主进程和 preload
info "编译主进程 + preload..."
# Forge 的 make 命令会自动编译，无需单独步骤

if [ "$PLATFORM" = "all" ]; then
  # 打包所有平台
  info "打包所有平台..."

  info "打包 macOS ARM..."
  npm run make:mac -- --arch=arm64 2>&1 | tail -5

  info "打包 macOS Intel..."
  npm run make:mac -- --arch=x64 2>&1 | tail -5

  info "打包 Windows..."
  npm run make:win 2>&1 | tail -5

  info "打包 Linux x64..."
  npm run make:linux -- --arch=x64 2>&1 | tail -5

  info "打包 Linux ARM64..."
  npm run make:linux -- --arch=arm64 2>&1 | tail -5
else
  # 打包单个平台
  MAKE_CMD=""
  case "$PLATFORM" in
    mac-arm64)  MAKE_CMD="make:mac -- --arch=arm64"; ;;
    mac-x64)    MAKE_CMD="make:mac -- --arch=x64";   ;;
    win-x64)    MAKE_CMD="make:win";                   ;;
    linux-x64)  MAKE_CMD="make:linux -- --arch=x64";  ;;
    linux-arm64) MAKE_CMD="make:linux -- --arch=arm64"; ;;
  esac

  info "执行 npm run $MAKE_CMD..."
  npm run $MAKE_CMD 2>&1 | tail -10
fi

echo ""

# ── Step 7: 产物报告 ──────────────────────────────────────────────────

info "Step 7: 打包产物报告..."

cd "$DESKTOP_DIR"

if [ -d "out" ]; then
  echo "┌─────────────────────────────────────────────┐"
  echo "│ 打包产物                                     │"
  echo "├─────────────────────────────────────────────┤"

  # 列出 make 产物
  if [ -d "out/make" ]; then
    find out/make -type f \( -name "*.dmg" -o -name "*.exe" -o -name "*.AppImage" -o -name "*.deb" -o -name "*.nupkg" -o -name "*.msi" \) 2>/dev/null | while read f; do
      echo "│ $(du -sh "$f" | cut -f1)  $(basename "$f")"
    done
  fi

  # 列出 package 产物
  find out -maxdepth 2 -type d -name "*.app" 2>/dev/null | while read f; do
    echo "│ $(du -sh "$f" | cut -f1)  $(basename "$f")"
  done

  echo "└─────────────────────────────────────────────┘"

  ok "打包完成！"
else
  err "打包失败 — out/ 目录不存在"
  exit 1
fi

echo ""
info "╔══════════════════════════════════════════╗"
info "║  打包完成！                              ║"
info "╚══════════════════════════════════════════╝"
echo ""
info "产物目录: $DESKTOP_DIR/out/"
echo ""

# macOS 签名/公证提示
if [[ "$PLATFORM" == mac-* ]]; then
  if [ "$SIGN" = true ]; then
    ok "此 .app 已签名 + 公证，可直接分发到其他 Mac"
  else
    warn "此 .app 未签名/公证，在其他 Mac 上打开时 Gatekeeper 会报'文件已损坏'"
    warn "收件人需执行以下命令绕过 Gatekeeper:"
    echo ""
    echo "  xattr -cr /path/to/agentrt-desktop.app"
    echo ""
    warn "正式分发请使用 --sign 参数并设置 Apple Developer 环境变量:"
    echo ""
    echo "  export APPLE_SIGN_IDENTITY_HASH=<SHA1>"
    echo "  export APPLE_ID=<apple-id-email>"
    echo "  export APPLE_APP_SPECIFIC_PASSWORD=<app-specific-password>"
    echo "  export APPLE_TEAM_ID=<team-id>"
    echo "  ./scripts/pack.sh mac --sign"
    echo ""
  fi
fi

info "运行打包后的应用:"
case "$PLATFORM" in
  mac-arm64|mac-x64)
    echo "  open $DESKTOP_DIR/out/agentrt-desktop-darwin-*/agentrt-desktop.app"
    ;;
  win-x64)
    echo "  $DESKTOP_DIR/out/agentrt-desktop-win32-x64/agentrt-desktop.exe"
    ;;
  linux-*)
    echo "  $DESKTOP_DIR/out/agentrt-desktop-linux-*/agentrt-desktop"
    ;;
esac
