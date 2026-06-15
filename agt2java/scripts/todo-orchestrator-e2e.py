#!/usr/bin/env python3
"""
Todo 编排器标准 E2E — 5 条验收用例（每次测 todo 必跑）

待办统一：回复 OK1 / OK2 / OK3（纯文字，无文件操作）
每步等待上限 2 分钟，轮询时打印进度，避免「卡住无输出」。

TC1  Build + 3 待办 + 自然语言自动执行
TC2  Build + 3 待办 + 手动开始执行 → 跑完
TC3  Build + 开始执行 → 暂停 → 继续执行 → 跑完
TC4  plan_enter + todo_add → Build 手动执行
TC5  plan_enter + todo_add + plan_exit 自动跑完

用法：
  python3 scripts/todo-orchestrator-e2e.py
  python3 scripts/todo-orchestrator-e2e.py --only tc4,tc5
  python3 scripts/todo-orchestrator-e2e.py --skip-browser
"""

from __future__ import annotations

import argparse
import json
import os
import random
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = os.environ.get("AGENTRT_E2E_BASE", "http://127.0.0.1:5700/agentrt")
WORKDIR = os.environ.get(
    "AGENTRT_E2E_DIRECTORY",
    "/Users/admin/Documents/agentrt/agentrt/dgspace/wspace",
)
CHATMSG = os.environ.get("AGENTRT_E2E_CHATMSG", "http://127.0.0.1:3700")
POLL_INTERVAL = 2
STEP_TIMEOUT = int(os.environ.get("AGENTRT_E2E_STEP_TIMEOUT", "120"))  # 每步最多 2 分钟
PROGRESS_EVERY = 10  # 秒，打印一次进度

TODO_CONTENTS = ["回复 OK1", "回复 OK2", "回复 OK3"]


def enc_dir() -> str:
    return urllib.parse.quote(WORKDIR, safe="")


