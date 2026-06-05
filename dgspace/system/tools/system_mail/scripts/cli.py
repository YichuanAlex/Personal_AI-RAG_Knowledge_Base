from __future__ import annotations

import json
import sys

import click

from .envelope import dumps, fail, ok
from .tools import TOOL_HANDLERS, run_tool


@click.group()
def main() -> None:
    """系统邮件 CLI — system_mail 下 read_email / send_email。"""


@main.command("list")
@click.option("--json", "json_mode", is_flag=True)
def list_tools(json_mode: bool) -> None:
    tools = sorted(TOOL_HANDLERS.keys())
    click.echo(dumps(ok({"tools": tools, "count": len(tools)}), json_mode))


@main.command("run")
@click.argument("tool_name")
@click.option("--json", "json_arg", default=None)
@click.option("--json-output", "json_mode", is_flag=True)
def run_cmd(tool_name: str, json_arg: str | None, json_mode: bool) -> None:
    args: dict = {}
    if json_arg:
        try:
            args = json.loads(json_arg)
        except json.JSONDecodeError as e:
            click.echo(dumps(fail(f"参数 JSON 无效: {e}"), True))
            sys.exit(1)
    try:
        click.echo(dumps(ok(run_tool(tool_name, args)), json_mode))
    except Exception as e:
        click.echo(dumps(fail(str(e)), True))
        sys.exit(1)
