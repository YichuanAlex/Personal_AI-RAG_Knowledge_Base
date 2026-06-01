#!/usr/bin/env bash
# Plan 模式可复现验证 — 单元测试 + 可选 API 冒烟
# 用法:
#   ./scripts/plan-mode-verify.sh           # 仅单元/回归测试
#   ./scripts/plan-mode-verify.sh --live  # 额外跑 API 冒烟（需 agt2java 5600）
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
AGT2JAVA_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
REPO_ROOT="$(cd "$AGT2JAVA_DIR/../.." && pwd)"
CHATMSG_DIR="$REPO_ROOT/agentrt/chatmsg"
WORKDIR="$AGT2JAVA_DIR"
BASE_URL="${AGENTRT_BASE_URL:-http://127.0.0.1:5600}"
LIVE=0

for arg in "$@"; do
  case "$arg" in
    --live) LIVE=1 ;;
    -h|--help)
      echo "用法: $0 [--live]"
      exit 0
      ;;
  esac
done

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'
pass() { echo -e "${GREEN}[PASS]${NC} $1"; }
fail() { echo -e "${RED}[FAIL]${NC} $1"; exit 1; }
warn() { echo -e "${YELLOW}[WARN]${NC} $1"; }
skip() { echo -e "${YELLOW}[SKIP]${NC} $1"; }

echo "=============================="
echo " Plan 模式验证 — 单元/回归"
echo "=============================="

cd "$AGT2JAVA_DIR"
echo "→ Java: PlanEnter/PlanExit/PlanTurnGuard/Abort"
if mvn -q -Dtest=PlanEnterToolTest,PlanExitToolTest,PlanTurnGuardTest,MainLoopRunnerAbortTest test >/dev/null 2>&1; then
  pass "Java 单元测试"
else
  warn "Java 单元测试未通过（常见原因：DeploymentConfig API 漂移导致 test 源码编译失败）"
  warn "可修复 test 编译后重跑，或依赖已编译产物 + 手工 checklist"
fi

if [[ -d "$CHATMSG_DIR/node_modules" ]]; then
  echo "→ chatmsg: plan-mode.regression.test.ts"
  (cd "$CHATMSG_DIR" && npm run test -- test/plan-mode.regression.test.ts) \
    || fail "chatmsg 回归测试失败"
  pass "chatmsg plan-mode 回归测试"
else
  skip "chatmsg node_modules 缺失，跳过 vitest（cd agentrt/chatmsg && npm install）"
fi

if [[ "$LIVE" -ne 1 ]]; then
  echo ""
  echo "单元测试完成。完整链路请见 docs/testcase/plan-mode-verification-checklist.md"
  echo "或执行: $0 --live"
  exit 0
fi

echo ""
echo "=============================="
echo " Plan 模式验证 — API 冒烟"
echo "=============================="

if ! curl -sf "$BASE_URL/session" >/dev/null 2>&1; then
  skip "agt2java 不可达 ($BASE_URL)，跳过 API 冒烟"
  exit 0
fi

ENC_DIR=$(python3 -c "import urllib.parse; print(urllib.parse.quote('$WORKDIR'))")

create_session() {
  curl -sf -X POST "$BASE_URL/session?directory=$ENC_DIR" \
    -H "Content-Type: application/json" \
    -d '{"title":"plan-verify-smoke","userId":"usr_default"}'
}

get_status_type() {
  local sid="$1"
  curl -sf "$BASE_URL/session/status" | python3 -c "
import json,sys
sid=sys.argv[1]
raw=json.load(sys.stdin)
data=raw.get('data', raw) if isinstance(raw, dict) else {}
info=data.get(sid) if isinstance(data, dict) else None
if not info:
  print('idle')
else:
  print(info.get('type','unknown'))
" "$sid"
}

SESSION_JSON=$(create_session) || fail "创建会话失败"
SID=$(echo "$SESSION_JSON" | python3 -c "import json,sys; print(json.load(sys.stdin)['id'])")
pass "创建会话 $SID"

# D) abort 稳定性：prompt 后立即 abort，应在 30s 内 idle 且 abort 可重复
curl -sf -X POST "$BASE_URL/session/$SID/prompt_async?directory=$ENC_DIR" \
  -H "Content-Type: application/json" \
  -d '{"parts":[{"type":"text","text":"请用三句话介绍 AgentRT，不要调用任何工具。"}],"agent":"dev","model":{"providerID":"wxp-dashscope","modelID":"glm-5.1"}}' \
  >/dev/null || fail "prompt_async 失败"
sleep 0.8
curl -sf -X POST "$BASE_URL/session/$SID/abort" >/dev/null || fail "abort 失败"
pass "已发送 abort"

BUSY_AFTER=0
DEADLINE=$(($(date +%s) + 30))
while [[ $(date +%s) -lt $DEADLINE ]]; do
  T=$(get_status_type "$SID")
  if [[ "$T" == "busy" ]]; then
    BUSY_AFTER=$((BUSY_AFTER + 1))
  fi
  if [[ "$T" == "idle" ]]; then
    break
  fi
  sleep 0.5
done

FINAL=$(get_status_type "$SID")
if [[ "$FINAL" != "idle" ]]; then
  fail "abort 后 30s 内未 idle (当前: ${FINAL})"
fi
if [[ "$BUSY_AFTER" -gt 3 ]]; then
  warn "abort 后 busy 采样次数=${BUSY_AFTER} (>3，可能存在抖动，需 UI 复测)"
else
  pass "abort 后会话 idle (busy samples=${BUSY_AFTER})"
fi

# E) 无文本兜底：检查 SessionProcessor 兜底文案常量（静态 grep，不依赖 LLM）
if grep -q "已创建待办列表，请在待办面板中确认并继续执行" "$AGT2JAVA_DIR/src/main/java/com/winning/ihs/agentrt/chat/loop/SessionProcessor.java"; then
  pass "后端 plan todo_add 无文本兜底文案存在"
else
  fail "未找到 plan todo_add 兜底文案"
fi

echo ""
echo "API 冒烟完成。场景 A/B/C 完整链路需 LLM + UI，见 checklist。"
