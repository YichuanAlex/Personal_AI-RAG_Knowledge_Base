"""TFS 配置 — clis/tfs/config/tfs.yaml"""
from __future__ import annotations

import json
import os
import re
from dataclasses import dataclass
from typing import Any

import yaml

from .paths import resolve_config_file, state_file

TFS_COLLECTIONS = ("WINNING-6.0", "WN_PH-Platform", "WN_TECH", "wn_his")
DEFAULT_COLLECTION = "WINNING-6.0"
_ENV_REF = re.compile(r"^\$\{([A-Za-z_][A-Za-z0-9_]*)\}$")


def expand_env(value: str) -> str:
    m = _ENV_REF.match((value or "").strip())
    if m:
        return os.environ.get(m.group(1), "")
    return value


@dataclass
class TfsProjectConfig:
    url: str
    collection: str
    project: str
    pat: str


def load_raw_config() -> dict[str, Any]:
    path = resolve_config_file("tfs.yaml", "TFS_CONFIG_FILE", "tfs.yaml")
    if path.is_file():
        with path.open(encoding="utf-8") as f:
            data = yaml.safe_load(f) or {}
            if isinstance(data, dict):
                return data
    return {}


def get_current_collection(cfg: dict[str, Any]) -> str:
    sp = state_file()
    if sp.is_file():
        try:
            state = json.loads(sp.read_text(encoding="utf-8"))
            name = state.get("currentCollection")
            if name in TFS_COLLECTIONS:
                return name
        except (json.JSONDecodeError, OSError):
            pass
    coll = cfg.get("collections") or {}
    return coll.get("default") or DEFAULT_COLLECTION


def set_current_collection(name: str) -> dict[str, Any]:
    if name not in TFS_COLLECTIONS:
        return {
            "success": False,
            "error": f"无效的集合: {name}。可用: {', '.join(TFS_COLLECTIONS)}",
        }
    previous = get_current_collection(load_raw_config())
    sp = state_file()
    sp.parent.mkdir(parents=True, exist_ok=True)
    sp.write_text(
        json.dumps({"currentCollection": name}, ensure_ascii=False, indent=2),
        encoding="utf-8",
    )
    return {
        "success": True,
        "previous": previous,
        "current": name,
        "available": list(TFS_COLLECTIONS),
    }


def resolve_project(project_id: str | None, cfg: dict[str, Any]) -> TfsProjectConfig:
    projects = cfg.get("projects") or {}
    key = (project_id or "").strip() or cfg.get("defaultProject") or "default"
    block = projects.get(key)
    if not block and key != "default":
        block = projects.get(cfg.get("defaultProject", ""))
    if not block:
        block = {
            "url": os.environ.get("TFS_URL", ""),
            "project": os.environ.get("TFS_PROJECT", ""),
        }

    url = (block.get("url") or os.environ.get("TFS_URL", "")).rstrip("/")
    collection = get_current_collection(cfg)
    project = (block.get("project") or os.environ.get("TFS_PROJECT", "")).strip().strip("/")
    pat_env = (block.get("patEnv") or "TFS_PAT").strip()
    pat_raw = block.get("pat") or os.environ.get(pat_env) or os.environ.get("TFS_PAT") or ""
    pat = expand_env(str(pat_raw)).strip() if pat_raw else ""

    if not url or not collection or not project:
        raise ValueError(
            f"TFS 未配置完整（projectId={key}）。请编辑 clis/tfs/config/tfs.yaml"
        )
    if not pat:
        raise ValueError(f"TFS PAT 未配置：环境变量 {pat_env} 或 tfs.yaml 中 pat")

    return TfsProjectConfig(url=url, collection=collection, project=project, pat=pat)


def get_query_by_name(cfg: dict[str, Any], query_name: str) -> dict[str, Any] | None:
    for q in cfg.get("queries") or []:
        if isinstance(q, dict) and q.get("name") == query_name:
            return q
    return None
