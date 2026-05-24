#!/usr/bin/env python3
"""Plan 模式 E2E：对话框等价于 API agent=plan，任务类问题必须以 todowrite 收束。"""

from __future__ import annotations

import json
import sys
import time
import urllib.parse
import urllib.request

BASE = "http://127.0.0.1:5700"
WORKDIR = "/Users/admin/Documents/agentrt/agentrt/agt2java"
POLL_INTERVAL = 2
MAX_WAIT_SEC = 420


def prompt_body(content: str, agent: str = "plan") -> dict:
    return {
        "parts": [{"type": "text", "text": content}],
        "agent": agent,
        "model": {"providerID": "wxp-dashscope", "modelID": "glm-5.1"},
    }


def api(method: str, path: str, body: dict | None = None):
    url = f"{BASE}{path}"
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(
        url, data=data, method=method, headers={"Content-Type": "application/json"}
    )
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            raw = resp.read().decode()
            if not raw:
                return {}
            return json.loads(raw)
    except urllib.error.HTTPError as e:
        body = e.read().decode(errors="replace")
        raise RuntimeError(f"{method} {path} -> HTTP {e.code}: {body[:500]}") from e


def unwrap(result):
    if isinstance(result, dict) and "data" in result and "id" not in result:
        return result["data"]
    return result


def wait_idle(session_id: str) -> None:
    deadline = time.time() + MAX_WAIT_SEC
    while time.time() < deadline:
        status = unwrap(api("GET", "/session/status"))
        info = status.get(session_id, {}) if isinstance(status, dict) else {}
        if info.get("type") != "busy":
            return
        time.sleep(POLL_INTERVAL)
    raise TimeoutError(f"session {session_id} still busy after {MAX_WAIT_SEC}s")


def list_pending_interacts(session_id: str) -> list[dict]:
    items = unwrap(api("GET", f"/interact?sessionID={session_id}"))
    if not isinstance(items, list):
        return []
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
            answers.append(["自动测试选择"])
    api("POST", f"/interact/{rid}/reply", {"answers": answers})
    print(f"  replied interact {rid} ({len(answers)} answers)")


def message_tools(session_id: str) -> tuple[list[str], bool]:
    msgs = unwrap(api("GET", f"/session/{session_id}/message"))
    tools: list[str] = []
    has_todowrite_ok = False
    if not isinstance(msgs, list):
        return tools, False
    for msg in msgs:
        agent = (msg.get("info") or {}).get("agent", "")
        for part in msg.get("parts") or []:
            if part.get("type") != "tool":
                continue
            name = (part.get("tool") or "").lower()
            tools.append(name)
            if name == "todowrite":
                st = part.get("state") or {}
                out = str(st.get("output", ""))
                if st.get("status") == "completed" and '"error"' not in out:
                    has_todowrite_ok = True
    return tools, has_todowrite_ok


def run_case(name: str, prompt: str, expect_todos: bool = True) -> bool:
    print(f"\n=== {name} ===")
    session = unwrap(
        api(
            "POST",
            f"/session?directory={urllib.parse.quote(WORKDIR)}",
            {"title": name, "userId": "usr_default"},
        )
    )
    sid = session["id"]
    print(f"session={sid}")

    api(
        "POST",
        f"/session/{sid}/prompt_async?directory={urllib.parse.quote(WORKDIR)}",
        prompt_body(prompt),
    )

    deadline = time.time() + MAX_WAIT_SEC
    todos: list = []
    while time.time() < deadline:
        for req in list_pending_interacts(sid):
            if req.get("type") in ("question", "ask_question"):
                auto_reply_question(req)
                time.sleep(1)
        todos = unwrap(api("GET", f"/session/{sid}/todo")) or []
        tools, has_tw = message_tools(sid)
        if expect_todos and (len(todos) >= 2 or has_tw):
            web = "websearch" in tools or "webfetch" in tools
            print(f"PASS: todos={len(todos)} web_research={web} tools_tail={tools[-10:]}")
            for i, t in enumerate(todos[:5], 1):
                print(f"  {i}. [{t.get('status')}] {t.get('content', '')[:80]}")
            return True
        if not expect_todos and len(todos) == 0 and not has_tw:
            status = unwrap(api("GET", "/session/status"))
            info = status.get(sid, {}) if isinstance(status, dict) else {}
            if info.get("type") != "busy":
                print("PASS: conversational, no todos")
                return True
        time.sleep(POLL_INTERVAL)
    tools, _ = message_tools(sid)
    print(f"FAIL: timeout todos={len(todos)} tools={tools}")
    return False


def main() -> int:
    ok = True
    ok &= run_case(
        "plan-local-task",
        "帮我梳理一份「AgentRT Plan 模式待办收束」的落地计划，需要可执行步骤。",
        expect_todos=True,
    )
    ok &= run_case(
        "plan-external-research",
        "帮我生成一份卫宁健康的投资分析计划（不要写完整报告，只做规划）。",
        expect_todos=True,
    )
    ok &= run_case("plan-greeting", "你好", expect_todos=False)
    ok &= run_case("plan-who-are-you", "你是谁", expect_todos=False)
    print("\n" + ("ALL PASSED" if ok else "SOME FAILED"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
