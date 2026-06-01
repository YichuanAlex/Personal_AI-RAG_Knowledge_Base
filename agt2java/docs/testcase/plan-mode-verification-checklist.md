# Plan 模式可复现验证清单

**更新时间**：2026-06-01  
**范围**：plan 自动链 / 手动链 / 3-3 完成一致性 / stop-abort / 无文本兜底  
**一键脚本**：`agentrt/agt2java/scripts/plan-mode-verify.sh`

---

## 0. 前置

```bash
cd /Users/admin/Documents/agentrt
./devctl.sh restart all   # 或至少 agt2java + chatmsg
./devctl.sh status

# 单元 + 回归（不依赖 LLM）
./agentrt/agt2java/scripts/plan-mode-verify.sh

# 附加 API 冒烟（abort、健康检查）
./agentrt/agt2java/scripts/plan-mode-verify.sh --live
```

| 组件 | 默认端口 | 用途 |
|------|----------|------|
| agt2java | 5600 | REST + SSE |
| chatmsg UI | 3600 | 编排器、plan_exit 信号消费 |

环境变量（可选）：

```bash
export AGENTRT_BASE_URL=http://127.0.0.1:5600
export AGENTRT_WORKDIR=/Users/admin/Documents/agentrt/agentrt/agt2java
```

---

## 1. 场景 A — plan 自动链（plan_enter → todo_add → plan_exit → auto execute）

### 1.1 预期行为

1. 非 plan 智能体（如 `dev`）触发 `plan_enter`
2. plan 智能体 `todo_add` 产出 pending 待办
3. `plan_exit` metadata：`autoSwitch=true`, `autoExecutePlanTodos=true`, `originAgent=<原智能体>`
4. 前端 SSE 收到 plan_exit 完成 → **仅当次**触发编排器 → `POST /todo/execute_async`
5. 自动执行**只触发一次**（刷新不重复）

### 1.2 API / 日志验证步骤

```bash
WORKDIR="/Users/admin/Documents/agentrt/agentrt/agt2java"
ENC=$(python3 -c "import urllib.parse; print(urllib.parse.quote('$WORKDIR'))")
BASE="http://127.0.0.1:5600"

# 1) 新建会话
SID=$(curl -s -X POST "$BASE/session?directory=$ENC" \
  -H "Content-Type: application/json" \
  -d '{"title":"plan-auto-chain","userId":"usr_default"}' | python3 -c "import json,sys;print(json.load(sys.stdin)['id'])")
echo "session=$SID"

# 2) 触发自动规划（dev 智能体，模型会 plan_enter）
curl -s -o /dev/null -w "prompt_async %{http_code}\n" -X POST \
  "$BASE/session/$SID/prompt_async?directory=$ENC" \
  -H "Content-Type: application/json" \
  -d '{"parts":[{"type":"text","text":"请进入规划模式，调研工作区后输出3条可执行待办，完成后退出规划并自动执行。"}],"agent":"dev","model":{"providerID":"wxp-dashscope","modelID":"glm-5.1"}}'

# 3) 轮询直到 idle（status 仅列出 busy 会话；不在 map 中即 idle）
while true; do
  T=$(curl -s "$BASE/session/status" | python3 -c "
import json,sys
sid='$SID'
raw=json.load(sys.stdin)
data=raw.get('data',raw)
info=(data or {}).get(sid)
print('idle' if not info else info.get('type',''))
")
  [[ "$T" == "idle" ]] && break
  sleep 3
done

# 4) 检查消息工具链顺序
curl -s "$BASE/session/$SID/message" | python3 <<'PY'
import json,sys
msgs=json.load(sys.stdin)
tools=[]
for m in msgs:
  for p in m.get("parts") or []:
    if p.get("type")=="tool":
      tools.append((p.get("tool"), (p.get("state") or {}).get("status")))
print("tool chain:", tools)
names=[t[0] for t in tools]
assert "plan_enter" in names, "missing plan_enter"
assert "todo_add" in names, "missing todo_add"
assert "plan_exit" in names, "missing plan_exit"
PY

# 5) 检查 plan_exit metadata
curl -s "$BASE/session/$SID/message" | python3 <<'PY'
import json,sys
msgs=json.load(sys.stdin)
for m in msgs:
  for p in m.get("parts") or []:
    if p.get("tool")!="plan_exit": continue
    md=(p.get("state") or {}).get("metadata") or {}
    assert md.get("autoExecutePlanTodos") is True, md
    assert md.get("autoSwitch") is True, md
    print("plan_exit metadata OK:", {k:md[k] for k in ("autoSwitch","autoExecutePlanTodos","originAgent")})
PY

# 6) 日志（agt2java 控制台或 .run 日志）
# 期望出现：
#   === Tool call: plan_enter ===
#   === Tool call: todo_add ===
#   === Tool call: plan_exit ===
#   Async todo execute received for session ...
grep -E "plan_enter|todo_add|plan_exit|Async todo execute" "$HOME/Documents/agentrt/.run/logs/"* 2>/dev/null | tail -20
```

