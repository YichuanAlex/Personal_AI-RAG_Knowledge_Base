#!/usr/bin/env python3
"""
群组讨论 · 成员头像/独立气泡 E2E

TC1  dgspace 静态资源：五席 + stkhds 的 avatar.svg 均可访问
TC2  Agent 目录：seat-* 含 displayName 与可解析 avatarUrl（无 .agent/.agent 重复）
TC3  群组详情：stock-team 五席成员含 displayName + avatarUrl
TC4  会话落盘：主会话普通 assistant（stkhds + seat-emolin 等），父会话无 task
TC5  可选 live：新建会话走 v0.4 单席 emolin（--with-live，依赖 LLM，约 2–3 分钟）

用法：
  python3 scripts/group-discussion-avatar-e2e.py
  python3 scripts/group-discussion-avatar-e2e.py --with-live
  python3 scripts/group-discussion-avatar-e2e.py --session ses_xxx
"""

from __future__ import annotations

import argparse
import json
import os
import random
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = os.environ.get("AGENTRT_E2E_BASE", "http://127.0.0.1:5700/agentrt")
WORKDIR = os.environ.get("AGENTRT_E2E_DIRECTORY", "dgspace")
USER_ID = os.environ.get("AGENTRT_E2E_USER_ID", "admin")
CHATMSG = os.environ.get("AGENTRT_E2E_CHATMSG", "http://127.0.0.1:3700")
GROUP_ID = os.environ.get("AGENTRT_E2E_GROUP", "stock-team")
REF_SESSION = os.environ.get(
    "AGENTRT_E2E_REF_SESSION",
    "ses_baa7530914f347e8aea89de15e",
)
POLL_INTERVAL = 2
LIVE_TIMEOUT = int(os.environ.get("AGENTRT_E2E_LIVE_TIMEOUT", "180"))

SEATS = ["emolin", "ldrone", "lngtwo", "fundfl", "riskct"]
SEAT_DISPLAY = {
    "emolin": "情绪主线席",
    "ldrone": "龙头研判席",
    "lngtwo": "补涨策略席",
    "fundfl": "资金验真席",
    "riskct": "风控排雷席",
}
AVATAR_ASSET_PATHS = {
    "emolin": "doppel/admin/emolin/.agent/person/avatar.svg",
    "ldrone": "doppel/admin/ldrone/.agent/person/avatar.svg",
    "lngtwo": "doppel/admin/lngtwo/.agent/person/avatar.svg",
    "fundfl": "doppel/admin/fundfl/.agent/person/avatar.svg",
    "riskct": "doppel/admin/riskct/.agent/person/avatar.svg",
    "stkhds": "agents/stkhds/.agent/person/avatar.svg",
}


def enc_dir() -> str:
    return urllib.parse.quote(WORKDIR, safe="")


def api(
    method: str,
    path: str,
    body: dict | None = None,
    timeout: int = 60,
    *,
    with_user: bool = True,
) -> object:
    url = f"{BASE}{path}"
    if "directory=" not in url:
        sep = "&" if "?" in url else "?"
        url = f"{url}{sep}directory={enc_dir()}"
    headers = {"Content-Type": "application/json"}
    if with_user:
        headers["X-Agentrt-User-Id"] = USER_ID
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        body_text = e.read().decode(errors="replace")
        raise RuntimeError(f"{method} {path} -> HTTP {e.code}: {body_text[:800]}") from e


def unwrap_list(data: object) -> list:
    if isinstance(data, list):
        return data
    if isinstance(data, dict):
        inner = data.get("data")
        if isinstance(inner, list):
            return inner
    return []


def unwrap_obj(data: object) -> dict:
    if isinstance(data, dict):
        if "data" in data and isinstance(data["data"], dict):
            return data["data"]
        return data
    return {}


