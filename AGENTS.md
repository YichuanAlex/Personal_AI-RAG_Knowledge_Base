# AgentRT 项目协作说明 v1

> **Claude Code / Cursor 共享主文档（SSOT）**  
> 流程型操作见 [`.agents/skills/`](.agents/skills/)；细节见 [`agt2java/docs/`](agt2java/docs/)。

## 文档地图

| 放什么 | 路径 |
|--------|------|
| 边界、架构摘要、风格、启停 | **本文件 AGENTS.md** |
| Claude 入口 | [`CLAUDE.md`](CLAUDE.md) |
| 启停 / 验收 / 排 bug 流程 | [`.agents/skills/`](.agents/skills/) |
| 测试用例 / 记录 / 报告 | [`agt2java/docs/testcase/`](agt2java/docs/testcase/)（见 [README](agt2java/docs/testcase/README.md)） |
| 架构（按架构点） | [`agt2java/docs/architecture/`](agt2java/docs/architecture/) |
| 代码规范细节 | [`agt2java/docs/conventions.md`](agt2java/docs/conventions.md) |
| 设计 / 对齐 spec | [`agt2java/docs/superpowers/`](agt2java/docs/superpowers/) |

---

## 1. 工作区结构

| 路径 | 说明 |
|------|------|
| `/Users/admin/Documents/agentrt` | IDE 工作区根 |
| `agentrt/` | **Git 仓库根** |
| `agentrt/agt2java` | Java Runtime（**默认改动范围**） |
| `agentrt/chatmsg` | 前端，**禁止改代码** |
| `ihsmdt/mdt-agt` | MDT bundle / 默认 workspace |
| TS 基线 | `/Users/admin/Documents/github/wxp-ont/ihs_mdt/agentrt` |

## 2. 目标与原则

- 技术栈：Java 17、Spring Boot 3.4.x、Spring AI、MCP、MyBatis、PostgreSQL、WebSocket/WebPTY
- 阶段目标：先与 TS「可用对齐」，再改进；**增量演进、最小改动**
- 默认只改 `agt2java`；`chatmsg` 禁止改（除非用户解除）
- `ihsmdt/` 仅 MCP/MDT 联调时动
- 动代码前：读实现与测试；以 TS 行为为准
- 需求不清：先给 1–2 个方案再改

## 3. 代码风格（要点）

完整版见 [`agt2java/docs/conventions.md`](agt2java/docs/conventions.md)。

- 匹配周边代码风格；不做无关重构、格式化、重命名
- 注释只写非显而易见的业务逻辑；类注释「对应 TS xxx.ts」保留
- 改逻辑尽量补/更新测试；不引入无关依赖
- 输出默认中文；结论 → 改动点 → 验证方式
- Git 提交信息：简体中文，`feat/fix/docs` 前缀

## 4. 架构速览

完整版见 [`agt2java/docs/architecture/`](agt2java/docs/architecture/)（按架构点拆分）。

```
HTTP 生产（chatmsg 主路径）:
  ChatController → PromptService → MainLoopRunner → LoopTurn → SessionProcessor → StreamDispatch

TS 迁移（/command 等）:
  PromptCommand → PromptEntry → MainLoop → LoopTurn → SessionProcessor

交互恢复: ResumeWorker | 工具: ToolCallExecutor | 消息: msg/
```

**注意**：只改 `PromptEntry`/`MainLoop` **不会**自动影响 HTTP 主路径。

| 包 | 职责 |
|----|------|
| `base/action/` | REST Controller |
| `chat/loop/` | 主循环、Turn、Compaction |
| `chat/dispatch/` | Prompt 入口、Command、Shell |
| `chat/handler/` | StreamDispatch、权限、AfterLoop |
| `core/interact/` | 人机交互、ResumeWorker |
| `core/memory/` | 业务记忆（非 IDE 记忆） |
| `tools/` | 内置工具 |

## 5. SSE / chatmsg 协议

- **chatmsg 不可改**；Java 必须适配前端
- 推送：`message.part.updated`、`message.updated`、`session.status`、`interact.*`
- **禁止** `assistant.*`（前端会丢弃）
- SSE data：`{"type":"...","properties":{...}}`
- 设计：`agt2java/docs/superpowers/specs/2026-05-13-sse-event-alignment-design.md`

## 6. 本地环境与数据

| 服务 | 端口 |
|------|------|
| frontend（Vue/Vite） | **5173** | `npx vite`，代理 `/api` `/agentrt` → backend |
| backend（Spring Boot） | **5800** | `mvn -pl backend spring-boot:run` |
| ihsmdt（MCP） | 8091 | 由 `../ihsmdt/devctl.sh` 管理 |
| PostgreSQL | 5434 / `agserver` | |

- 数据：`agt2java/.run/data`；记忆：`agt2java/.run/data/memory`；日志：`agt2java/.run/logs`
- 默认 workspace：`/Users/admin/Documents/agentrt/ihsmdt/mdt-agt`
- `memory.enabled`：`application.yml` 为 false，`application-local.yml` 为 true

### 启停（常用）

```bash
cd /Users/admin/Documents/agentrt
./devctl.sh restart all    # 不确定时
./devctl.sh status
./devctl.sh stop all       # 停止
```

仅 Java / chatmsg：`restart agt2java` / `restart chatmsg`。  
详细流程：Skill **`agentrt-devctl`**。

## 7. 开发验收

改 `agt2java/src/main/**`、`src/main/resources/**` 或影响运行的 `chatmsg` 后：

1. `./devctl.sh restart backend`
2. 浏览器 **`http://localhost:5173`**，**新建会话**端到端验证
3. 可选：`cd agentrt/agt2java && mvn -Dtest=<Class> test`
4. **禁止**仅用 curl/mvn test 后声称「浏览器已验证通过」

详细流程：Skill **`agentrt-verify`**。

## 8. 测试

- 用例 / 脚本 / 记录 / 报告：`agt2java/docs/testcase/`（[README](agt2java/docs/testcase/README.md)）
- SSE 对齐设计：`agt2java/docs/superpowers/specs/`

## 9. 共享 Skills

| Skill | 何时用 |
|-------|--------|
| `agentrt-devctl` | 启停服务、查状态、日志、MCP 联调 |
| `agentrt-verify` | 改代码后的 restart + 浏览器验收 |
| `agentrt-bugfix` | 排查 bug → 最小修复 → 回归 |

路径：`.agents/skills/<name>/SKILL.md`

## 10. Maven（在 `agt2java` 下）

```bash
mvn test
mvn -Dtest=ResumeWorkerTest test
mvn clean package
```
