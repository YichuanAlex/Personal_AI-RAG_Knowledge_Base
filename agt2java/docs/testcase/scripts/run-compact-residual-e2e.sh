#!/usr/bin/env bash
# R1/R2/R3 压缩链式修复 — 浏览器端 smoke（chatmsg :3700 + agt2java :5700）
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
cd "$ROOT"

pass=0
fail=0

ok() { echo "  ✅ $1"; pass=$((pass + 1)); }
bad() { echo "  ❌ $1"; fail=$((fail + 1)); }

echo "=== Compact Chain Residual E2E Smoke ==="

if curl -sf "http://127.0.0.1:3700/" >/dev/null 2>&1; then
  ok "chatmsg@3700 可达"
else
  bad "chatmsg@3700 不可达 — 请先 ./devctl.sh start chatmsg"
fi

if curl -sf "http://127.0.0.1:5700/actuator/health" >/dev/null 2>&1 \
   || curl -sf "http://127.0.0.1:5700/api/health" >/dev/null 2>&1 \
   || curl -sf "http://127.0.0.1:5700/" >/dev/null 2>&1; then
  ok "agt2java@5700 可达"
else
  bad "agt2java@5700 不可达 — 请先 ./devctl.sh start agt2java"
fi

echo ""
echo "单元测试（compact 套件）..."
if mvn -q -o test -Dtest='CompactChainResidualTest,CompactBridgeFatalTest,*compact*Test,*CompactBridge*Test' 2>&1; then
  ok "compact 单元测试全绿"
else
  bad "compact 单元测试失败"
fi

echo ""
echo "--- 浏览器手工验证（chatmsg :3700）---"
echo "  1. 打开 http://127.0.0.1:3700 并新建会话"
echo "  2. 粘贴大段文本（>50k 字符）触发 PRE_CHECK 压缩"
echo "  3. 继续多轮对话触发链式再压缩（generation≥2）"
echo "  4. 若出现 FATAL：前端应收到 session.compact.fatal，会话仍可基于上次快照继续"
echo "  5. 原始消息列表应完整可回看（双路径设计）"
echo ""
echo "结果: pass=$pass fail=$fail"
[[ "$fail" -eq 0 ]]
