# Skills

**可复用的 Agent 工作流说明**（SKILL.md），与 Cursor/Claude 的 Agent Skills 概念类似：发现 → 加载 → 注入上下文或供 LLM 通过 `skill` 工具读取。

## 两套 Skills 概念（勿混淆）

| 层次 | 位置 | 用途 |
|------|------|------|
| **IDE / 仓库协作** | `agentrt/.agents/skills/` | 给人机 Agent 的开发流程（如 agentrt-verify） |
| **运行时 Agent** | bundle / 项目 / 全局目录 | MDT 秘书等业务 Skill，由 `SkillService` 扫描 |

本文档指 **运行时 Agent Skills**。

## 发现与加载

```
SkillService.listSkills()
  ├─ Bundle 目录 (application-local.yml bundles[].path)
  ├─ 项目 .cursor/skills、.agents/skills 等（SkillScanner）
  ├─ 用户 home 缓存 ~/.cache/agentrt/skills/
  └─ 配置 skills.extraPaths / 远程 URL (SkillDiscoveryImpl)

SkillTool (tools/agent/SkillTool)
  → LLM 调用 skill 工具
  → 返回 skill 正文 + base_directory + 文件列表
  → 注入后续推理上下文
```

## 关键类

| 类 | 路径 | 作用 |
|----|------|------|
| `SkillService` | `core/skills/` | 列表、缓存、扫描 orchestration |
| `SkillScanner` | `core/skills/` | 目录遍历 |
| `SkillFileParser` | `core/skills/` | 解析 SKILL.md frontmatter |
| `SkillDiscovery` / `SkillDiscoveryImpl` | `core/skills/` | 远程 skill 下载 |
| `SlashSkillRegistry` | `core/skills/` | 斜杠命令注册 |
| `SkillTool` | `tools/agent/` | 运行时 `skill` 工具 |
| `SkillsPolicyBuilder` | `core/agents/` | Agent 可用 skill 策略 |

## Agent 策略

各 Agent（如 `coordinator`）通过 `AgentInfo` + policy builder 限制可见 skill / 工具集。

## 配置

- `bundles[].path` → 如 `ihsmdt/mdt-agt` 内含业务 skill
- `skills` 节点（extraPaths、远程 URL 等，见 `SkillsConfig`）

## 测试

- `../testcase/basic-tools-natural-language-test.md` 第 29 条「skill 加载列表」

## TS 对照

`backend/src/skill/`、`tool/skill.ts`
