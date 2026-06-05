from __future__ import annotations

import json
from typing import Any


def ok(data: Any = None) -> dict[str, Any]:
    return {"success": True, "data": data}


def fail(error: str) -> dict[str, Any]:
    return {"success": False, "error": error}


def dumps(envelope: dict[str, Any], json_mode: bool) -> str:
    if json_mode:
        return json.dumps(envelope, ensure_ascii=False, indent=2, default=str)
    if not envelope.get("success"):
        return f"错误: {envelope.get('error', 'unknown')}"
    data = envelope.get("data")
    if isinstance(data, str):
        return data
    return json.dumps(data, ensure_ascii=False, indent=2, default=str)