### 1.3 UI 验证（SSE 编排器）

1. 打开 `http://127.0.0.1:3600`，进入同一会话
2. plan_exit 后应自动切回 originAgent，Dock 出现「执行中 1/N」
3. 刷新页面：**不应**再次自动跑（localStorage key `agentrt:todo-plan-exit-consumed:{sessionId}` 已写入）

### 1.4 自动化覆盖

| 层级 | 覆盖 |
|------|------|
| Java | `PlanEnterToolTest`, `PlanExitToolTest`（metadata） |
| chatmsg | `test/plan-mode.regression.test.ts`（signal 解析） |
| E2E LLM | 需 `--live` + 上述 curl 轮询（慢，~3–7 min） |

---

## 2. 场景 B — 手动 plan 链（不 auto execute）

### 2.1 预期行为

1. 用户手动切到 `plan` 智能体（无 plan_enter 记录的 originAgent）
2. `todo_add` 成功，**不**强制 `plan_exit`
3. 若误调 `plan_exit`：metadata `autoExecutePlanTodos=false`, `requiresManualExecution=true`
4. 切到非 plan 后仅显示「继续执行」，**不**隐式自动跑

### 2.2 API / 日志验证

```bash
# 手动 plan：直接 agent=plan 发 prompt
curl -s -o /dev/null -w "%{http_code}\n" -X POST \
  "$BASE/session/$SID/prompt_async?directory=$ENC" \
  -H "Content-Type: application/json" \
  -d '{"parts":[{"type":"text","text":"请澄清2个问题后 todo_add 写3条 pending 待办，不要 plan_exit。"}],"agent":"plan","model":{"providerID":"wxp-dashscope","modelID":"glm-5.1"}}'

# 等待 idle 后：不应有 plan_enter（或 plan_exit autoExecute=true）
curl -s "$BASE/session/$SID/message" | python3 <<'PY'
import json,sys
msgs=json.load(sys.stdin)
for m in msgs:
  for p in m.get("parts") or []:
    if p.get("tool")=="plan_exit":
      md=(p.get("state") or {}).get("metadata") or {}
      if md.get("autoExecutePlanTodos"):
        raise SystemExit("manual plan should NOT autoExecute")
print("manual plan: no autoExecute plan_exit (OK)")
PY
```

### 2.3 UI 验证

1. 保持 plan 智能体，待办面板点「全部执行」→ 提示需先切到非 plan
2. 手动切到 `dev`，点「继续执行」→ 才开始 `todo/execute_async`

---

## 3. 场景 C — 3/3 完成一致性（文案与状态一致）

### 3.1 预期

- 3 条待办全部 `completed` 时：Dock 标题 `已完成 3/3`（与 DB completed 数一致）
- 执行第 2 条时（1 条已 completed、1 条 in_progress）：Dock 为 `执行中 1/3`（**文案用 completed 计数**，避免误读为「全部完成」）
- `executionStepSummary().currentStep` 仍为 1-based 数组下标（第 2 条 → currentStep=2），供圆点/内部逻辑使用
- 不应出现「文案 3/3 完成但 DB 仍有 pending/in_progress」

### 3.2 验证命令

```bash
# 待办状态快照
curl -s "$BASE/session/$SID/todo" | python3 <<'PY'
import json,sys
todos=json.load(sys.stdin)
total=len(todos)
done=sum(1 for t in todos if t.get("status")=="completed")
ip=sum(1 for t in todos if t.get("status")=="in_progress")
print(f"DB: completed={done} total={total} in_progress={ip}")
for t in todos:
  print(f"  [{t.get('status')}] {t.get('content','')[:60]}")
PY

# 前端逻辑（离线）
cd agentrt/chatmsg && npm run test -- test/plan-mode.regression.test.ts
```

