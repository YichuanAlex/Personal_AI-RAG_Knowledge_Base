from __future__ import annotations

import os
from pathlib import Path


def group_root() -> Path:
    return Path(__file__).resolve().parents[1]


def resolve_config_file() -> Path:
    override = os.environ.get("EMAIL_CONFIG_FILE", "").strip()
    if override:
        return Path(override).expanduser()
    bundled = group_root() / "config" / "email.yaml"
    if bundled.is_file():
        return bundled
    return Path.home().expanduser() / ".agentrt" / "clis" / "email.yaml"
