"""本组目录 clis/tfs/ — 配置与状态均在此文件夹内。"""
from __future__ import annotations

import os
from pathlib import Path


def group_root() -> Path:
    return Path(__file__).resolve().parents[1]


def resolve_config_file(filename: str, env_var: str, user_fallback: str) -> Path:
    override = os.environ.get(env_var, "").strip()
    if override:
        return Path(override).expanduser()
    bundled = group_root() / "config" / filename
    if bundled.is_file():
        return bundled
    return Path.home().expanduser() / ".agentrt" / "clis" / user_fallback


def state_file() -> Path:
    env = os.environ.get("TFS_STATE_FILE", "").strip()
    if env:
        return Path(env).expanduser()
    return group_root() / "config" / "collection.state.json"