def api(method: str, path: str, body: dict | None = None, timeout: int = 120):
    url = f"{BASE}{path}"
    if "directory=" not in url:
        sep = "&" if "?" in url else "?"
        url = f"{url}{sep}directory={enc_dir()}"
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(
        url,
        data=data,
        method=method,
        headers={"Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        body_text = e.read().decode(errors="replace")
        raise RuntimeError(f"{method} {path} -> HTTP {e.code}: {body_text[:800]}") from e


def ping_services() -> bool:
    try:
        ping_url = f"{BASE.rstrip('/')}/ping" if BASE.endswith("/agentrt") else f"{BASE.split('/agentrt')[0]}/agentrt/ping"
        with urllib.request.urlopen(ping_url, timeout=5) as r:
            if r.read().decode().strip().strip('"') != "pong":
                return False
    except Exception as e:
        print(f"  FAIL: backend not reachable: {e}")
        return False
    try:
        with urllib.request.urlopen(CHATMSG, timeout=5) as r:
            return r.status == 200
    except Exception as e:
        print(f"  FAIL: chatmsg not reachable: {e}")
        return False
    return True


def create_session(title: str) -> str:
    session = api("POST", "/session", {"title": title, "userId": "usr_e2e"})
    sid = session.get("id") or (session.get("data") or {}).get("id")
    if not sid:
        raise RuntimeError(f"create session failed: {session}")
    return sid


def session_busy(session_id: str) -> bool:
    status = api("GET", "/session/status")
    info = status.get(session_id, {}) if isinstance(status, dict) else {}
    return info.get("type") == "busy"


def wait_idle(session_id: str, label: str = "idle") -> None:
    wait_for(session_id, lambda: not session_busy(session_id), label=label)


def get_todos(session_id: str) -> list:
    data = api("GET", f"/session/{session_id}/todo")
    if isinstance(data, list):
        return data
    if isinstance(data, dict) and "data" in data:
        return data["data"] or []
    return []


def orchestrate_status(session_id: str) -> dict:
    return api("GET", f"/session/{session_id}/todo/orchestrate/status")


def orchestrate_start(session_id: str, agent: str = "build", trigger: str = "MANUAL") -> dict:
    return api(
        "POST",
        f"/session/{session_id}/todo/orchestrate",
        {"action": "start", "scope": "ALL", "agent": agent, "trigger": trigger},
    )


def orchestrate_pause(session_id: str) -> dict:
    return api("POST", f"/session/{session_id}/todo/orchestrate", {"action": "pause"})


def orchestrate_resume(session_id: str) -> dict:
    return api("POST", f"/session/{session_id}/todo/orchestrate", {"action": "resume"})


def prompt_async(session_id: str, content: str, agent: str = "build") -> None:
    print(f"  >> prompt [{agent}]: {content[:80]}{'...' if len(content) > 80 else ''}")
    body = {
        "parts": [{"type": "text", "text": content}],
        "agent": agent,
        "model": {"providerID": "wxp-dashscope", "modelID": "glm-5.1"},
    }
    api("POST", f"/session/{session_id}/prompt_async", body, timeout=30)


def list_pending_interacts(session_id: str) -> list[dict]:
    items = api("GET", f"/interact?sessionID={session_id}")
    if not isinstance(items, list):
        items = (items or {}).get("data") or []
    return [x for x in items if x.get("status") == "pending"]


def auto_reply_question(req: dict) -> None:
    rid = req["requestID"]
    payload = req.get("payload") or {}
    questions = payload.get("questions") or []
    answers: list[list[str]] = []
    for q in questions:
        opts = q.get("options") or []
        if opts:
            label = opts[0].get("label") or opts[0].get("id") or "选项1"
            answers.append([str(label)])
        else:
            answers.append(["E2E自动确认"])
    api("POST", f"/interact/{rid}/reply", {"answers": answers})


def message_tools(session_id: str) -> tuple[list[str], bool, bool]:
    msgs = api("GET", f"/session/{session_id}/message")
    if isinstance(msgs, dict):
        msgs = msgs.get("data") or []
    tools: list[str] = []
    has_plan_enter = False
    has_plan_exit = False
    if not isinstance(msgs, list):
        return tools, False, False
    for msg in msgs:
        for part in msg.get("parts") or []:
            if part.get("type") != "tool":
                continue
            name = (part.get("tool") or "").split("<")[0].lower()
            tools.append(name)
            st = part.get("state") or {}
            if name == "plan_enter" and st.get("status") == "completed":
                has_plan_enter = True
            if name == "plan_exit" and st.get("status") == "completed":
                has_plan_exit = True
    return tools, has_plan_enter, has_plan_exit


def snapshot(session_id: str) -> str:
    todos = get_todos(session_id)
    st = orchestrate_status(session_id).get("state", "?")
    done = sum(1 for t in todos if is_completed(t.get("status")))
    busy = "busy" if session_busy(session_id) else "idle"
    return f"todos={len(todos)} done={done} orch={st} session={busy}"


def wait_for(session_id: str, predicate, timeout: int = STEP_TIMEOUT, label: str = "condition") -> bool:
    print(f"  .. wait [{label}] max {timeout}s")
    deadline = time.time() + timeout
    last_log = 0.0
    while time.time() < deadline:
        for req in list_pending_interacts(session_id):
            if req.get("type") in ("question", "ask_question"):
                auto_reply_question(req)
        if predicate():
            print(f"  .. ok [{label}] {snapshot(session_id)}")
            return True
        now = time.time()
        if now - last_log >= PROGRESS_EVERY:
            elapsed = int(now - (deadline - timeout))
            print(f"  .. [{label}] {elapsed}s | {snapshot(session_id)}")
            last_log = now
        time.sleep(POLL_INTERVAL)
    print(f"  TIMEOUT [{label}] after {timeout}s | {snapshot(session_id)}")
    return False


def is_completed(status: str | None) -> bool:
    s = (status or "pending").lower()
    return s in ("completed", "complete", "done")


def todos_sequential_ok(todos: list) -> tuple[bool, str]:
    first_incomplete = -1
    for i, t in enumerate(todos):
        if not is_completed(t.get("status")):
            first_incomplete = i
            break
    if first_incomplete < 0:
        return True, "all done"
    for j in range(first_incomplete + 1, len(todos)):
        if is_completed(todos[j].get("status")):
            return False, f"out-of-order at index {j}"
    return True, "ok"


def count_completed(todos: list) -> int:
    return sum(1 for t in todos if is_completed(t.get("status")))


def random_tag() -> str:
    return f"{random.randint(1000, 9999)}"


def todo_add_prompt(auto: bool = False) -> str:
    c1, c2, c3 = TODO_CONTENTS
    base = (
        f"请只调用 todo_add 一次，写入恰好 3 条待办，content 分别为「{c1}」「{c2}」「{c3}」。"
        "每条任务执行时只回复对应 OK 文字，禁止文件/目录/shell。"
    )
    if auto:
        return base + "（用户要求：写入后自动跑完这 3 条）"
    return base + "只写入待办，不要 plan_exit，不要启动编排。"


def plan_enter_prompt() -> str:
    return "请只调用 plan_enter 进入规划模式，不要 todo_add。"


def plan_todo_add_prompt() -> str:
    c1, c2, c3 = TODO_CONTENTS
    return (
        f"请只调用 todo_add 一次，3 条 content：「{c1}」「{c2}」「{c3}」。"
        "禁止 plan_enter、plan_exit、文件操作。"
    )


def plan_exit_prompt() -> str:
    return "3 条待办已写好。请只调用 plan_exit 回到 build，不要说自动执行。"


def wait_plan_ready(session_id: str) -> None:
    wait_idle(session_id, label="plan switch idle")
    time.sleep(2)
    wait_idle(session_id, label="plan ready")


def dialogue_todo_add(session_id: str, label: str = "todo_add") -> bool:
    for attempt in (1, 2):
        if len(get_todos(session_id)) >= 3:
            return True
        extra = "" if attempt == 1 else " 禁止 plan_enter/plan_exit，只 todo_add。"
        prompt_async(session_id, plan_todo_add_prompt() + extra, agent="plan")
        if wait_for(session_id, lambda: len(get_todos(session_id)) >= 3, label=label):
            wait_idle(session_id, label=f"{label} idle")
            return True
        print(f"  WARN: {label} retry {attempt} tools={message_tools(session_id)[0][-5:]}")
    return False


def wait_orchestrator_done(session_id: str, allow_paused: bool = False) -> bool:
    def done() -> bool:
        todos = get_todos(session_id)
        ok, msg = todos_sequential_ok(todos)
        if not ok:
            print(f"  FAIL sequential: {msg}")
            return False
        if todos and count_completed(todos) >= len(todos):
            return True
        st = orchestrate_status(session_id).get("state")
        if st == "COMPLETED":
            return True
        if allow_paused and st == "PAUSED":
            return True
        if st == "FAILED":
            print(f"  orchestrator FAILED: {orchestrate_status(session_id)}")
            return True
        return False

    return wait_for(session_id, done, label="orchestrator done")


def assert_all_completed(session_id: str) -> tuple[bool, str]:
    todos = get_todos(session_id)
    st = orchestrate_status(session_id).get("state")
    if st == "COMPLETED" and len(todos) == 0:
        return True, "ok (orchestrator completed, todos cleaned up)"
    if len(todos) < 3:
        return False, f"expected 3 todos, got {len(todos)}"
    ok, msg = todos_sequential_ok(todos)
    if not ok:
        return False, msg
    if count_completed(todos) < 3:
        return False, f"only {count_completed(todos)}/3 completed"
    return True, "ok"


def session_url(session_id: str) -> str:
    q = urllib.parse.urlencode({"directory": WORKDIR})
    return f"{CHATMSG}/session/{session_id}?{q}"


# ── TC1 ──


def tc1_nl_auto_execute() -> tuple[bool, str | None]:
    print("\n=== TC1: Build + OK1/2/3 + autoExecute ===")
    sid = create_session(f"e2e-tc1-{random_tag()}")
    print(f"  session={sid} url={session_url(sid)}")
    prompt_async(sid, todo_add_prompt(auto=True), agent="build")

    def ready() -> bool:
        todos = get_todos(sid)
        orch = orchestrate_status(sid).get("state")
        return len(todos) >= 3 and orch in ("RUNNING", "PAUSED", "COMPLETED")

    if not wait_for(sid, ready, label="todo_add + orchestrator"):
        return False, sid
    if not wait_orchestrator_done(sid):
        return False, sid
    ok, msg = assert_all_completed(sid)
    print(f"  {'PASS' if ok else 'FAIL'} TC1: {msg}")
    return ok, sid


# ── TC2 ──


def tc2_manual_start_all_complete(skip_browser: bool) -> tuple[bool, str | None]:
    print("\n=== TC2: Build + OK1/2/3 + manual start ===")
    sid = create_session(f"e2e-tc2-{random_tag()}")
    print(f"  session={sid} url={session_url(sid)}")
    prompt_async(sid, todo_add_prompt(auto=False), agent="build")

    if not wait_for(sid, lambda: len(get_todos(sid)) >= 3, label="todo_add"):
        return False, sid
    wait_idle(sid, label="after todo_add")

    if count_completed(get_todos(sid)) > 0 or orchestrate_status(sid).get("state") == "RUNNING":
        print("  FAIL: autoExecute leaked before manual start")
        return False, sid

    print("  >> orchestrate start (模拟点击开始执行)")
    resp = orchestrate_start(sid)
    if not resp.get("started") and orchestrate_status(sid).get("state") != "RUNNING":
        print(f"  FAIL: start {resp}")
        return False, sid

    if not wait_orchestrator_done(sid):
        return False, sid
    ok, msg = assert_all_completed(sid)
    print(f"  {'PASS' if ok else 'FAIL'} TC2: {msg}")
    return ok, sid


# ── TC3 ──


def tc3_pause_resume_on_second() -> tuple[bool, str | None]:
    print("\n=== TC3: pause → continue → done ===")
    sid = create_session(f"e2e-tc3-{random_tag()}")
    print(f"  session={sid} url={session_url(sid)}")
    prompt_async(sid, todo_add_prompt(auto=False), agent="build")

    if not wait_for(sid, lambda: len(get_todos(sid)) >= 3, label="todo_add"):
        return False, sid
    wait_idle(sid, label="after todo_add")

    orchestrate_start(sid)
    if not wait_for(sid, lambda: count_completed(get_todos(sid)) >= 1, label="first OK done"):
        return False, sid

    print("  >> pause")
    orchestrate_pause(sid)
    if orchestrate_status(sid).get("state") != "PAUSED":
        print(f"  FAIL: not PAUSED {orchestrate_status(sid)}")
        return False, sid

    print("  >> resume")
    orchestrate_resume(sid)
    if not wait_orchestrator_done(sid):
        return False, sid
    ok, msg = assert_all_completed(sid)
    print(f"  {'PASS' if ok else 'FAIL'} TC3: {msg}")
    return ok, sid


# ── TC4 ──


def tc4_plan_disabled_then_build_start() -> tuple[bool, str | None]:
    print("\n=== TC4: plan_enter + todo_add + build start ===")
    sid = create_session(f"e2e-tc4-{random_tag()}")
    print(f"  session={sid} url={session_url(sid)}")

    prompt_async(sid, plan_enter_prompt(), agent="build")
    if not wait_for(sid, lambda: message_tools(sid)[1], label="plan_enter"):
        return False, sid
    wait_plan_ready(sid)

    if not dialogue_todo_add(sid, label="plan todo_add"):
        return False, sid

    if orchestrate_status(sid).get("state") == "RUNNING":
        print("  FAIL: orchestrator should not run in plan-only")
        return False, sid

    print("  >> orchestrate start (build)")
    orchestrate_start(sid, agent="build")
    if not wait_orchestrator_done(sid):
        return False, sid
    ok, msg = assert_all_completed(sid)
    print(f"  {'PASS' if ok else 'FAIL'} TC4: {msg}")
    return ok, sid


# ── TC5 ──


def tc5_plan_enter_exit_chain() -> tuple[bool, str | None]:
    print("\n=== TC5: plan_enter + todo_add + plan_exit ===")
    sid = create_session(f"e2e-tc5-{random_tag()}")
    print(f"  session={sid} url={session_url(sid)}")

    prompt_async(sid, plan_enter_prompt(), agent="build")
    if not wait_for(sid, lambda: message_tools(sid)[1], label="plan_enter"):
        return False, sid
    wait_plan_ready(sid)

    if not dialogue_todo_add(sid, label="todo_add"):
        return False, sid

    prompt_async(sid, plan_exit_prompt(), agent="plan")
    if not wait_for(
        sid,
        lambda: orchestrate_status(sid).get("state") in ("RUNNING", "PAUSED", "COMPLETED"),
        label="plan_exit + orchestrator",
    ):
        return False, sid

    if not wait_orchestrator_done(sid):
        return False, sid
    ok, msg = assert_all_completed(sid)
    print(f"  {'PASS' if ok else 'FAIL'} TC5: {msg}")
    return ok, sid


CASES = {
    "tc1": tc1_nl_auto_execute,
    "tc2": tc2_manual_start_all_complete,
    "tc3": tc3_pause_resume_on_second,
    "tc4": tc4_plan_disabled_then_build_start,
    "tc5": tc5_plan_enter_exit_chain,
}


def main() -> int:
    parser = argparse.ArgumentParser(description="Todo orchestrator 5-case E2E")
    parser.add_argument("--only", default="tc1,tc2,tc3,tc4,tc5")
    parser.add_argument("--skip-browser", action="store_true")
    args = parser.parse_args()
    selected = [x.strip().lower() for x in args.only.split(",") if x.strip()]

    print(f"BASE={BASE} STEP_TIMEOUT={STEP_TIMEOUT}s")
    print(f"WORKDIR={WORKDIR} CHATMSG={CHATMSG}")
    print(f"TODOS={TODO_CONTENTS}")

    if not ping_services():
        print("\n请先启动服务:")
        print("  cd agentrt/agt2java && mvn spring-boot:run -Dspring-boot.run.profiles=local")
        print("  cd agentrt/chatmsg && npx vite --port 3700")
        return 2

    ok = True
    urls: list[str] = []
    t0 = time.time()

    for name in selected:
        fn = CASES.get(name)
        if not fn:
            print(f"Unknown case: {name}")
            ok = False
            continue
        case_t0 = time.time()
        try:
            passed, sid = fn(args.skip_browser) if name == "tc2" else fn()
            ok &= passed
            if sid:
                urls.append(session_url(sid))
        except Exception as e:
            print(f"  FAIL {name}: {e}")
            ok = False
        print(f"  [{name}] elapsed {int(time.time() - case_t0)}s")

    print(f"\nTotal elapsed {int(time.time() - t0)}s")
    print("\n--- Session URLs ---")
    for u in urls:
        print(f"  {u}")
    print("\n" + ("ALL E2E PASSED" if ok else "SOME E2E FAILED"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