### 3.3 UI 对照

执行完成后 Dock 标题与上表 `completed/total` 一致；DevTools → Application → sessionStorage 中 consumed plan_exit keys 仍在。

---

## 4. 场景 D — stop / abort 稳定性

### 4.1 预期

- `POST /session/{id}/abort` 后 MainLoop 退出，finish=`aborted`
- 编排器 `cancelOrchestrator`：当前条保持 `in_progress`，不推进下一条
- 前端 abort 后 3s 内忽略迟到 SSE `busy`（`PromptSubmitHandler.suppressSessionBusyUntil`）
- 不应 busy ↔ idle 反复抖动

### 4.2 脚本化（含于 plan-mode-verify.sh --live）

```bash
./agentrt/agt2java/scripts/plan-mode-verify.sh --live
# 检查 [PASS] abort 后会话 idle
```

### 4.3 手动 UI

1. 批量执行中途点「停止」
2. 观察输入框 busy 状态 ≤3s 内收敛
3. 再次点「继续执行」应从 in_progress 续跑，而非从 pending 重头来

### 4.4 日志

```
Session aborted: ses_...
MainLoop abort flag set, exiting for session ...
```

Java 单测：`MainLoopRunnerAbortTest`

---

## 5. 场景 E — 无文本回复兜底

### 5.1 预期

Plan 轮次仅 `todo_add`、无 assistant 文本时，后端补：

> 已创建待办列表，请在待办面板中确认并继续执行。

（`SessionProcessor.appendPlanTodoSummaryTextIfMissing`）

### 5.2 验证

```bash
# 静态（脚本已检）
grep "已创建待办列表" agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/chat/loop/SessionProcessor.java

# 动态：plan 智能体 todo_add 且模型不输出文本（依赖 LLM 配合）
# 完成后 GET message，assistant 消息应含上述文本 part
curl -s "$BASE/session/$SID/message" | python3 -c "
import json,sys
msgs=json.load(sys.stdin)
found=False
for m in msgs:
  if m.get('info',{}).get('role')!='assistant': continue
  for p in m.get('parts') or []:
    if p.get('type')=='text' and '已创建待办列表' in (p.get('text') or ''):
      found=True
print('fallback text:', 'FOUND' if found else 'NOT FOUND (may need LLM-only-todo_add run)')
"
```

---

## 6. 验收矩阵

| ID | 场景 | 自动化 | 手动/UI |
|----|------|--------|---------|
| A | plan 自动链 | metadata 单测 + 可选 curl 全链 | SSE 自动执行、刷新不重复 |
| B | 手动 plan | signal 单测 + curl 检查 metadata | 切 agent + 手动开始 |
| C | 3/3 一致 | `plan-mode.regression.test.ts` | Dock 标题 vs GET /todo |
| D | abort | `--live` + `MainLoopRunnerAbortTest` | 停止按钮 busy 收敛 |
| E | 无文本兜底 | grep 静态 | LLM 仅 todo_add 时 message 检查 |

---

## 7. 已知阻塞

| 项 | 原因 |
|----|------|
| A/B/E 全链 curl | 依赖 LLM 按指令调用工具，耗时长且可能需 interact 回复 |
| SSE 编排器 | 纯 API 无法验证 `extractPlanExitAutoRunSignal` 消费逻辑，需 UI 或 Playwright |
| devctl status 与端口 | PID 文件可能过期；以 `curl $BASE/session` 为准 |
| 旧脚本 `plan-mode-e2e.py` | BASE=5700、`todowrite` 命名已过时，请用本清单 + `plan-mode-verify.sh` |

---

## 8. 相关文件

- 需求：`docs/设计方案/规划模式.md`
- 前端编排：`chatmsg/src/session/useTodoBatchExecution.ts`
- plan_exit 解析：`chatmsg/src/session/planExitAutoRun.ts`
- 后端工具：`tools/agent/PlanEnterTool.java`, `PlanExitTool.java`, `TodoAddTool.java`
