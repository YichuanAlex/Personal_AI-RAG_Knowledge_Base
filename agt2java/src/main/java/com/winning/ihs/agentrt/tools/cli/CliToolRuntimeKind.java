package com.winning.ihs.agentrt.tools.cli;

/** 工具运行时类型 — 对应 tool.yaml runtime.type 或 cli-package 子命令。 */
public enum CliToolRuntimeKind {
    CLI_SUBCOMMAND,
    NODE_SCRIPT,
    PYTHON_SCRIPT,
    SHELL_SCRIPT
}
