#!/usr/bin/env bash
# 将依赖打进 ../dist/cli.bundle.cjs（运行时目录）
set -euo pipefail

DEV_ROOT="$(cd "$(dirname "$0")" && pwd)"
TOOL_ROOT="$(cd "$DEV_ROOT/.." && pwd)"
cd "$DEV_ROOT"

if [ ! -d node_modules/esbuild ]; then
  echo "先安装构建依赖: cd dev && npm install" >&2
  exit 1
fi

mkdir -p "$TOOL_ROOT/dist"

npx esbuild scripts/cli.js \
  --bundle \
  --platform=node \
  --format=cjs \
  --outfile="$TOOL_ROOT/dist/cli.bundle.cjs" \
  --external:fs \
  --external:path \
  --external:os \
  --external:crypto \
  --external:stream \
  --external:net \
  --external:tls \
  --external:dns \
  --external:util \
  --external:events \
  --external:buffer \
  --external:url \
  --external:zlib \
  --external:http \
  --external:https \
  --external:child_process

chmod +x "$TOOL_ROOT/bin/system-mail-cli" 2>/dev/null || true
echo "已生成 dist/cli.bundle.cjs ($(du -h "$TOOL_ROOT/dist/cli.bundle.cjs" | awk '{print $1}'))"
echo "自测: bin/system-mail-cli list --json"
"$TOOL_ROOT/bin/system-mail-cli" list --json
