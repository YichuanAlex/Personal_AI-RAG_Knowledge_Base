#!/usr/bin/env bash
# 压缩管道 R1/R2/R3 浏览器 E2E 辅助：通过正确 /agentrt API 发送大 payload
set -euo pipefail

SESSION="${1:?session id required}"
DIR="${2:-/Users/admin/Documents/agentrt/agentrt/dgspace/wspace}"
ROUNDS="${3:-3}"
LOG="/Users/admin/Documents/agentrt/.run/hup/agt2java.log"

enc_dir=$(python3 -c "import urllib.parse; print(urllib.parse.quote('''$DIR'''))")
BASE="http://127.0.0.1:5700/agentrt/session/${SESSION}/prompt_async?directory=${enc_dir}"

send_prompt() {
  local label="$1"
  local repeat="$2"
  python3 - <<PY > /tmp/compact-e2e-body.json
import json
text = f"${label}：" + ("长文撑上下文用于触发 PRE_CHECK 压缩管道。" * ${repeat})
body = {
  "parts": [{"type": "text", "text": text}],
  "agent": "build",
  "model": {"providerID": "wxp-dashscope", "modelID": "glm-5.1"}
}
print(json.dumps(body, ensure_ascii=False))
print(len(text), file=__import__('sys').stderr)
PY
  local code
  code=$(curl -s -o /tmp/compact-e2e-resp.txt -w '%{http_code}' \
    -X POST "$BASE" -H 'Content-Type: application/json' --data-binary @/tmp/compact-e2e-body.json)
  echo "  [$label] HTTP $code chars=$(python3 -c "import json; print(len(json.load(open('/tmp/compact-e2e-body.json'))['parts'][0]['text']))")"
  [[ "$code" == "204" ]] || { cat /tmp/compact-e2e-resp.txt; exit 1; }
  echo "  等待本轮 LLM 完成 (~90s)..."
  sleep 90
}

echo "=== Compact E2E API rounds for $SESSION ==="
for i in $(seq 1 "$ROUNDS"); do
  echo "Round $i/$ROUNDS"
  send_prompt "第${i}轮长文" 3500
done

echo ""
echo "=== 压缩相关日志（最近 40 行）==="
rg -n "PRE_CHECK|POST_CHECK|CompactCtx|generation|历史关键事实|session.compact|FATAL|Bridge.*压缩" "$LOG" 2>/dev/null | tail -40 || true
