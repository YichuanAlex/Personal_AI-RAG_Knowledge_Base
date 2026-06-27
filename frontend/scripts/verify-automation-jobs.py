#!/usr/bin/env python3
"""创建三种调度类型的自动化 job，并手动触发验证执行。"""
from __future__ import annotations

import json
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timedelta

BASE = "http://127.0.0.1:5800/api/automations"
DIR = "/Users/kami/workspace/ihs_agtjava/default"
AGENT = "build"
PROMPT = "请只回复一行文字：JOB_OK。不要调用任何工具。"
POLL_INTERVAL_SEC = 3
POLL_TIMEOUT_SEC = 180


def post(path: str, body: dict) -> dict:
    req = urllib.request.Request(
        f"{BASE}{path}",
        data=json.dumps(body).encode(),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        payload = json.load(resp)
    if not payload.get("success"):
        raise RuntimeError(payload.get("message") or f"POST {path} failed")
    return payload["data"]


def upsert_job(
    name: str,
    display_name: str,
    schedule_mode: str,
    schedule_ui: dict,
    *,
    cron_expr: str | None = None,
    interval_expr: str | None = None,
    once_at_ms: int | None = None,
) -> dict:
    body = {
        "directory": DIR,
        "name": name,
        "displayName": display_name,
        "agent": AGENT,
        "prompt": PROMPT,
        "enabled": True,
        "scheduleMode": schedule_mode,
        "scheduleUi": schedule_ui,
    }
    if cron_expr:
        body["cronExpr"] = cron_expr
    if interval_expr:
        body["intervalExpr"] = interval_expr
    if once_at_ms is not None:
        body["onceAtMs"] = once_at_ms
    return post("/upsert", body)


def trigger(job_key: str) -> str:
    data = post("/trigger", {"jobKey": job_key, "directory": DIR})
    return data["todoId"]


def wait_completed(job_key: str, todo_id: str) -> dict:
    deadline = time.time() + POLL_TIMEOUT_SEC
    last = None
    while time.time() < deadline:
        detail = post("/detail", {"jobKey": job_key, "directory": DIR})
        last = detail
        last_run = detail.get("lastRun") or {}
        status = last_run.get("status")
        if status in ("completed", "failed", "killed", "timeout"):
            return detail
        print(f"  … todo={todo_id} 等待中 (lastRun={status or 'none'})", flush=True)
        time.sleep(POLL_INTERVAL_SEC)
    raise TimeoutError(f"job {job_key} 在 {POLL_TIMEOUT_SEC}s 内未完成")


def main() -> int:
    future = datetime.now() + timedelta(days=1)
    future = future.replace(hour=10, minute=0, second=0, microsecond=0)
    once_date = future.strftime("%Y-%m-%d")
    once_time = future.strftime("%H:%M")
    once_at_ms = int(future.timestamp() * 1000)

    jobs = [
        {
            "name": "schedule-demo-cycle",
            "displayName": "演示-周期(每天)",
            "scheduleMode": "CRON",
            "cronExpr": "0 5 9 * * ?",
            "scheduleUi": {
                "mode": "cycle",
                "cycleKind": "daily",
                "hour": 9,
                "minute": 5,
            },
        },
        {
            "name": "schedule-demo-interval",
            "displayName": "演示-间隔(4h)",
            "scheduleMode": "CRON",
            "cronExpr": "0 0 0/4 ? * MON,WED,FRI",
            "scheduleUi": {
                "mode": "interval",
                "intervalHours": 4,
                "weekdays": [1, 3, 5],
            },
        },
        {
            "name": "schedule-demo-once",
            "displayName": "演示-单次",
            "scheduleMode": "ONCE",
            "onceAtMs": once_at_ms,
            "scheduleUi": {
                "mode": "once",
                "onceDate": once_date,
                "onceTime": once_time,
            },
        },
    ]

    results = []
    for spec in jobs:
        print(f"\n=== 创建/更新: {spec['displayName']} ===")
        view = upsert_job(
            spec["name"],
            spec["displayName"],
            spec["scheduleMode"],
            spec["scheduleUi"],
            cron_expr=spec.get("cronExpr"),
            interval_expr=spec.get("intervalExpr"),
            once_at_ms=spec.get("onceAtMs"),
        )
        job_key = view["jobKey"]
        print(f"  jobKey: {job_key}")
        print(f"  scheduleLabel: {view.get('scheduleLabel')}")
        print(f"  triggerType: {view.get('triggerType')}  expr: {view.get('triggerExpr')}")

        print("  手动触发测试运行…")
        todo_id = trigger(job_key)
        print(f"  todoId: {todo_id}")

        detail = wait_completed(job_key, todo_id)
        last_run = detail.get("lastRun") or {}
        status = last_run.get("status")
        summary = (last_run.get("summary") or "")[:120]
        ok = status == "completed"
        print(f"  执行结果: {status}")
        if summary:
            print(f"  summary: {summary}")
        results.append(
            {
                "name": spec["displayName"],
                "jobKey": job_key,
                "scheduleLabel": view.get("scheduleLabel"),
                "status": status,
                "ok": ok,
            }
        )

    print("\n========== 汇总 ==========")
    all_ok = True
    for r in results:
        mark = "PASS" if r["ok"] else "FAIL"
        print(f"[{mark}] {r['name']} | {r['scheduleLabel']} | {r['status']}")
        all_ok = all_ok and r["ok"]

    return 0 if all_ok else 1


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (urllib.error.URLError, TimeoutError, RuntimeError) as e:
        print(f"ERROR: {e}", file=sys.stderr)
        raise SystemExit(1)
