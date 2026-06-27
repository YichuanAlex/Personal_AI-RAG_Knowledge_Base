---
name: avatar_create
description: "创建新的数字分身（avatar）。在 dgspace/doppel/{user}/{avatar}/ 下生成 .agent/agent.md 及资源骨架目录，并触发热加载。仅 BuildAgent 可用。"
metadata:
  category: management
  priority: 5
  agents: [build]
---

# 创建分身（avatar_create）

## 何时使用

用户要求「创建一个新分身 / 新 avatar / 给某用户加一个分身 / 新增数字分身」时使用本技能。

## 前置约束

- 仅 BuildAgent（fullAccess）可调用对应工具
- 分身归属于某用户（`userId`），必须能解析出 `userCode`
- 同一用户下 `avatarId` 不得与已有分身目录重名
- `avatarId` 命名规则：小写字母 / 数字 / 中划线，长度 1–32，禁用空格与路径分隔符

## 调用 avatar_create 工具

必填参数：
- `userId`：分身归属用户 id（工具会经 `UserCodeResolver` 解析为 userCode 定位 `dgspace/doppel/{userCode}/`）
- `avatarId`：分身目录名（如 `night-shift`）
- `displayName`：UI 显示名称
- `description`：一句话描述
- `prompt`：系统提示词（定义该分身的人格与职责）

可选参数：
- `workspaceRoot`：分身工作区根路径（缺省时用 `dgspace/doppel/{userCode}/{avatarId}/`）
- `tools` / `mcp` / `skills` / `a2ui` 等策略列表
- `hidden`：是否在 UI 隐藏（默认 false）

## 工具行为

`avatar_create` 工具内部会：
1. 校验 `userId` 可解析、`avatarId` 合法性与重名
2. 在 `dgspace/doppel/{userCode}/{avatarId}/.agent/` 下用 staging + 原子 `Files.move` 写入 `agent.md`（含 avatar 元数据 frontmatter）
3. 创建空骨架子目录：`skills/`、`a2ui/`、`rest/`、`dbs/`、`jobs/`、`mcp/`、`cli/`
4. 触发 `RuntimeAssetsLoader.invalidateForUserCode(userCode)`，使该用户的分身资产即时刷新

## 输出与后续

工具返回新分身的目录绝对路径与注册结果。告知用户：归属用户登录后即可看到并切换到该分身；如需挂载资源，可在该分身会话内用 `bundle_resource` 工具创建。

## 注意事项

- 不要直接用 `write` 工具手写 `agent.md`——必须走 `avatar_create` 工具，由后端校验 avatar 元数据并原子提交
- 分身的 `agent.md` 含 avatar 专属字段（userId / avatarDir / workspaceRoot 等），由工具按参数生成，不要让 AI 自行拼装
- 创建失败时工具会回滚 staging 目录，不会留下半成品
