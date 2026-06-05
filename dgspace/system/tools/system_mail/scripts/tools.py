"""邮件工具 — read_email / send_email。"""
from __future__ import annotations

import base64
import email
import imaplib
import os
import smtplib
import ssl
from email.mime.application import MIMEApplication
from email.mime.multipart import MIMEMultipart
from email.mime.text import MIMEText
from typing import Any, Callable

from .config import resolve_imap, resolve_smtp

TEXT_EXT = frozenset(
    {"md", "txt", "csv", "json", "xml", "html", "htm", "log", "yml", "yaml", "ini", "cfg", "conf", "sh", "bat", "ps1"}
)


def _content_type_for_attachment(filename: str) -> str | None:
    ext = filename.rsplit(".", 1)[-1].lower() if "." in filename else ""
    if ext not in TEXT_EXT:
        return None
    if ext == "md":
        return "text/markdown; charset=UTF-8"
    if ext in ("html", "htm"):
        return "text/html; charset=UTF-8"
    if ext == "xml":
        return "application/xml; charset=UTF-8"
    if ext == "json":
        return "application/json; charset=UTF-8"
    return "text/plain; charset=UTF-8"


def read_email(args: dict[str, Any]) -> Any:
    cfg = resolve_imap(args)
    folder = (args.get("folder") or "INBOX").strip()
    limit = min(max(int(args.get("limit") or 10), 1), 50)
    conn = imaplib.IMAP4_SSL(cfg.host, cfg.port) if cfg.secure else imaplib.IMAP4(cfg.host, cfg.port)
    try:
        conn.login(cfg.user, cfg.password)
        conn.select(folder)
        _, data = conn.search(None, "ALL")
        ids = (data[0] or b"").split()
        ids = ids[-limit:] if len(ids) > limit else ids
        emails: list[dict[str, str]] = []
        for num in reversed(ids):
            _, msg_data = conn.fetch(num, "(RFC822)")
            if not msg_data or not msg_data[0]:
                continue
            msg = email.message_from_bytes(msg_data[0][1])
            subject = str(email.header.make_header(email.header.decode_header(msg.get("Subject", ""))))
            snippet = ""
            if msg.is_multipart():
                for part in msg.walk():
                    if part.get_content_type() == "text/plain":
                        payload = part.get_payload(decode=True)
                        if payload:
                            snippet = payload.decode(part.get_content_charset() or "utf-8", errors="replace")[:200]
                        break
            else:
                payload = msg.get_payload(decode=True)
                if payload:
                    snippet = payload.decode(msg.get_content_charset() or "utf-8", errors="replace")[:200]
            emails.append(
                {
                    "from": msg.get("From", ""),
                    "subject": subject,
                    "date": msg.get("Date", ""),
                    "bodySnippet": snippet,
                }
            )
        if not emails:
            return "暂无邮件"
        return "\n".join(
            f"[{i + 1}] 发件人: {m['from']} | 主题: {m['subject']} | 日期: {m['date']}"
            + (f"\n  摘要: {m['bodySnippet']}" if m.get("bodySnippet") else "")
            for i, m in enumerate(emails)
        )
    finally:
        try:
            conn.logout()
        except Exception:
            pass


def send_email(args: dict[str, Any]) -> Any:
    smtp = resolve_smtp(args)
    to = str(args.get("to") or "").strip()
    subject = str(args.get("subject") or "").strip()
    body = str(args.get("body") or "")
    if not to or not subject:
        raise ValueError("send_email 需要 to 与 subject")
    msg = MIMEMultipart()
    msg["From"] = smtp.from_addr
    msg["To"] = to
    if args.get("cc"):
        msg["Cc"] = str(args["cc"])
    if args.get("bcc"):
        msg["Bcc"] = str(args["bcc"])
    msg["Subject"] = subject
    msg.attach(MIMEText(body, "plain", "utf-8"))
    for i, att in enumerate(args.get("attachments") or []):
        if not isinstance(att, dict):
            continue
        filename = (att.get("filename") or "attachment").strip()
        b64 = (att.get("contentBase64") or "").strip()
        path = (att.get("filePath") or "").strip()
        if b64:
            content = base64.b64decode(b64)
        elif path and os.path.isfile(path):
            with open(path, "rb") as f:
                content = f.read()
        else:
            raise ValueError(f"附件第 {i + 1} 项需提供 contentBase64 或有效 filePath")
        ctype = _content_type_for_attachment(filename)
        part = MIMEApplication(content, Name=filename)
        if ctype:
            part.replace_header("Content-Type", ctype)
        part["Content-Disposition"] = f'attachment; filename="{filename}"'
        msg.attach(part)
    recipients = [a.strip() for a in to.split(",") if a.strip()]
    if args.get("cc"):
        recipients.extend(a.strip() for a in str(args["cc"]).split(",") if a.strip())
    if args.get("bcc"):
        recipients.extend(a.strip() for a in str(args["bcc"]).split(",") if a.strip())
    context = ssl.create_default_context()
    if not smtp.tls_reject_unauthorized:
        context.check_hostname = False
        context.verify_mode = ssl.CERT_NONE
    server = (
        smtplib.SMTP_SSL(smtp.host, smtp.port, context=context)
        if smtp.secure and smtp.port == 465
        else smtplib.SMTP(smtp.host, smtp.port)
    )
    try:
        if not (smtp.secure and smtp.port == 465) and not smtp.secure:
            server.starttls(context=context)
        server.login(smtp.user, smtp.password)
        server.sendmail(smtp.from_addr, recipients, msg.as_string())
    finally:
        server.quit()
    return {"to": to, "subject": subject, "account": args.get("account"), "sent": True}


TOOL_HANDLERS: dict[str, Callable[[dict[str, Any]], Any]] = {
    "read_email": read_email,
    "send_email": send_email,
}


def run_tool(name: str, args: dict[str, Any]) -> Any:
    handler = TOOL_HANDLERS.get(name)
    if not handler:
        raise ValueError(f"未知邮件工具: {name}")
    return handler(args)
