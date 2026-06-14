#!/usr/bin/env python3
"""
编排器 + Plan 模式 E2E（兼容入口 → 标准 5 用例套件）

请优先使用：scripts/todo-orchestrator-e2e.py
本脚本保留 api/nl/plan 快捷阶段，完整验收跑 todo-orchestrator-e2e.py。
"""

用法：
  python3 scripts/orchestrator-plan-e2e.py              # 全部阶段
  python3 scripts/orchestrator-plan-e2e.py --only api
  python3 scripts/orchestrator-plan-e2e.py --only nl,plan
"""

from __future__ import annotations

import argparse
import json
import os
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
MAX_WAIT_LLM = int(os.environ.get("AGENTRT_E2E_LLM_TIMEOUT", "420"))


def enc_dir() -> str:
    return urllib.parse.quote(WORKDIR, safe="")


def api(method: str, path: str, body: dict | None = None, timeout: int = 60):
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
            if not raw:
                return {}
            return json.loads(raw)
    except urllib.error.HTTPError as e:
        body_text = e.read().decode(errors="replace")
        raise RuntimeError(f"{method} {path} -> HTTP {e.code}: {body_text[:800]}") from e


def create_session(title: str) -> str:
    session = api("POST", "/session", {"title": title, "userId": "usr_e2e"})
    sid = session.get("id") or (session.get("data") or {}).get("id")
    if not sid:
        raise RuntimeError(f"create session failed: {session}")
    return sid


def wait_idle(session_id: str, timeout: int = MAX_WAIT_LLM) -> None:
    deadline = time.time() + timeout
    while time.time() < deadline:
        status = api("GET", "/session/status")
        info = status.get(session_id, {}) if isinstance(status, dict) else {}
        if info.get("type") != "busy":
            return
        time.sleep(POLL_INTERVAL)
    raise TimeoutError(f"session {session_id} still busy after {timeout}s")


def get_todos(session_id: str) -> list:
    data = api("GET", f"/session/{session_id}/todo")
    if isinstance(data, list):
        return data
    if isinstance(data, dict) and "data" in data:
        return data["data"] or []
    return []


def orchestrate_status(session_id: str) -> dict:
    return api("GET", f"/session/{session_id}/todo/orchestrate/status")


def prompt_async(session_id: str, content: str, agent: str = "build") -> None:
    body = {
        "parts": [{"type": "text", "text": content}],
        "agent": agent,
        "model": {"providerID": "wxp-dashscope", "modelID": "glm-5.1"},
    }
    api("POST", f"/session/{session_id}/prompt_async", body)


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
    print(f"  replied interact {rid}")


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
            name = (part.get("tool") or "").lower()
            tools.append(name)
            st = part.get("state") or {}
            if name == "plan_enter" and st.get("status") == "completed":
                has_plan_enter = True
            if name == "plan_exit" and st.get("status") == "completed":
                has_plan_exit = True
    return tools, has_plan_enter, has_plan_exit


def wait_for(
    session_id: str,
    predicate,
    timeout: int = MAX_WAIT_LLM,
    label: str = "condition",
) -> bool:
    deadline = time.time() + timeout
    while time.time() < deadline:
        for req in list_pending_interacts(session_id):
            if req.get("type") in ("question", "ask_question"):
                auto_reply_question(req)
        if predicate():
            return True
        time.sleep(POLL_INTERVAL)
    print(f"  TIMEOUT waiting for {label}")
    return False


# ── 阶段 1：纯 API ──


def phase_api() -> tuple[bool, str | None]:
    print("\n=== Phase 1: API orchestrator (no LLM) ===")
    sid = create_session("e2e-api-orchestrator")
    print(f"  session={sid}")

    api(
        "PUT",
        f"/session/{sid}/todo",
        [
            {"content": "E2E API task A", "status": "pending", "source": "skill"},
            {"content": "E2E API task B", "status": "pending", "source": "skill"},
        ],
    )
    todos = get_todos(sid)
    if len(todos) < 2:
        print(f"  FAIL: expected 2 todos, got {len(todos)}")
        return False, sid

    start = api(
        "POST",
        f"/session/{sid}/todo/orchestrate",
        {"action": "start", "scope": "COUNT", "count": 1, "agent": "build"},
    )
    if not start.get("started"):
        print(f"  FAIL: orchestrate start: {start}")
        return False, sid

    state = start.get("state")
    progress = start.get("progress") or {}
    if state != "RUNNING" or (progress.get("runTotal") or 0) != 1:
        print(f"  FAIL: unexpected start response: {start}")
        return False, sid

    ok = wait_for(
        sid,
        lambda: orchestrate_status(sid).get("state") in ("RUNNING", "PAUSED", "COMPLETED", "FAILED"),
        timeout=30,
        label="orchestrator active",
    )
    if not ok:
        return False, sid

    st = orchestrate_status(sid)
    print(f"  orchestrator state={st.get('state')} progress={st.get('progress')}")

    api("POST", f"/session/{sid}/todo/orchestrate", {"action": "pause"})
    after_pause = orchestrate_status(sid)
    print(f"  after pause: state={after_pause.get('state')}")

    print("  PASS: API orchestrator smoke")
    return True, sid


# ── 阶段 2：NL 自动执行 ──


def phase_nl() -> tuple[bool, str | None]:
    print("\n=== Phase 2: NL autoExecute → todo_add → orchestrator ===")
    sid = create_session("e2e-nl-auto")
    print(f"  session={sid}")

    prompt_async(
        sid,
        "请只调用 todo_add，追加恰好 2 条待办："
        "「E2E-NL-步骤1：回复 OK1」和「E2E-NL-步骤2：回复 OK2」，"
        "不要执行文件操作。"
        "（用户原意：生成待办并自动执行）",
        agent="build",
    )

    def nl_ready() -> bool:
        todos = get_todos(sid)
        st = orchestrate_status(sid)
        orch = st.get("state")
        has_todos = len(todos) >= 2
        orch_active = orch in ("RUNNING", "PAUSED", "COMPLETED")
        if has_todos and orch_active:
            print(f"  todos={len(todos)} orchestrator={orch} trigger={ (st.get('progress') or {}).get('trigger') }")
            return True
        return False

    if not wait_for(sid, nl_ready, label="todos + orchestrator"):
        todos = get_todos(sid)
        st = orchestrate_status(sid)
        tools, _, _ = message_tools(sid)
        print(f"  FAIL: todos={len(todos)} orch={st} tools_tail={tools[-15:]}")
        return False, sid

    trigger = (orchestrate_status(sid).get("progress") or {}).get("trigger")
    if trigger not in ("NL_AUTO", "MANUAL", "TOOL", "PLAN_EXIT"):
        print(f"  WARN: unexpected trigger={trigger} (orchestrator did start)")
    print("  PASS: NL auto chain")
    return True, sid


# ── 阶段 3：Plan exit 自动链 ──


def phase_plan() -> tuple[bool, str | None]:
    print("\n=== Phase 3: plan_enter → todo_add → plan_exit → orchestrator ===")
    sid = create_session("e2e-plan-exit")
    print(f"  session={sid}")

    prompt_async(
        sid,
        "这是一个多步骤规划任务，请进入规划模式。"
        "规划内容：为「E2E 编排器验证」拆 2 条简单待办（仅文字说明，不要读写文件）。"
        "用 todo_add 写入 pending 待办后，若规划已完成请 plan_exit 退出规划并回到原智能体。",
        agent="build",
    )

    def plan_ready() -> bool:
        todos = get_todos(sid)
        tools, has_enter, has_exit = message_tools(sid)
        st = orchestrate_status(sid)
        orch = st.get("state")
        trigger = (st.get("progress") or {}).get("trigger")
        if has_exit and len(todos) >= 2 and orch in ("RUNNING", "PAUSED", "COMPLETED"):
            print(
                f"  plan_enter={has_enter} plan_exit={has_exit} todos={len(todos)} "
                f"orch={orch} trigger={trigger}"
            )
            return True
        return False

    if not wait_for(sid, plan_ready, label="plan_exit + orchestrator"):
        todos = get_todos(sid)
        tools, has_enter, has_exit = message_tools(sid)
        st = orchestrate_status(sid)
        print(
            f"  FAIL: todos={len(todos)} plan_enter={has_enter} plan_exit={has_exit} "
            f"orch={st} tools={tools[-20:]}"
        )
        return False, sid

    trigger = (orchestrate_status(sid).get("progress") or {}).get("trigger")
    if trigger != "PLAN_EXIT":
        print(f"  WARN: expected trigger=PLAN_EXIT, got {trigger}")
    sources = {t.get("source") for t in get_todos(sid)}
    if "skill" not in sources:
        print(f"  WARN: expected skill source after promote, got {sources}")
    print("  PASS: plan_exit auto chain")
    return True, sid


# ── 阶段 4：浏览器（API 校验 + 页面可达） ──


def phase_browser(session_id: str | None) -> bool:
    print("\n=== Phase 4: Browser (:3700) session page ===")
    if not session_id:
        print("  SKIP: no session id")
        return True

    page_url = f"{CHATMSG}/session/{session_id}"
    try:
        req = urllib.request.Request(page_url, method="GET")
        with urllib.request.urlopen(req, timeout=15) as resp:
            html = resp.read(500).decode(errors="replace")
            if resp.status != 200:
                print(f"  FAIL: HTTP {resp.status}")
                return False
            if "agentrt" not in html.lower() and "<" not in html:
                print(f"  FAIL: unexpected page body")
                return False
    except Exception as e:
        print(f"  FAIL: cannot reach {page_url}: {e}")
        return False

    st = orchestrate_status(session_id)
    todos = get_todos(session_id)
    print(f"  page OK: {page_url}")
    print(f"  API cross-check: todos={len(todos)} orchestrator={st.get('state')}")
    print("  PASS: browser page reachable (manual: open URL to verify Dock UI)")
    return True


def main() -> int:
    parser = argparse.ArgumentParser(description="Orchestrator + Plan mode E2E")
    parser.add_argument(
        "--only",
        default="api,nl,plan,browser",
        help="comma-separated phases: api,nl,plan,browser",
    )
    args = parser.parse_args()
    phases = [p.strip() for p in args.only.split(",") if p.strip()]

    print(f"BASE={BASE}")
    print(f"WORKDIR={WORKDIR}")
    print(f"CHATMSG={CHATMSG}")

    ok = True
    last_sid: str | None = None

    if "api" in phases:
        passed, last_sid = phase_api()
        ok &= passed

    if "nl" in phases:
        passed, sid = phase_nl()
        ok &= passed
        if sid:
            last_sid = sid

    if "plan" in phases:
        passed, sid = phase_plan()
        ok &= passed
        if sid:
            last_sid = sid

    if "browser" in phases:
        ok &= phase_browser(last_sid)

    print("\n" + ("ALL E2E PASSED" if ok else "SOME E2E FAILED"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
