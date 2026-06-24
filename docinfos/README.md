# AgentRT 文档库（docinfos）

> 版本：v1.1 · 日期：2026-06-22  
> 对照代码：`agentrt/agt2java`、`agentrt/chatmsg`、`agentrt/dgspace`  
> 深度对标：[`books/AgentRT与ClaudeCode架构匹配度对比.md`](./books/AgentRT与ClaudeCode架构匹配度对比.md)

---

## 1. 目录结构与权威来源

| 目录 | 用途 | 是否权威 | 说明 |
|------|------|----------|------|
| **设计方案/** | 子系统设计 Markdown | ✅ 设计权威 | 按模块阅读；版本号见各文件头 |
| **系统架构/** | HTML 可视化架构页 | ⚠️ 演示用 | 便于汇报浏览；细节以 `设计方案/` 为准 |
| **db_tables/** | 表结构 YAML + 迁移脚本 | ✅ Schema 权威 | 含 `migrations/`、`scripts/` |
| **thirdparty/** | 第三方嵌入交付包 | ✅ 对外权威 | `db/schema` 为部署快照；**增量迁移以 db_tables 为准** |
| **testcase/** | E2E 脚本与验收说明 | ✅ 测试权威 | `scripts/*.sh` 可直跑 |
| **books/** | 深度分析与文献对照 | ✅ 分析权威 | 2026-06-22 Claude Code 对标文为当前最全 |
| **superpowers/** | 规划/规格草稿 | 📎 历史 | 记忆重构、桌面客户端等；落地后以设计方案为准 |
| **reprot_ppt/** | 汇报 HTML 快照 | 📎 历史 | 一季度/二季度/第三次汇报，不随代码自动更新 |

**重复内容约定**：`db_tables/*.yaml` 与 `thirdparty/db/schema/*.yaml` 大体一致；`db_tables` 多 `migrations/`、`cleanup_memory_daily_legacy.sql` 等。**保留并优先引用 db_tables。**

---

## 2. 代码对齐总览（2026-06-22）

### 2.1 已落地且文档较新

| 领域 | 设计文档 | 代码锚点 | 对齐度 |
|------|----------|----------|--------|
| 推理三层循环 | `推理循环.md`、`管道优化.md` | `MainLoopRunner` → `SessionProcessor` → `StreamDispatch` | **高** |
| 压缩 L0–L5 | `压缩方案.md` | `chat/compact/CompactPipeline` 等 | **高**（Memory Flush 见下） |
| 群组会商 v0.7.1 | `群组设计.md` | `GroupOrch`、`GroupRelayOrch`、`SeatQueueTool`、`msg/user/UserMessageQueue` | **高** |
| 规划模式 | `规划模式.md` | `PlanTurnExtension`、`TodoTurnExtension` | **高** |
| 数字空间四仓 | `数字空间.md` v4 | `dgspace/{system,agents,doppel,groups}`、`asset/*` | **高** |
| Skill / MCP | `技能架构.md`、`MCP设计.md` | `SkillService`、`McpToolResolver` | **中高**（MCP Phase 2 未启动） |
| Turn 扩展 | —（见 books 对标） | `TurnExtensionBootstrap`：DbMd/Group/Plan/Todo | **高** |
| 嵌入集成 | `嵌入集成.md`、`thirdparty/` | `chatmsg` 嵌入、`SessionPageView` | **中高**（部分验收项待浏览器 E2E） |

### 2.2 设计超前或代码部分落地

| 领域 | 文档状态 | 代码实况 | 差距 |
|------|----------|----------|------|
| **记忆系统** | `记忆设计.md` v2.0 草案 | `PgMemoryStore`、`HybridSearchPipeline`、`MemoryExtractJob` 已存在 | Memory Flush **已从配置移除**；`PgMemoryStoreTest` 禁用；v2 双轴模型未完全落地 |
| **Hooks / Plugin** | 对标书 §3.5 | 仅 `TurnExtension` 领域钩子 | 无 `hooks.json`、无 PreToolUse；`Plugin.java` 占位 |
| **权限 UX** | `权限设计.md` | `PermissionGate` ASK → 无 UI 时 auto-allow | 缺 permission mode、缺 chatmsg 审批对话框 |
| **Session Fork** | API 已暴露 | `SessionService.fork` **忽略 `upToMessageId`**，不复制消息 | 语义弱于 Claude Code / TS 契约 |
| **多智能体 Task** | `多智能体.md` | `TaskTool`、`LoopSubtask` | SubtaskResult 结构化、部分心跳/API 未完整 |
| **MCP Phase 2** | `MCP设计.md` | Phase 1 部分落地 | Phase 2 文档标注待启动 |

### 2.3 明显过时（保留文件但勿作实施依据）

| 文档 | 问题 | 应改读 |
|------|------|--------|
| `整体架构.md` v0.1 (2026-05-21) | 描述 `app-agents/`、每人一 avatar 仓等旧模型 | **`数字空间.md` v4.0** + `dgspace/` 实目录 |
| `压缩方案.md` §1 原则 | 仍写 Memory Flush 可逆性 | 代码已移除 Flush；见 `记忆设计.md` v0.5 讨论结论 |
| `TaskTool` 错误文案 | 仍提示 `relay_queue` | **已改为 `seat_queue`**（2026-06-22） |

### 2.4 chatmsg 近期变更（文档未单独成篇）

| 能力 | 代码位置 | docinfos 覆盖 |
|------|----------|---------------|
| 会话列表 snake/camel 兼容 | `useSessionList.ts` | 无专项文档 |
| Agent/Model 选择器展示模式 | `agentPickerDisplayMode.ts` | 无 |
| 侧边栏标题编辑 | `useSidebarItemTitleEdit.ts` | 无 |
| Session API fork 端点 | `SessionApi` / OpenAPI | 后端 fork 语义不完整 |

---

## 3. 设计方案索引（按推荐阅读顺序）

### 3.1 核心运行时

1. [`推理循环.md`](./设计方案/推理循环.md) — 三层循环、分支、自愈  
2. [`压缩方案.md`](./设计方案/压缩方案.md) + [`管道优化.md`](./设计方案/管道优化.md) — L0–L5、链式再压缩  
3. [`权限设计.md`](./设计方案/权限设计.md) — 六层纵深  
4. [`多智能体.md`](./设计方案/多智能体.md) + [`群组设计.md`](./设计方案/群组设计.md) — Task 子 Agent + Group 编排  
5. [`规划模式.md`](./设计方案/规划模式.md) — Plan/Todo TurnExtension  

### 3.2 资产与配置

6. [`数字空间.md`](./设计方案/数字空间.md) — **四仓 + Bundle/Policy 模型（当前权威）**  
7. [`技能架构.md`](./设计方案/技能架构.md)  
8. [`MCP设计.md`](./设计方案/MCP设计.md)  
9. [`配置方案.md`](./设计方案/配置方案.md)  
10. [`存储设计.md`](./设计方案/存储设计.md)  

### 3.3 记忆与检索

11. [`记忆设计.md`](./设计方案/记忆设计.md) — v2 目标架构（草案）  
12. [`RAG设计.md`](./设计方案/RAG设计.md)  
13. [`工具发现.md`](./设计方案/工具发现.md)  

### 3.4 集成与对外

14. [`嵌入集成.md`](./设计方案/嵌入集成.md)  
15. [`thirdparty/第三方嵌入对接指南.md`](./thirdparty/第三方嵌入对接指南.md)  
16. [`thirdparty/chatmsg使用文档.md`](./thirdparty/chatmsg使用文档.md)  
17. [`对接标准.md`](./设计方案/对接标准.md)  

### 3.5 运维与其它（草案居多）

`任务调度.md`、`调度引擎.md`、`CLI工具.md`、`广播设计.md`、`通道对接.md`、`超时治理.md`、`内置代理.md`、`交互设计.md`、`集成方案.md`、`数据查询.md`、`资源加载.md`、`消息缓存.md`

---

## 4. 与 Claude Code Harness 对标（摘要）

完整分析见 [`books/AgentRT与ClaudeCode架构匹配度对比.md`](./books/AgentRT与ClaudeCode架构匹配度对比.md)。

| 维度 | 匹配度 | 要点 |
|------|--------|------|
| Agent Loop | ~90% | 三层循环 + TodoOrch/GroupOrch 超集 |
| 权限 | ~80% | 结构对齐；ASK auto-allow、无 permission mode |
| Tools/MCP | ~85% | 多族工具 + 搜索模式 |
| Skills | ~90% | Open Standard |
| Hooks/Plugins | ~25% | **最大缺口** |
| Context/压缩 | ~95% | L0–L5 已落地 |
| 子 Agent / Group | ~85% | Task + Group 独有编排 |
| Session | ~60% | 无 JSONL；fork 不完整 |
| 配置 | ~90% | AGENTS.md/CLAUDE.md + Git 四仓 |

**AgentRT 独有超集**：群组席位编排、PG 向量记忆 Job、医疗 OutputGuard/审计、DgSpace 四仓企业配置。

---

## 5. 数据库与迁移

- **表定义**：`db_tables/agentrt_*.yaml`  
- **迁移**：`db_tables/migrations/`（含 `20260614_memory_redesign.sql`、`20260616_agentrt_memory_timestamps_timestamptz.sql`）  
- **安装**：`thirdparty/db/install.sh` + `schema.sql`（第三方包）  
- **记忆表**：`thirdparty/db/schema/agentrt_memory.yaml` 仅在 thirdparty 副本中存在；以 migrations + `记忆设计.md` 为准演进  

---

## 6. 验收与测试

| 资源 | 说明 |
|------|------|
| [`testcase/README.md`](./testcase/README.md) | 总览 |
| `testcase/scripts/run-compact-*.sh` | 压缩 E2E |
| `testcase/scripts/run-agent-job-e2e-*.sh` | Job 调度 E2E |
| `testcase/agentrt-properties-config.md` | 配置项说明 |
| `agt2java/src/test/java/**` | 单元/集成测试（压缩、群组、TurnExtension 覆盖较好） |

---

## 7. 维护建议（按 ROI）

1. **P0** — 在 `整体架构.md` 顶部链到 `数字空间.md`（已加过时提示）；**`整体架构.html` 已加 banner**（2026-06-22）  
2. **P0** — `压缩方案.md` / `记忆设计.md` 统一 Memory Flush 表述（**压缩方案 Layer 3 已标废弃**，2026-06-22）  
3. **P1** — ~~`TaskTool` 文案 `relay_queue` → `seat_queue`~~ **已完成**（2026-06-22）  
4. **P1** — `SessionService.fork` 实现 `upToMessageId` 消息复制（**集成方案.md 已标已知限制**）  
5. **P2** — `系统架构/*.html` 增加「生成日期 / 对应设计方案版本」页脚  
6. **P2** — chatmsg 新特性补 `thirdparty/chatmsg使用文档.md` 一节  
7. **P0** — ~~`群组设计.md` UserMessageQueue 路径、L2 Classifier 标注~~ **已完成 v0.7.1**（2026-06-22）  
8. **P0** — ~~`集成方案.md` npm 包名/版本~~ **已改为 agentrt-chat@0.4.6**（2026-06-22）

---

## 8. 修订记录

| 版本 | 日期 | 说明 |
|------|------|------|
| v1.1 | 2026-06-22 | 文档对齐修复：群组 v0.7.1、集成 npm 包、压缩 Layer 3 废弃、TaskTool 文案、HTML banner |
| v1.0 | 2026-06-22 | 初版：docinfos 全库对照 agt2java/chatmsg/dgspace 代码实况 |
