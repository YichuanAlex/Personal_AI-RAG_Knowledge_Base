---
name: agentrt-bugfix
description: AgentRT bug 排查与最小修复流程。在用户报告异常、测试失败、或要求 fix 时使用；先定位根因再改 agt2java。
---

# AgentRT Bug 修复

## 1. 定位

1. 复现路径：HTTP / 浏览器 / `mvn test` / `docs/testcase/` 用例
2. 对照 TS 基线同名模块（`/Users/admin/Documents/github/wxp-ont/ihs_mdt/agentrt`）
3. 涉及 chat/SSE：读 `docs/superpowers/specs/2026-05-13-sse-event-alignment-design.md`

## 2. 修复原则

- **最小 diff**；默认只改 `agt2java`
- 不改 `chatmsg`（协议兼容）
- 改 chat 时确认 HTTP 路径（`MainLoopRunner`）与迁移路径（`MainLoop`）是否都需改

## 3. 回归

```bash
cd /Users/admin/Documents/agentrt/agentrt/agt2java
mvn -Dtest=<相关TestClass> test
```

## 4. 验收

改运行时代码后执行 Skill **`agentrt-verify`**（restart + 浏览器新建会话）。

## 5. 汇报

- 根因（一句话）
- 改动文件列表
- 验证结果（Maven / 浏览器 / 未测原因）
