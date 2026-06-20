#!/usr/bin/env python3
"""
v0.6 群组用户路由 · 浏览器 E2E 前置脚本

通过 API 创建 stock-team 会话并输出浏览器验收 URL 与检查清单。
配合 Cursor 内置浏览器或人工打开 test.html 完成 UI 验收。

用法：
  python3 scripts/group-routing-v06-browser-e2e.py
  python3 scripts/group-routing-v06-browser-e2e.py --json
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
CHATMSG = os.environ.get("AGENTRT_E2E_CHATMSG", "http://127.0.0.1:3700")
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
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        raw = resp.read().decode()
        return json.loads(raw) if raw else {}


def unwrap(data: object) -> object:
    if isinstance(data, dict) and "data" in data:
        return data["data"]
    return data


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--json", action="store_true", help="print JSON only")
    args = parser.parse_args()

    sid = f"ses_browser_{random.randint(100000, 999999)}"

    # 创建会话
    session = unwrap(api("POST", "/session", {"title": "v0.6 browser e2e"}))
    if isinstance(session, dict) and session.get("id"):
        sid = session["id"]

    started = unwrap(api("POST", f"/group/{GROUP_ID}/start", {"sessionId": sid}))
    if not isinstance(started, dict):
        print(f"FAIL: group start: {started!r}", file=sys.stderr)
        sys.exit(1)

    status = unwrap(api("GET", f"/group/status?sessionId={sid}"))
    if not isinstance(status, dict) or not status.get("bound"):
        print(f"FAIL: group not bound: {status!r}", file=sys.stderr)
        sys.exit(1)

    session_url = f"{CHATMSG}/session/{sid}"

    checklist = [
        "侧栏进入会话后，输入区下方出现五席成员 chip",
        "输入 /讨论 卫宁健康 并回车 → 发起 host 开题（groupRouting.discuss）",
        "点击某席 chip 后输入问题并发送 → direct 单席",
        "输入 @ 弹出成员列表，↑↓ 选择 Enter 确认",
        "busy 时普通消息应入队（队列 badge 增加）；direct @ 应抢占",
        "输入 /续议 → CONTINUE；/结束 → CLOSE_REQUEST",
        "同条混用 /讨论 与 @ 应被前端拒绝并提示",
    ]

    payload = {
        "sessionId": sid,
        "groupId": GROUP_ID,
        "directory": WORKDIR,
        "sessionUrl": session_url,
        "checklist": checklist,
    }

    if args.json:
        print(json.dumps(payload, ensure_ascii=False, indent=2))
        return

    print("=== v0.6 Group Routing Browser E2E Setup ===")
    print(f"sessionId: {sid}")
    print(f"bound:     {status.get('bound')}")
    print(f"URL:       {session_url}")
    print("\n--- UI 验收清单 ---")
    for i, item in enumerate(checklist, 1):
        print(f"  {i}. {item}")
    print("\nSetup OK — 请用内置浏览器打开上述 URL。")


if __name__ == "__main__":
    main()
