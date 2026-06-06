#!/usr/bin/env bash
# 离线包：只含运行时（dist/ + bin/ + tool.yaml + config 模板）
set -euo pipefail

DEV_ROOT="$(cd "$(dirname "$0")" && pwd)"
TOOL_ROOT="$(cd "$DEV_ROOT/.." && pwd)"

if [ ! -f "$TOOL_ROOT/dist/cli.bundle.cjs" ]; then
  echo "未找到 dist/cli.bundle.cjs，先执行: cd dev && npm install && npm run build:bundle" >&2
  exit 1
fi

STAMP="$(date +%Y%m%d)"
OUT="$TOOL_ROOT/system_mail-offline-node-${STAMP}.tar.gz"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
PKG="$TMP/system_mail"
mkdir -p "$PKG/bin" "$PKG/dist" "$PKG/config"

cp "$TOOL_ROOT/tool.yaml" "$PKG/"
cp "$TOOL_ROOT/bin/system-mail-cli" "$PKG/bin/"
cp "$TOOL_ROOT/dist/cli.bundle.cjs" "$PKG/dist/"
chmod +x "$PKG/bin/system-mail-cli"

if [ -f "$TOOL_ROOT/config/email.example.yaml" ]; then
  cp "$TOOL_ROOT/config/email.example.yaml" "$PKG/config/"
fi

tar czf "$OUT" -C "$TMP" system_mail
echo "已生成: $OUT ($(du -h "$OUT" | awk '{print $1}'))"
echo
echo "服务器需要: Node.js 18+"
echo "解压后（运行时）:"
echo "  system_mail/"
echo "    tool.yaml"
echo "    bin/system-mail-cli"
echo "    dist/cli.bundle.cjs"
echo "    config/email.yaml"
echo
echo "验证: bin/system-mail-cli list --json"