def fetch_asset(path: str) -> tuple[int, str | None]:
    q = urllib.parse.urlencode({"path": path})
    url = f"{BASE}/dgspace/asset?{q}"
    req = urllib.request.Request(url, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            return resp.status, resp.headers.get("Content-Type")
    except urllib.error.HTTPError as e:
        return e.code, None


def ping_services() -> bool:
    try:
        with urllib.request.urlopen(f"{BASE.rstrip('/')}/ping", timeout=5) as r:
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


def session_busy(session_id: str) -> bool:
    status = api("GET", "/session/status")
    info = status.get(session_id, {}) if isinstance(status, dict) else {}
    return info.get("type") == "busy"


def wait_idle(session_id: str, timeout: int, label: str) -> bool:
    print(f"  .. wait [{label}] max {timeout}s")
    deadline = time.time() + timeout
    while time.time() < deadline:
        if not session_busy(session_id):
            print(f"  .. ok [{label}]")
            return True
        time.sleep(POLL_INTERVAL)
    print(f"  TIMEOUT [{label}]")
    return False


def list_messages(session_id: str) -> list[dict]:
    return unwrap_list(api("GET", f"/session/{session_id}/message"))


def _message_agent(msg: dict) -> str:
    agent = msg.get("agent")
    if agent:
        return str(agent)
    info = msg.get("info") or {}
    return str(info.get("agent") or "")


def _assistant_text_len(msg: dict) -> int:
    total = 0
    for part in msg.get("parts") or []:
        if part.get("type") == "text":
            total += len(part.get("text") or "")
    return total


def analyze_messages(msgs: list[dict]) -> dict:
    out = {
        "member_assistants": [],
        "coordinator_assistants": 0,
        "legacy_group_messages": [],
        "host_turns": 0,
        "host_relays": 0,
        "task_tools": 0,
        "group_dispatch": 0,
    }
    for msg in msgs:
        role = msg.get("role") or (msg.get("info") or {}).get("messageType")
        if str(role).lower() in ("assistant", "assistant_message"):
            agent = _message_agent(msg)
            text_len = _assistant_text_len(msg)
            if agent in ("stkhds",) or agent.endswith("stkhds"):
                out["coordinator_assistants"] += 1
            elif agent.startswith("seat-") or agent in SEATS:
                out["member_assistants"].append({"agent": agent, "text_len": text_len})
        for part in msg.get("parts") or []:
            ptype = part.get("type")
            if ptype == "tool":
                tool = (part.get("tool") or "").split("<")[0].lower()
                if tool == "task":
                    out["task_tools"] += 1
                if tool == "group_dispatch":
                    out["group_dispatch"] += 1
            if ptype != "text":
                continue
            meta = part.get("metadata") or {}
            kind = meta.get("kind")
            if kind == "group.message":
                out["legacy_group_messages"].append(
                    {
                        "speaker": meta.get("speaker"),
                        "text_len": len(part.get("text") or ""),
                    }
                )
            elif kind == "host.turn":
                out["host_turns"] += 1
            elif kind == "host.relay":
                out["host_relays"] += 1
    return out


# ── TC1 ──


def tc1_static_assets() -> bool:
    print("\n=== TC1: dgspace avatar.svg 静态资源 ===")
    ok = True
    for seat, path in AVATAR_ASSET_PATHS.items():
        code, ctype = fetch_asset(path)
        if code == 200 and ctype and "svg" in ctype:
            print(f"  PASS: {seat} -> {code} {ctype}")
        else:
            print(f"  FAIL: {seat} -> {code} {ctype}")
            ok = False
    return ok


# ── TC2 ──


def tc2_agent_catalog() -> bool:
    print("\n=== TC2: /agent 分身目录 avatarUrl ===")
    agents = unwrap_list(api("GET", "/agent"))
    by_name = {a.get("name"): a for a in agents if isinstance(a, dict)}
    ok = True
    for seat in SEATS:
        key = f"seat-{seat}"
        agent = by_name.get(key)
        if not agent:
            print(f"  FAIL: missing agent {key}")
            ok = False
            continue
        av = agent.get("__avatar") or {}
        url = av.get("avatarUrl") or ""
        display = agent.get("display_name") or ""
        if display != SEAT_DISPLAY.get(seat):
            print(f"  FAIL: {key} display_name={display!r} expected {SEAT_DISPLAY[seat]!r}")
            ok = False
        if ".agent/.agent" in url:
            print(f"  FAIL: {key} avatarUrl has duplicated .agent: {url}")
            ok = False
        elif not url.startswith("/agentrt/dgspace/asset?"):
            print(f"  FAIL: {key} bad avatarUrl: {url}")
            ok = False
        else:
            print(f"  PASS: {key} {display} avatar ok")
    stk = by_name.get("stkhds")
    if not stk:
        print("  FAIL: missing stkhds")
        ok = False
    else:
        url = (stk.get("__avatar") or {}).get("avatarUrl") or ""
        if "agents%2Fstkhds" not in url and "agents/stkhds" not in url:
            print(f"  FAIL: stkhds avatarUrl: {url}")
            ok = False
        else:
            print(f"  PASS: stkhds avatar ok")
    return ok


# ── TC3 ──


def tc3_group_members() -> bool:
    print("\n=== TC3: /group/stock-team 成员 displayName + avatarUrl ===")
    detail = unwrap_obj(api("GET", f"/group/{GROUP_ID}"))
    members = detail.get("members") or []
    by_id = {m.get("id"): m for m in members if isinstance(m, dict)}
    ok = True
    for seat in SEATS:
        m = by_id.get(seat)
        if not m:
            print(f"  FAIL: missing member {seat}")
            ok = False
            continue
        dn = m.get("displayName") or ""
        url = m.get("avatarUrl") or ""
        if dn != SEAT_DISPLAY.get(seat):
            print(f"  FAIL: {seat} displayName={dn!r}")
            ok = False
        elif not url.startswith("/agentrt/dgspace/asset?"):
            print(f"  FAIL: {seat} avatarUrl missing")
            ok = False
        else:
            print(f"  PASS: {seat} {dn}")
    return ok


# ── TC4 ──


def tc4_session_messages(session_id: str) -> bool:
    print(f"\n=== TC4: 主会话普通 assistant / 无 task ({session_id}) ===")
    msgs = list_messages(session_id)
    if not msgs:
        print("  FAIL: no messages")
        return False
    stats = analyze_messages(msgs)
    ok = True
    if stats["coordinator_assistants"] < 1:
        print("  FAIL: no stkhds assistant turn")
        ok = False
    else:
        print(f"  PASS: coordinator assistant turns={stats['coordinator_assistants']}")
    members = stats["member_assistants"]
    if not members:
        print("  FAIL: no member assistant turn (seat-* / emolin)")
        ok = False
    else:
        for m in members:
            agent = m.get("agent")
            tl = m.get("text_len", 0)
            if tl < 5:
                print(f"  FAIL: weak member assistant agent={agent} text_len={tl}")
                ok = False
            else:
                print(f"  PASS: member assistant agent={agent} text_len={tl}")
    if stats["legacy_group_messages"]:
        print(f"  WARN: legacy group.message parts={len(stats['legacy_group_messages'])} (v0.4 不应再产生)")
    if stats["host_turns"] + stats["host_relays"] > 0:
        print(f"  WARN: legacy host.turn/relay (turn={stats['host_turns']} relay={stats['host_relays']})")
    if stats["task_tools"] > 0:
        print(f"  FAIL: parent session has {stats['task_tools']} task tool(s)")
        ok = False
    else:
        print("  PASS: no task in parent session")
    if stats["group_dispatch"] > 0:
        print(f"  FAIL: has group_dispatch={stats['group_dispatch']}")
        ok = False
    return ok


# ── TC5 live ──


def tc5_live_discussion() -> tuple[bool, str | None]:
    print("\n=== TC5: live v0.4 单席 emolin（主会话普通 turn）===")
    tag = f"{int(time.time())}-{random.randint(1000, 9999)}"
    session = unwrap_obj(api("POST", "/session", {"title": f"e2e-group-{tag}", "userId": USER_ID}))
    sid = session.get("id")
    if not sid:
        print(f"  FAIL: create session: {session}")
        return False, None
    print(f"  session={sid}")

    api("POST", f"/group/{GROUP_ID}/start", {"sessionId": sid})
    status = unwrap_obj(api("GET", f"/group/status?sessionId={sid}"))
    if not status.get("bound"):
        print(f"  FAIL: group not bound: {status}")
        return False, sid

    prompt = (
        "【E2E】v0.4：正文开题 → relay_queue set members=[emolin] hints=[请先一句话定调] → end_turn。"
        "禁止 task、group_dispatch。议题：今日是否适合短线（测试即可）。"
    )
    api(
        "POST",
        f"/session/{sid}/prompt_async",
        {
            "parts": [{"type": "text", "text": prompt}],
            "agent": "stkhds",
            "model": {"providerID": "wxp-dashscope", "modelID": "glm-5.1"},
        },
        timeout=30,
    )
    if not wait_idle(sid, LIVE_TIMEOUT, "group discussion"):
        return False, sid

    ok = tc4_session_messages(sid)
    return ok, sid


def main() -> int:
    parser = argparse.ArgumentParser(description="Group discussion avatar/bubble E2E")
    parser.add_argument("--with-live", action="store_true", help="运行 TC5 LLM 实况（较慢）")
    parser.add_argument("--session", default=REF_SESSION, help="TC4 参考会话 ID")
    parser.add_argument("--skip-tc4", action="store_true")
    args = parser.parse_args()

    print(f"BASE={BASE} WORKDIR={WORKDIR} USER={USER_ID}")
    print(f"GROUP={GROUP_ID} REF_SESSION={args.session}")

    if not ping_services():
        print("\n请先启动: devctl.sh restart agt2java && devctl.sh restart chatmsg")
        return 2

    results: dict[str, bool] = {}
    t0 = time.time()

    results["tc1"] = tc1_static_assets()
    results["tc2"] = tc2_agent_catalog()
    results["tc3"] = tc3_group_members()

    if not args.skip_tc4:
        results["tc4"] = tc4_session_messages(args.session)
    else:
        print("\n=== TC4: skipped ===")

    live_sid: str | None = None
    if args.with_live:
        passed, live_sid = tc5_live_discussion()
        results["tc5"] = passed

    ok = all(results.values())
    print(f"\n--- Summary ({int(time.time() - t0)}s) ---")
    for name, passed in results.items():
        print(f"  {'PASS' if passed else 'FAIL'} {name}")
    if live_sid:
        print(f"  live session: {CHATMSG}/session/{live_sid}")
    print("\n" + ("ALL E2E PASSED" if ok else "SOME E2E FAILED"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
