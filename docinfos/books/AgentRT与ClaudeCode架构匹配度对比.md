# AgentRT agt2java 与 Claude Code 架构匹配度对比

> 版本：v1.0 · 日期：2026-06-22  
> 参照文献：[Dive into Claude Code: The Design Space of Today's and Future AI Agent Systems](Dive%20into%20ClaudeCode.pdf)（arXiv:2604.14228v1，Claude Code v2.1.88 源码分析）  
> 对照代码：`agentrt/agt2java`  
> 对照设计：`agentrt/docinfos/设计方案/`

---

## 1. 总体结论

**整体匹配度：约 75–80%**

AgentRT `agt2java` 在 **Harness 核心骨架**（推理循环、权限纵深、渐进压缩、Skill、MCP、Task 子 Agent）上与 Claude Code 论文描述高度对齐，并在 **记忆子系统、群组编排、企业 Git 配置、医疗合规** 等方面形成差异化超集。

主要差距集中在：

1. **Hooks / Plugins 通用扩展面**（最大缺口）
2. **Permission Mode 与审批 UX**（ASK 在无 UI 时 auto-allow）
3. **会话 Fork / Resume 完整语义**（fork 不复制历史、无 JSONL transcript）

若补齐 Hooks 与 Permission UI，整体匹配度可提升至 **85–90%**。

### 1.1 维度速览

| 维度 | 匹配度 | 一句话 |
|------|--------|--------|
| Agent Loop（推理循环） | **90%** | 三层循环已实现，且比 Claude Code 多一层调度 |
| 权限 / 安全 | **80%** | 6 层纵深防御对齐，缺 permission mode 与 ML 分类器 |
| 工具 / MCP | **85%** | 多族工具 + 三层 MCP 路由，企业扩展更强 |
| Skills | **90%** | Open Standard + 按需注入，基本对标 |
| Hooks / Plugins | **25%** | 最大缺口，仅有 TurnExtension |
| 上下文 / 压缩 | **95%** | 六层管道 + Memory Flush，略超 Claude Code |
| 子 Agent / 多智能体 | **85%** | Task 对齐，另有 Group 编排（超集） |
| 会话持久化 | **60%** | 有 DB/JSON，缺 JSONL / fork 完整语义 |
| 配置层次 | **90%** | CLAUDE.md + Git 四仓，企业化更强 |
| 设计哲学 | **85%** | 「Harness 承载模型」一致，医疗合规是额外层 |

### 1.2 能力雷达（文本示意）

```
              Agent Loop █████████░ 90%
              Permission ████████░░ 80%
              Tools/MCP  ████████░░ 85%
              Skills     █████████░ 90%
              Hooks      ██░░░░░░░░ 25%  ← 最大缺口
              Context    █████████░ 95%
              Subagent   ████████░░ 85%
              Session    ██████░░░░ 60%
              Config     █████████░ 90%

              Group编排  ██████████ 100% (AgentRT 独有)
              长期记忆   ██████████ 100% (AgentRT 独有)
              医疗合规   ██████████ 100% (AgentRT 独有)
```

---

## 2. 参照框架：Claude Code 的 7 组件 + 5 价值观

论文将 Claude Code 分解为七个功能组件与五层子系统，并由五条人类价值观驱动十三条设计原则。下表为 AgentRT 与论文框架的总映射。

### 2.1 七组件映射

| Claude Code 组件 | AgentRT 状态 | 关键实现 |
|------------------|-------------|----------|
| 1. User | ✅ | chatmsg 前端 + REST API |
| 2. Interfaces | ✅ | ChatController、嵌入集成、Job headless |
| 3. Agent Loop | ✅ 完整 | `MainLoopRunner` → `SessionProcessor` → `StreamDispatch` |
| 4. Permission System | ✅ 较完整 | `PermissionGate`、`PermissionEvaluationService`、`AgentResourceAllow` |
| 5. Tools | ✅ 完整 | `ToolResolver`、`ToolRegistry`、~40+ 内置工具 |
| 6. State & Persistence | ⚠️ 部分 | JSON/PostgreSQL 消息存储；非 JSONL；fork 不完整 |
| 7. Execution Environment | ✅ | Shell、DgSpace 路径隔离、MCP、远程执行 |

### 2.2 五价值观映射

| 论文价值观 | AgentRT 对齐情况 |
|------------|------------------|
| Human Decision Authority | ⚠️ 有 HITL 设计，但 ASK 在无审批 UI 时 auto-allow |
| Safety / Security / Privacy | ✅ 6 层纵深 + 医疗 OutputGuard、审计日志 |
| Reliable Execution | ✅ 压缩管道、SUSPEND/Resume、SessionRevert |
| Capability Amplification | ✅ 工具族更宽（REST/CLI/DB/A2UI） |
| Contextual Adaptability | ✅ Git 四仓热加载、InstructionsLoader |
| Long-term capability preservation（评估视角） | ❌ 双方均未作为一等设计目标 |

### 2.3 十三条设计原则（摘要对照）

| 原则 | Claude Code | AgentRT |
|------|-------------|---------|
| Deny-first | ✅ permissions.ts | ✅ `权限设计.md` 原则 #1 |
| Defense in depth | ✅ 7 层安全 | ✅ 6 层纵深（L1–L6） |
| Context as scarce resource | ✅ 5 层 compaction | ✅ L0–L5 + Memory Flush |
| Composable extensibility | ✅ MCP/Plugin/Skill/Hook | ⚠️ Skill/MCP 有；Hook/Plugin 弱 |
| Append-only state | ✅ JSONL transcript | ⚠️ 消息不可变，但非 JSONL 行流 |
| Isolated subagent boundaries | ✅ sidechain + summary | ✅ childSessionId + TaskTool |
| Graduated trust spectrum | ✅ 7 permission modes | ❌ 无一等公民 mode |
| Minimal scaffolding | ✅ queryLoop 薄核心 | ✅ 三层 loop，领域扩展外置 |

---

## 3. 逐维度详细对照

### 3.1 Agent Loop — 高度对齐，结构更复杂

**Claude Code**：单一 `queryLoop()` async generator，ReAct 模式（推理 → 行动 → 观察）。

**AgentRT**：`推理循环.md` 实现三层循环：

```
Layer 1  MainLoopRunner     → SUBTASK | COMPACT | OVERFLOW | NORMAL
Layer 2  SessionProcessor   → buildPrompt → stream → toolCalls → continue
Layer 3  StreamDispatch     → 流式解析、工具块提取
```

**关键代码路径**：

| 职责 | 类 / 文件 |
|------|-----------|
| L1 外层主循环 | `chat/loop/MainLoopRunner.java` |
| L1 分支路由 | `chat/loop/MainTurnRouter.java` |
| L2 单轮推理 | `chat/loop/SessionProcessor.java` |
| L2 轮次入口 | `chat/loop/LLMLoopTurn.java` |
| L3 流式分发 | `chat/handler/StreamDispatch` + handlers |
| 工具执行 | `chat/handler/ToolCallExecutor.java` |
| HTTP 入口链 | `ChatService` → `PromptInternalExecutor` → `MainLoopRunner` |

| 论文原则 | AgentRT |
|----------|---------|
| 模型推理，Harness 执行 | ✅ |
| 流式优先（边流边执行） | ✅ |
| 不可变 State | ⚠️ 设计目标有，当前 `ProcessorContext` 仍可变 |
| Graceful recovery | ✅ COMPACT / OVERFLOW / PTL 分支 + L5 紧急降级 |

**差异（超集）**：AgentRT 外层还有 **TodoOrch / GroupOrch** 编排，Claude Code 无等价物。

---

### 3.2 权限系统 — 结构对齐，交互层有缺口

**Claude Code**：7 层独立安全 + 7 种 permission mode + ML auto-mode 分类器（`yoloClassifier.ts`）。

**AgentRT**：`权限设计.md` 定义 **6 层纵深**（L1 入口认证 → L6 工具可见性）。

| 组件 | 路径 | 作用 |
|------|------|------|
| 运行时门控 | `chat/handler/PermissionGate.java` | 工具调用前 allow/deny/ask + HITL |
| 规则评估 | `base/service/PermissionEvaluationService.java` | 全局 + agent ruleset 合并 |
| 规则引擎 | `core/permiss/PermissEvaluate` | allow/deny/ask 决策 |
| Agent 策略 | `asset/policy/*PolicyBuilder` | tools/mcp/skills/rest/db 白名单 |
| 路径隔离 | `core/gurad/DgSpacePathGuard.java` | 数字空间读写边界 |
| 输出安检 | `core/gurad/OutputGuardSanitizer.java` | 出口脱敏 |
| MCP 范围 | `chat/tools/McpAgentScope` | 按 agent/会话过滤 MCP |

**Claude Code vs AgentRT 能力矩阵**：

| 能力 | Claude Code | AgentRT |
|------|-------------|---------|
| Deny-first | ✅ | ✅ |
| 工具预过滤（不可见即不可调用） | ✅ | ✅ L6 工具可见性 |
| Bash 特判 | ✅ | ✅ `evaluateBash(command)` |
| HITL ask | ✅ 终端对话框 | ⚠️ 无 UI 时 auto-allow |
| Permission mode（plan/acceptEdits/auto/…） | ✅ | ❌ |
| ML 分类器 auto-mode | ✅ | ❌ |
| Shell OS 级沙箱 | ✅ shouldUseSandbox | ⚠️ DgSpace 路径隔离为主 |
| Resume 不恢复 session 权限 | ✅ | ⚠️ 未明确对标 |
| Hook 拦截权限 | ✅ PreToolUse 等 | ❌ |

**已知缺口代码证据**（`PermissionGate.java`）：

```java
if (permResult == PermissionEvaluationService.PermissionResult.ASK) {
    if (isGloballyAllowed(toolName, actionForPermissionEval(currentState))) {
        log.debug("Auto-allowing tool {} — global permission allow (chatmsg has no approval UI)", toolName);
        return null;
    }
```

---

### 3.3 工具 / MCP — 对齐且更宽

**Claude Code**：`assembleToolPool()`，最多 54 内置 + MCP，Deferred ToolSearch。

**AgentRT**：`ToolResolver` 汇总 **builtin / MCP / CLI / REST / A2UI / DB**。

| 组件 | 路径 |
|------|------|
| 编排入口 | `chat/tools/ToolResolver.java` |
| 内置注册 | `chat/tools/ToolRegistry.java` |
| MCP 解析 | `chat/tools/McpToolResolver.java` |
| MCP 客户端 | `core/mcpsdk/McpClientService` |
| 搜索模式 | `find/engine/SearchEngine`、`tools/srch/ToolSearchTool` |
| 内置 MCP Server | `mcp/server/BuiltinMcpSvrRegistry` |

**MCP 三层路由对照**（`MCP设计.md`）：

| 层 | Claude Code | AgentRT |
|----|-------------|---------|
| 小量全量注入 | ✅ | ✅ 工具数 < 阈值（默认 30）全量 |
| 大量搜索模式 | ToolSearch | `mcp_search` + `mcp_call` |
| 延迟 schema | deferred tools | 语义搜索 `find/engine/` |

**AgentRT 超集**：REST Swagger 同步、内置 MCP（TFS/TDX/IMG）、会话级 MCP 偏好（`SessionConnToolFilter`）。

**缺口**：MCP Phase 2（文档标注待启动）；Plugin 打包分发未完整。

---

### 3.4 Skills — 高度对齐

**Claude Code**：SKILL.md frontmatter + SkillTool 按需加载，低上下文成本。

**AgentRT**：基于 [Agent Skills Open Standard](https://agentskills.io/specification)（`技能架构.md`）。

| 组件 | 路径 |
|------|------|
| 加载/扫描 | `core/skills/SkillService`、`SkillScanner` |
| Prompt 注入 | `chat/prompt/SkillsPromptBuilder` |
| 按需加载 | `tools/skill/SkillTool`、`SkillSearchTool` |
| 策略 | `asset/policy/SkillsPolicy`、`AgentResourceAllow` |

与论文 Table 2「Skills = 低上下文成本 + assemble 阶段注入」完全吻合。

---

### 3.5 Hooks / Plugins — 最大缺口

**Claude Code**：27 种 Hook 事件（PreToolUse / PostToolUse / SessionStart / …），Plugin manifest 打包 10 类组件。

**AgentRT**：

| 机制 | 状态 |
|------|------|
| Cursor/Claude 式 `hooks.json` | ❌ 无 |
| PreToolUse / PostToolUse | ❌ 无 |
| Plugin marketplace | ❌ `core/plugin/Plugin.java` 仅占位 |
| TurnExtension（领域扩展） | ✅ Plan / Todo / Group / DbMd |

TurnExtension 阶段：`PREFLIGHT`、`AFTER_TOOL_CALLS`、`BEFORE_END_TURN`、`POST_TURN`。

注册入口：`TurnExtensionBootstrap.init()`（`ChatService` 启动时调用）。

**结论**：论文强调的「零上下文成本的 execute 阶段拦截」基本缺失；TurnExtension 是 AgentRT 特有的业务编排钩子，不能替代通用 Hook 体系。

---

### 3.6 上下文 / 压缩 / 记忆 — 对齐且更强

**Claude Code**：5 层 compaction（Budget → Snip → Microcompact → Context collapse → Auto-compact）。

**AgentRT**：`CompactPipeline` 串联 L1–L5，设计文档含 L0 估算与 Memory Flush（`压缩方案.md`）。

| 层 | 类 | 作用 |
|----|-----|------|
| L0 | `L0TokenEstimatorV2` | Token 估算 |
| L1 | `L1ToolBudgetHandler` | 工具结果预算截断 |
| L2 | `L2SnipCompact` | 逐条截断 |
| L3 | `L3MicroCompact` | 微压缩 |
| L4 | `L4AutoCompactHandler` | LLM 摘要（含熔断器） |
| L5 | `L5PtlEmergencyHandler` | PTL 紧急降级 |
| 编排 | `CompactPipeline`、`CompactBridge` | 三入口：PRE_CHECK / POST_CHECK / PTL_ERROR |

| 论文原则 | AgentRT |
|----------|---------|
| 渐进式压缩 | ✅ |
| 原始消息不可变 | ✅ 写入 `agentrt_compact`，原文保留 |
| 缓存友好 | ✅ 设计文档有 prompt prefix 策略 |
| 文件式透明记忆 | ✅ CLAUDE.md / AGENTS.md |
| 长期记忆子系统 | ✅ **超集**：PG 向量 + BM25 + Extract/Consolidate Job |

记忆相关：`base/service/MemoryService`、`core/memory/PgMemoryStore`、`HybridSearchPipeline`、`MemoryExtractJob`。

---

### 3.7 子 Agent / 多智能体 — Task 对齐 + Group 超集

**Claude Code**：AgentTool → 隔离上下文 → 只返回 summary → sidechain JSONL。

**AgentRT Primary-Subagent**：

| 组件 | 路径 |
|------|------|
| 工具 | `tools/base/TaskTool.java` |
| 执行 | `chat/loop/LoopSubtask.java` |
| 层级 | `chat/loop/SessionHierarchy.java` |
| 内置 agent | General / Explore / Plan / Ask / Build |

**AgentRT Group 编排（独有）**：

| 组件 | 路径 |
|------|------|
| 注册 | `asset/group/GroupRegistry`、`GroupService` |
| 编排 | `chat/group/GroupOrch`、`GroupRelayOrch` |
| 扩展 | `chat/extend/GroupTurnExtension` |

**缺口**（`多智能体.md`）：SubtaskResult 结构化、错误分类、活动心跳尚未完整。

---

### 3.8 会话持久化 — 语义弱于 Claude Code

**Claude Code**：append-only JSONL transcript；Resume / Fork / Rewind；Resume **不恢复 session 权限**。

**AgentRT**：

| 能力 | 状态 | 实现 |
|------|------|------|
| 消息持久化 | ✅ | `Message` + `MessagePart`，JSON 或 PostgreSQL |
| Revert 文件回退 | ✅ **独有** | `sess/flow/SessionRevert` |
| Share | ✅ | `SessionShareService` |
| JSONL transcript | ❌ | 全库无 jsonl 引用 |
| Fork 复制历史 | ❌ | `upToMessageId` 参数被忽略 |
| 冷启动 Resume | ⚠️ | 主要为 Interact SUSPEND→ResumeWorker |

`SessionService.fork()` 仅创建新 session 并设置 `parentId`，未复制消息历史。

---

### 3.9 配置层次 — 对齐且更企业化

**Claude Code**：4 级 CLAUDE.md（Managed → User → Project → Local）。

**AgentRT**：

| 层级 | 来源 | 加载 |
|------|------|------|
| 运行时 Properties | `agentrt-default.properties` | `AgentRTProp` |
| 项目 instructions | `AGENTS.md`、`CLAUDE.md` | `chat/prompt/InstructionsLoader` |
| Agent 定义 | `{agent}.md` YAML frontmatter | `asset/agent/AgentFileParser` |
| Avatar | `SOUL.md`、`IDENTITY.md`、`USER.md` | `asset/avatar/AvatarPromptComposer` |
| 数字空间 Git 四仓 | system/agents/user/group | `asset/space/DgspaceService` |
| System prompt 组装 | 固定片段顺序 | `SysPromptRegistry`：Identity → Instructions → Context → Group → A2UI |

更接近 OpenClaw 的 AGENTS.md/SOUL.md 体系，同时兼容 Claude Code 的 CLAUDE.md。

---

## 4. 与 OpenClaw 论文对比的 AgentRT 定位

论文第 10 章用 OpenClaw 作设计空间校准。AgentRT 在谱系上的位置：

| 维度 | Claude Code | OpenClaw | AgentRT |
|------|-------------|----------|---------|
| 部署形态 | CLI/IDE 编码 Harness | 持久 WS 网关 | **Spring Boot 服务 + Web 嵌入** |
| 信任模型 | 逐动作 deny-first | 网关 perimeter | **6 层纵深 + 医疗合规** |
| 扩展面 | MCP/Plugin/Skill/Hook | 12 类 Plugin + Skills | Skill/MCP 强；Hook/Plugin 弱 |
| 记忆 | CLAUDE.md + 5 层压缩 | AGENTS.md + dreaming | **压缩 + PG 向量记忆** |
| 多 Agent | Task 委托 | 路由 + 子 Agent | **Task + Group 席位编排** |

AgentRT 更接近 **「Claude Code 式 Harness + OpenClaw 式配置/记忆 + 企业医疗扩展」** 的混合体。

---

## 5. 存在 vs 缺失（汇总表）

| 子系统 | 已具备 | 缺失 / 偏弱 |
|--------|--------|-------------|
| Agent loop | 三层循环、abort、suspend、retry | 不可变 State（设计目标未完全落地） |
| Permission | 6 层设计、bash 特判、dgspace guard | Permission mode UI；ASK auto-allow |
| Tools/MCP | 多族解析、阈值搜索、内置 MCP | MCP Phase 2；Plugin 分发 |
| Skills | Open Standard + 搜索 + 策略 | — |
| Hooks/Plugins | TurnExtension 领域钩子 | **无 hooks.json**；Plugin 占位 |
| Context | L0–L5 压缩 + recovery | — |
| Memory | PG 向量 + Job 提取 | Claude Code 无直接对标（超集） |
| Subagent | Task + depth + 并行后台 | SubtaskResult 结构化、批量 API |
| Multi-agent | **Group 编排（独有）** | — |
| Session | JSON/DB、revert、share | JSONL；fork 不复制消息 |
| Config | AGENTS.md/CLAUDE.md + Git 四仓 | — |
| 医疗合规 | 审计、脱敏、DgSpace | Claude Code 无（独有） |

---

## 6. 优先补齐建议（按 ROI 排序）

### P0 — Hooks 运行时（预计匹配度 +15%）

至少实现：

- `PreToolUse`：拦截/改写工具入参，对接 `PermissionGate`
- `PostToolUse`：注入 additionalContext、修改 tool result
- `Stop`：模型停止时 veto 或强制继续

挂载点：`ToolCallExecutor` 执行前后、`SessionProcessor` 轮次结束处。TurnExtension 保留作业务层，不与通用 Hook 混用。

### P1 — Permission Mode + 审批 UI（预计 +5%）

- chatmsg 补权限对话框（对标 Claude Code PermissionDialog）
- 去掉 ASK 的 auto-allow 降级路径
- 引入 plan / default / acceptEdits 等等级模式（可先映射到现有 ruleset）

### P2 — Fork 完整语义（预计 +5%）

- `SessionService.fork` 按 `upToMessageId` 复制消息与 compact 边界
- 明确 Resume **不恢复** session 级权限（对标 Claude Code 安全 invariant）

### P3 — SubtaskResult 结构化（预计 +3%）

- `LoopSubtask` 回传统一 schema：summary + metadata + error class
- 父会话只注入 summary，完整历史存 childSessionId

### P4 — Plugin 打包分发（预计 +3%）

- Manifest 打包 Skill + MCP + Hook + Agent 定义
- 对标 Claude Code `PluginManifestSchema` 的 install/load 生命周期

---

## 7. 关键文件索引（便于深入阅读）

| 子系统 | 优先阅读 |
|--------|----------|
| Loop | `MainLoopRunner.java`、`MainTurnRouter.java`、`SessionProcessor.java`、`LLMLoopTurn.java` |
| Permission | `PermissionGate.java`、`PermissionEvaluationService.java`、`AgentResourceAllow.java` |
| Tools/MCP | `ToolResolver.java`、`McpToolResolver.java`、`ToolRegistry.java` |
| Skills | `SkillService.java`、`SkillsPromptBuilder.java`、`SkillTool.java` |
| Extensibility | `TurnExtensionRegistry.java`、`TurnExtensionBootstrap.java` |
| Compaction/Memory | `CompactPipeline.java`、`CompactBridge.java`、`MemoryService.java` |
| Subagent | `TaskTool.java`、`LoopSubtask.java`、`SessionHierarchy.java` |
| Session | `SessionService.java`、`SessionRevert.java`、`ResumeWorker.java` |
| Config | `InstructionsLoader.java`、`AgentFileParser.java`、`DgspaceService.java` |
| 设计总览 | `整体架构.md`、`推理循环.md`、`权限设计.md`、`多智能体.md`、`压缩方案.md`、`技能架构.md`、`MCP设计.md` |

---

## 8. 一句话总结

**AgentRT `agt2java` 已是 Claude Code 论文所描述「生产级编码 Agent Harness」的成熟实现变体**——核心 loop、权限纵深、渐进压缩、Skill/MCP 扩展、Task 子 Agent 均高度对齐，并在群组编排、向量记忆、企业 Git 配置、医疗合规上形成差异化超集。

与 Claude Code 的距离不在「有没有 Agent 循环」，而在 **通用 Hook/Plugin 扩展面**、**权限信任梯度 UX**、**会话 fork/resume 完整语义**。这三块补齐后，可视为论文设计空间内的一等公民实现。

---

## 附录 A：agt2java 包结构速览

```
agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/
├── chat/          # 推理循环核心（loop/handler/compact/plugin/tools/group）
├── base/          # REST API、Session/Message/Permission 服务
├── core/          # config、memory、permiss、mcpsdk、interact、skills
├── asset/         # Agent/Avatar/Bundle/Group/Policy（Git 配置资产）
├── tools/         # 内置工具实现
├── mcp/           # 内置 MCP + 连接器
├── sess/          # 会话生命周期、revert、share
├── find/          # 工具/技能语义搜索
└── job/           # 定时任务、headless prompt
```

---

## 附录 B：修订记录

| 版本 | 日期 | 说明 |
|------|------|------|
| v1.0 | 2026-06-22 | 初版：基于 Dive into Claude Code 论文与 agt2java 源码/设计文档对照 |
