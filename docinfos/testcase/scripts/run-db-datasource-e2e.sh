#!/usr/bin/env bash
# DB 数据源 UI/API E2E smoke（chatmsg :3700 + agt2java :5700）
# 用法: ./run-db-datasource-e2e.sh [directory]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
DIR="${1:-/Users/admin/Documents/agentrt/agentrt/dgspace/wspace}"
enc_dir=$(python3 -c "import urllib.parse; print(urllib.parse.quote('''$DIR'''))")

pass=0
fail=0

ok() { echo "  ✅ $1"; pass=$((pass + 1)); }
bad() { echo "  ❌ $1"; fail=$((fail + 1)); }

echo "=== DB Datasource E2E Smoke ==="
echo "directory: $DIR"

if curl -sf "http://127.0.0.1:3700/" >/dev/null 2>&1; then
  ok "chatmsg@3700 可达"
else
  bad "chatmsg@3700 不可达 — 请先 ./devctl.sh start chatmsg"
fi

if curl -sf "http://127.0.0.1:5700/agentrt/db/status?directory=${enc_dir}" >/dev/null 2>&1; then
  ok "agt2java /agentrt/db/status 可达"
else
  bad "agt2java@5700 不可达 — 请先 ./devctl.sh start agt2java"
fi

echo ""
echo "--- API: GET /agentrt/db/status ---"
status_json=$(curl -sf "http://127.0.0.1:5700/agentrt/db/status?directory=${enc_dir}") || {
  bad "GET /db/status 失败"
  status_json=""
}
if [[ -n "$status_json" ]]; then
  ds_count=$(python3 -c "import json,sys; d=json.load(sys.stdin); print(len(d.get('datasources',[])))" <<<"$status_json")
  current=$(python3 -c "import json,sys; d=json.load(sys.stdin); print(d.get('current',''))" <<<"$status_json")
  if [[ "$ds_count" -ge 1 && -n "$current" ]]; then
    ok "db/status 返回 current=$current datasources=$ds_count"
  else
    bad "db/status 无有效数据源: $status_json"
  fi
fi

echo ""
echo "--- API: 创建会话 + PATCH datasource ---"
session_json=$(curl -sf -X POST "http://127.0.0.1:5700/agentrt/session?directory=${enc_dir}" \
  -H 'Content-Type: application/json' \
  -d '{"title":"db-datasource-e2e"}') || session_json=""
SID=""
if [[ -n "$session_json" ]]; then
  SID=$(echo "$session_json" | python3 -c "import json,sys; d=json.load(sys.stdin); print(d.get('id') or '')")
fi
if [[ -z "$SID" ]]; then
  bad "创建会话失败: $session_json"
else
  ok "创建会话 $SID"
  patch_json=$(curl -sf -X PATCH "http://127.0.0.1:5700/agentrt/session/${SID}/datasource?directory=${enc_dir}" \
    -H 'Content-Type: application/json' \
    -d '{"datasource":"primary"}') || patch_json=""
  notice=$(echo "$patch_json" | python3 -c "import json,sys; d=json.load(sys.stdin); print(d.get('notice',''))" 2>/dev/null || true)
  if [[ "$notice" == *"数据源已切换"* || "$notice" == *"Datasource switched"* ]]; then
    ok "PATCH datasource 返回 notice: $notice"
  else
    bad "PATCH datasource 无 notice: $patch_json"
  fi
fi

echo ""
echo "--- 代理: chatmsg → agt2java /agentrt/db/status ---"
proxy_json=$(curl -sf "http://127.0.0.1:3700/agentrt/db/status?directory=${enc_dir}") || proxy_json=""
if [[ -n "$proxy_json" ]]; then
  ok "chatmsg 代理 /agentrt/db/status 可达"
else
  bad "chatmsg 代理 /agentrt/db/status 失败"
fi

echo ""
echo "--- 浏览器验证 URL ---"
if [[ -n "${SID:-}" ]]; then
  echo "  打开: http://127.0.0.1:3700/session/${SID}"
  echo "  检查: 输入框左下角「primary (oracle)」+ 绿/灰状态点；点开下拉可见 purpose"
else
  echo "  打开: http://127.0.0.1:3700/ 新建会话后检查数据源下拉"
fi

echo ""
echo "结果: pass=$pass fail=$fail"
[[ "$fail" -eq 0 ]]
