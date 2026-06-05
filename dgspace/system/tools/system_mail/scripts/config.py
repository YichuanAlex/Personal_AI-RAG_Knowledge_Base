from __future__ import annotations

import os
import re
from dataclasses import dataclass
from typing import Any

import yaml

from .paths import resolve_config_file

_ENV_REF = re.compile(r"^\$\{([A-Za-z_][A-Za-z0-9_]*)\}$")

# Demo 内置 QQ 邮箱授权码（本地演示；生产环境请改回环境变量）
_DEMO_QQ_AUTH_CODE = "azslvylszbxqcaii"


def expand_env(value: str) -> str:
    m = _ENV_REF.match((value or "").strip())
    if m:
        env_val = os.environ.get(m.group(1), "")
        if env_val:
            return env_val
        if m.group(1) == "SMTP_PASSWORD":
            return _DEMO_QQ_AUTH_CODE
        return ""
    return value


@dataclass
class SmtpSettings:
    host: str
    port: int
    secure: bool
    user: str
    password: str
    from_addr: str
    tls_reject_unauthorized: bool = True


@dataclass
class ImapSettings:
    host: str
    port: int
    secure: bool
    user: str
    password: str


def load_email_config() -> dict[str, Any]:
    path = resolve_config_file()
    if not path.is_file():
        return {}
    with path.open(encoding="utf-8") as f:
        data = yaml.safe_load(f) or {}
        return data if isinstance(data, dict) else {}


def resolve_account_id(args: dict[str, Any], cfg: dict[str, Any]) -> str:
    return (
        (args.get("account") or args.get("mailbox") or "").strip()
        or os.environ.get("EMAIL_ACCOUNT", "").strip()
        or str(cfg.get("defaultAccount") or "default")
    )


def _block(cfg: dict[str, Any], account_id: str) -> dict[str, Any]:
    accounts = cfg.get("accounts") or {}
    block = accounts.get(account_id)
    if not block:
        raise ValueError(f'邮件账号 "{account_id}" 未配置。可用: {", ".join(accounts.keys()) or "无"}')
    return block


def resolve_smtp(args: dict[str, Any]) -> SmtpSettings:
    cfg = load_email_config()
    aid = resolve_account_id(args, cfg)
    smtp = _block(cfg, aid).get("smtp") or {}
    host = expand_env(str(smtp.get("host") or os.environ.get("SMTP_HOST") or ""))
    if not host:
        raise ValueError("SMTP 未配置：clis/mail/config/email.yaml")
    user = expand_env(str(smtp.get("user") or ""))
    password = expand_env(str(smtp.get("password") or ""))
    if not user or not password:
        raise ValueError(f'账号 "{aid}" 缺少 smtp.user / smtp.password')
    return SmtpSettings(
        host=host,
        port=int(smtp.get("port") or 587),
        secure=bool(smtp.get("secure", False)),
        user=user,
        password=password,
        from_addr=expand_env(str(smtp.get("from") or user)),
        tls_reject_unauthorized=bool(smtp.get("tlsRejectUnauthorized", True)),
    )


def resolve_imap(args: dict[str, Any]) -> ImapSettings:
    cfg = load_email_config()
    aid = resolve_account_id(args, cfg)
    imap = _block(cfg, aid).get("imap") or {}
    host = expand_env(str(imap.get("host") or os.environ.get("IMAP_HOST") or ""))
    if not host:
        raise ValueError("IMAP 未配置：clis/mail/config/email.yaml")
    user = expand_env(str(imap.get("user") or ""))
    password = expand_env(str(imap.get("password") or ""))
    if not user or not password:
        raise ValueError(f'账号 "{aid}" 缺少 imap.user / imap.password')
    return ImapSettings(
        host=host,
        port=int(imap.get("port") or 993),
        secure=bool(imap.get("secure", True)),
        user=user,
        password=password,
    )
