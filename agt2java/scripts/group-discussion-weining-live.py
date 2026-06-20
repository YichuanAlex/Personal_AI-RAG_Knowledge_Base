#!/usr/bin/env python3
"""stock-team 实况会商 E2E — 卫宁健康投资价值，默认最长 10 分钟。"""

from __future__ import annotations

import json
import os
import random
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = os.environ.get("AGENTRT_E2E_BASE", "http://127.0.0.1:5700/agentrt")
WORKDIR = os.environ.get("AGENTRT_E2E_DIRECTORY", "dgspace")
USER_ID = os.environ.get("AGENTRT_E2E_USER_ID", "admin")
GROUP_ID = os.environ.get("AGENTRT_E2E_GROUP", "stock-team")
CHATMSG = os.environ.get("AGENTRT_E2E_CHATMSG", "http://127.0.0.1:3700")
MAX_WAIT_SEC = int(os.environ.get("AGENTRT_E2E_LIVE_TIMEOUT", "600"))
POLL_INTERVAL = 3

SEATS = ["emolin", "ldrone", "lngtwo", "fundfl", "riskct"]
TOPIC = os.environ.get(
    "E2E_TOPIC",
    "请小组对卫宁健康（300253）展开会商：是否有短线投资价值？"
    "需覆盖情绪主线、龙一/中军、龙二补涨、资金验真、风控排雷，最后总管结合各席发言汇总收尾。"
    "多轮 relay，讨论阶段禁止 task。",
)


def enc_dir() -> str:
    return urllib.parse.quote(WORKDIR, safe="")


def api(method: str, path: str, body: dict | None = None, timeout: int = 120) -> object:
    url = f"{BASE}{path}"
    if "directory=" not in url:
        sep = "&" if "?" in url else "?"
        url = f"{url}{sep}directory={enc_dir()}"
    headers = {"Content-Type": "application/json", "X-Agentrt-User-Id": USER_ID}
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method, headers=headers)
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        raw = resp.read().decode()
        return json.loads(raw) if raw else {}


def unwrap(data: object) -> dict:
    if isinstance(data, dict):
        if isinstance(data.get("data"), dict):
            return data["data"]
        return data
    return {}


def session_busy(session_id: str) -> bool:
    status = api("GET", "/session/status")
    info = status.get(session_id, {}) if isinstance(status, dict) else {}
    return info.get("type") == "busy"


def list_messages(session_id: str) -> list[dict]:
    data = api("GET", f"/session/{session_id}/message")
    if isinstance(data, list):
        return data
    if isinstance(data, dict) and isinstance(data.get("data"), list):
        return data["data"]
    return []


def msg_agent(msg: dict) -> str:
    agent = msg.get("agent")
    if agent:
        return str(agent)
    return str((msg.get("info") or {}).get("agent") or "")


def msg_role(msg: dict) -> str:
    role = msg.get("role")
    if role:
        return str(role).lower()
    return str((msg.get("info") or {}).get("messageType") or "").lower()


def assistant_text(msg: dict) -> str:
    chunks = []
    for part in msg.get("parts") or []:
        if part.get("type") == "text":
            chunks.append(part.get("text") or "")
    return "".join(chunks).strip()


def summarize(msgs: list[dict]) -> dict:
    stats = {
        "coordinator": 0,
        "members": {},
        "total_assistant_chars": 0,
    }
    for msg in msgs:
        if msg_role(msg) not in ("assistant", "assistant_message"):
            continue
        agent = msg_agent(msg)
        text = assistant_text(msg)
        n = len(text)
        stats["total_assistant_chars"] += n
        if agent == "stkhds":
            stats["coordinator"] += 1
        elif agent.startswith("seat-") or agent in SEATS:
            stats["members"][agent] = stats["members"].get(agent, 0) + 1
    return stats


def print_progress(session_id: str, elapsed: int) -> dict:
    msgs = list_messages(session_id)
    stats = summarize(msgs)
    members = stats["members"]
    print(
        f"  [{elapsed:4d}s] coordinator={stats['coordinator']} "
        f"members={len(members)} chars={stats['total_assistant_chars']} "
        f"agents={sorted(members.keys())}"
    )
    return stats


def wait_discussion(session_id: str, max_sec: int) -> dict:
    print(f"\n=== 等待会商推进（最长 {max_sec}s）===")
    start = time.time()
    last_chars = -1
    idle_rounds = 0
    final = {}
    while True:
        elapsed = int(time.time() - start)
        if elapsed >= max_sec:
            print(f"  到达时间上限 {max_sec}s，结束等待")
            break
        busy = session_busy(session_id)
        stats = print_progress(session_id, elapsed)
        final = stats
        if stats["total_assistant_chars"] == last_chars:
            idle_rounds += 1
        else:
            idle_rounds = 0
            last_chars = stats["total_assistant_chars"]
        # 至少 2 席成员 + 总管各 1 轮，且连续 idle 3 轮
        done = (
            stats["coordinator"] >= 1
            and len(stats["members"]) >= 2
            and not busy
            and idle_rounds >= 3
        )
        if done:
            print("  会商已收敛（多席发言 + 会话 idle）")
            break
        time.sleep(POLL_INTERVAL)
    return final


def main() -> int:
    print(f"BASE={BASE} WORKDIR={WORKDIR} GROUP={GROUP_ID} MAX={MAX_WAIT_SEC}s")
    print(f"TOPIC={TOPIC[:80]}...")

    tag = f"{int(time.time())}-{random.randint(1000, 9999)}"
    session = unwrap(api("POST", "/session", {"title": f"卫宁健康会商-{tag}", "userId": USER_ID}))
    sid = session.get("id")
    if not sid:
        print(f"FAIL: create session: {session}")
        return 1
    print(f"session={sid}")

    started = unwrap(api("POST", f"/group/{GROUP_ID}/start", {"sessionId": sid}))
    print(f"group start: {started.get('coordinator')} bound={started.get('groupId')}")

    status = unwrap(api("GET", f"/group/status?sessionId={sid}"))
    if not status.get("bound"):
        print(f"FAIL: group not bound: {status}")
        return 1
    print(f"phase={status.get('phase')} relay_remaining={status.get('relayRemaining', status.get('relay_remaining'))}")

    api(
        "POST",
        f"/session/{sid}/prompt_async",
        {
            "parts": [{"type": "text", "text": TOPIC}],
            "agent": "stkhds",
            "model": {"providerID": "wxp-dashscope", "modelID": "glm-5.1"},
        },
        timeout=30,
    )
    print("已提交开题 prompt → stkhds")

    final = wait_discussion(sid, MAX_WAIT_SEC)
    status = unwrap(api("GET", f"/group/status?sessionId={sid}"))

    print("\n=== 最终状态 ===")
    print(json.dumps(
        {
            "sessionId": sid,
            "chatUrl": f"{CHATMSG}/session/{sid}",
            "phase": status.get("phase"),
            "controlMode": status.get("controlMode"),
            "round": status.get("round"),
            "activeMember": status.get("activeMember"),
            "relayRemaining": status.get("relayRemaining", status.get("relay_remaining")),
            "stats": final,
        },
        ensure_ascii=False,
        indent=2,
    ))

    ok = final.get("coordinator", 0) >= 1 and len(final.get("members", {})) >= 2
    print("\n" + ("E2E PASS" if ok else "E2E INCOMPLETE — 可打开 chatUrl 查看"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
