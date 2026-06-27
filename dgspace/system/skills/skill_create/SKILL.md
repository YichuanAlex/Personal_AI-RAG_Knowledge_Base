---
name: skill_create
description: "创建或更新当前智能体/分身自己 .agent bundle 下的技能（skill）。用 skill_create 生成 SKILL.md 骨架，再用 agent_fs 补附属文件（references/scripts/assets 等）。只能创建自己的技能，不能给别的智能体/分身创建。"
metadata:
  category: resource-create
  priority: 5
  ui_hidden: true
---

# 创建技能（skill_create）

## 何时使用

用户要求「给我加一个技能 / 创建一个 xxx 技能 / 新增技能 / 把这套流程沉淀成技能」时使用本技能。
本技能只创建**当前智能体/分身自己** `.agent/skills/` 下的技能，不能跨智能体/分身创建。

## 工具

- `skill_create` —— 生成 `skills/{id}/SKILL.md` 骨架（frontmatter + body）并热加载
- `agent_fs`（operation=`write`/`edit`/`list`）—— 在技能目录内补附属文件、修改正文

`skill_create` 限定在你的 `.agent` 根内，路径相对 `.agent`，必须落在 `skills/` 子目录下。

## 步骤

1. **确定技能 id 与名**
   - id：技能目录名，1–64 字符，不含路径分隔符/空白（中英文均可，如 `估值分析`、`morning-brief`）
   - name：SKILL.md frontmatter 的 `name`，默认用 id

2. **用 skill_create 生成骨架**
   ```
   skill_create(
     id          = "<id>",
     name        = "<显示名>",          // 可选，默认 id
     description = "<一句话描述>",       // 必填，写入 frontmatter
     body        = "<技能正文 markdown>"  // 可选，SKILL.md 正文
   )
   ```
   生成 `skills/{id}/SKILL.md`：
   ```
   ---
   name: <name>
   description: "<description>"
   ---

   # <name>
   <body>
   ```
   创建后自动热加载，技能即时可用。

3. **（可选）用 agent_fs 补附属文件**
   技能可包含多个文件（references、scripts、示例数据等）。用 `agent_fs` 在 `skills/{id}/` 下继续写：
   ```
   agent_fs(operation="write", path="skills/<id>/references/步骤清单.md", content="...")
   agent_fs(operation="list",  path="skills/<id>")   // 查看当前文件
   ```

4. **更新已有技能**
   - 改正文：`agent_fs(operation="edit", path="skills/<id>/SKILL.md", oldString=..., newString=...)`
   - 追加附属文件：`agent_fs(operation="write", path="skills/<id>/<新文件>", content=...)`
   - 不要用 skill_create 重建（它会因目录已存在而拒绝）

5. **增量改后触发热加载**
   `skill_create` 已自动 reload；但用 `agent_fs` 增量改文件后，需手动触发一次：
   ```
   agent_fs(operation="reload")
   ```
   全量热加载（重新扫描 bundle），让改动即时生效。一批写操作完成后调一次即可，不必每次写都 reload。

## SKILL.md frontmatter 字段

| 字段 | 必填 | 说明 |
|------|------|------|
| `name` | 是 | 技能名 |
| `description` | 是 | 一句话描述（AI 据此判断何时启用技能） |
| `metadata.category` | 否 | 分类 |
| `metadata.priority` | 否 | 优先级（数字越小越优先） |
| `metadata.agents` | 否 | 白名单，只列出的智能体可见（如 `[build]`）；不写则所有智能体可见 |

要加 metadata，用 `agent_fs edit` 在 frontmatter 内补：
```
agent_fs(operation="edit",
  path="skills/<id>/SKILL.md",
  oldString="description: \"...\"",
  newString="description: \"...\"\nmetadata:\n  category: resource-create\n  priority: 5")
```

## 约束

- 只能写自己 `.agent/skills/` 下；越界（别的智能体、system、.agent/agent.md）会被拒绝
- 不能覆盖既有技能目录（skill_create 拒绝；更新走 agent_fs edit）
- 内置管理智能体（build/plan/ask）没有自己的 .agent bundle，不能用本技能
- 附属二进制文件（图片等）目前 agent_fs 不支持，需走其他上传通道
