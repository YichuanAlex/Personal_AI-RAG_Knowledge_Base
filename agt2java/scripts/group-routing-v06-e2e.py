#!/usr/bin/env python3
"""
v0.6 群组用户路由 E2E（API 层，不依赖 LLM）

TC1  group/start + status bound
TC2  用户队列入队携带 groupRouting
TC3  prompt_async 接受 discuss groupRouting（可选 --with-prompt）

用法：
  python3 scripts/group-routing-v06-e2e.py
  python3 scripts/group-routing-v06-e2e.py --with-prompt
"""

from __future__ import annotations

import argparse
import json
import os
import random
import sys
import urllib.error
import urllib.parse
import urllib.request

BASE = os.environ.get("AGENTRT_E2E_BASE", "http://127.0.0.1:5700/agentrt")
WORKDIR = os.environ.get("AGENTRT_E2E_DIRECTORY", "dgspace")
USER_ID = os.environ.get("AGENTRT_E2E_USER_ID", "admin")
GROUP_ID = os.environ.get("AGENTRT_E2E_GROUP", "stock-team")


def enc_dir() -> str:
    return urllib.parse.quote(WORKDIR, safe="")


def api(method: str, path: str, body: dict | None = None, timeout: int = 60) -> object:
    url = f"{BASE}{path}"
    if "directory=" not in url:
        sep = "&" if "?" in url else "?"
        url = f"{url}{sep}directory={enc_dir()}"
    headers = {"Content-Type": "application/json", "X-Agentrt-User-Id": USER_ID}
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        body_text = e.read().decode(errors="replace")
        raise RuntimeError(f"HTTP {e.code} {path}: {body_text}") from e


def unwrap(data: object) -> object:
    if isinstance(data, dict) and "data" in data:
        return data["data"]
    return data


def ok(name: str) -> None:
    print(f"  ✓ {name}")


def fail(name: str, msg: str) -> None:
    print(f"  ✗ {name}: {msg}")
    sys.exit(1)


def tc_health() -> None:
    try:
        groups = unwrap(api("GET", "/group"))
        if not isinstance(groups, list) or not groups:
            fail("backend reachable", f"empty group list: {groups!r}")
        ok("backend reachable")
    except Exception as e:
        fail("backend reachable", str(e))


def tc_group_start() -> str:
    sid = f"ses_v06_{random.randint(100000, 999999)}"
    out = unwrap(api("POST", f"/group/{GROUP_ID}/start", {"sessionId": sid}))
    if not isinstance(out, dict) or out.get("sessionId") != sid:
        fail("group/start", str(out))
    st = unwrap(api("GET", f"/group/status?sessionId={sid}"))
    if not isinstance(st, dict) or not st.get("bound"):
        fail("group/status bound", str(st))
    ok(f"group/start bound session={sid}")
    return sid


def tc_user_queue_routing(sid: str) -> None:
    body = {
        "sessionId": sid,
        "text": "请结合上文续议",
        "groupRouting": {
            "mode": "host",
            "utteranceKind": "CONTINUE",
            "slashCommand": "continue",
            "source": "slash",
            "resolvedBy": "explicit",
        },
    }
    out = unwrap(api("POST", "/group/user-queue", body))
    if not isinstance(out, dict) or out.get("depth", 0) < 1:
        fail("user-queue enqueue", str(out))
    item = out.get("item") if isinstance(out.get("item"), dict) else {}
    if not item.get("groupRouting"):
        fail("user-queue routing persisted", str(out))
    q = unwrap(api("GET", f"/group/user-queue?sessionId={sid}"))
    if not isinstance(q, dict) or q.get("depth", 0) < 1:
        fail("user-queue depth", str(q))
    ok("user-queue carries groupRouting")


def tc_prompt_discuss_routing(sid: str) -> None:
    body = {
        "sessionID": sid,
        "agent": "stkhds",
        "model": {"providerID": "openai", "modelID": "glm-5.1"},
        "parts": [{"type": "text", "text": "卫宁健康值不值得短线关注"}],
        "groupRouting": {
            "mode": "host",
            "utteranceKind": "OPEN_TOPIC",
            "slashCommand": "discuss",
            "source": "slash",
            "resolvedBy": "explicit",
        },
    }
    url = f"{BASE}/session/{sid}/prompt_async?directory={enc_dir()}"
    headers = {"Content-Type": "application/json", "X-Agentrt-User-Id": USER_ID}
    req = urllib.request.Request(url, data=json.dumps(body).encode(), method="POST", headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            code = resp.status
    except urllib.error.HTTPError as e:
        code = e.code
        if code not in (204, 409, 423):
            fail("prompt_async discuss", f"HTTP {code}")
    if code not in (204, 409, 423):
        fail("prompt_async discuss", f"unexpected HTTP {code}")
    ok(f"prompt_async accepts discuss routing (HTTP {code})")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--with-prompt", action="store_true", help="run prompt_async TC")
    args = parser.parse_args()

    print("=== v0.6 Group Routing E2E (API) ===")
    tc_health()
    sid = tc_group_start()
    tc_user_queue_routing(sid)
    if args.with_prompt:
        tc_prompt_discuss_routing(sid)
    print("\nAll API checks passed.")


if __name__ == "__main__":
    main()
