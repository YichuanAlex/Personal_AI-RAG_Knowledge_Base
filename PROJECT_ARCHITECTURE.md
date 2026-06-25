# IHS-灵犀智能体平台 · 项目架构与关系参考

> 供 Agent 快速理解五个子项目的定位、职责边界与交互方式。

---

## 总览

| 项目 | 语言/框架 | 核心职责 | 端口 |
|------|-----------|----------|------|
| **agt2java** | Java 17 · Spring Boot 3.4 | AI Agent 运行时引擎——推理循环、工具调度、SSE 流式推送、会话/记忆持久化 | 5700（独立）/ 5800（嵌入） |
| **backend** | Java 17 · Spring Boot 3.4 · SQLite | Agent 管理控制台——定义 CRUD、资源绑定、工作空间、文件树；嵌入 agt2java 共 JVM | 5800 |
| **chatmsg** | Vue 3 · TypeScript · Vite | 可嵌入的对话 UI 组件库（npm 包 `agentrt-chat`）——消息渲染、SSE 消费、prompt 生命周期 | 3700（预览） |
| **frontend** | Vue 3 · TypeScript · Vite · Tailwind | Web 管理壳——导航、会话列表、Agent/技能/自动化管理等页面；消费 chatmsg 做核心对话 | 5173（dev） |
| **desktop** | Electron 31 · Vue 3 · TypeScript | 桌面壳——打包 backend JAR + **frontend** SPA + JRE 为可分发安装包；反向代理、系统托盘、自动更新（当前暂嵌 chatmsg，将来切换为 frontend） | — |

---

## 架构关系图

```
┌─────────────────────────────────────────────────────────────────┐
│  desktop (Electron 桌面壳)                                       │
│  ┌───────────────────────────────────────────────────────────┐   │
│  │  Shell UI (TitleBar + StatusBar + SettingsPanel)          │   │
│  │                                                           │   │
│  │  ┌─────────────────────────────────────────────────────┐ │   │
│  │  │  frontend (WebContentsView / StaticServer 代理)      │ │   │
│  │  │  ShellSidebar · SessionPageView · AgentHub…          │ │   │
│  │  │  (当前暂嵌 chatmsg，将来切换为 frontend SPA)        │ │   │
│  │  └─────────────────────────────────────────────────────┘ │   │
│  │                                                           │   │
│  │  BackendProcess ──spawn──▶ java -jar agentrt-exec.jar    │   │
│  └───────────────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────────────┘

┌───────────────────────────────────────────────┐  ┌──────────┐
│  frontend (Web 管理壳, Vite dev 5173)          │  │  dgspace │
│  ┌───────────────────────────────────────────┐ │  │ (Git 仓库│
│  │  ShellSidebar · TasksWelcome · AgentHub… │ │  │  配置源) │
│  │                                           │ │  └──────────┘
│  │  ┌─────────────────────────────────────┐ │ │
│  │  │  chatmsg (SessionPageView)          │ │ │
│  │  │  嵌入组件, npm 依赖 agentrt-chat   │ │ │
│  │  └─────────────────────────────────────┘ │ │
│  └───────────────────────────────────────────┘ │
│                                               │
│  Vite proxy:                                  │
│    /agentrt/* ──▶ localhost:5800 ──┐          │
│    /api/*     ──▶ localhost:5800 ──┤          │
│                                     │          │
└───────────────────────────────────────┘          │
                                                   │
┌──────────────────────────────────────────────────┘
│  backend (管理控制台, port 5800)
│  ┌─────────────────────────────────────────────┐
│  │  /api/* — CRUD 端点 (MyBatis-Plus · SQLite) │
│  │    app-agents · avatars · skills · tools     │
│  │    MCP · A2UI · sessions · workspace         │
│  │    file-tree · memory · bridge               │
│  ├─────────────────────────────────────────────┤
│  │  嵌入 agt2java (@EnableAgentRT)              │
│  │  ┌─────────────────────────────────────────┐ │
│  │  │  agt2java (AgentRT 运行时)              │ │
│  │  │  /agentrt/* — 会话·对话·SSE·工具·记忆  │ │
│  │  │  PostgreSQL · JPA/MyBatis · Caffeine    │ │
│  │  │  DgSpace Git Sync · LLM 推理循环       │ │
│  │  └─────────────────────────────────────────┘ │
│  └─────────────────────────────────────────────┘
└─────────────────────────────────────────────────┘
```

---

## 各项目详解

### 1. agt2java — AgentRT Java 运行时

**定位**：系统核心引擎，负责 AI Agent 的推理循环、工具调用、SSE 流式推送和所有运行时数据持久化。

**两种运行模式**：

| 模式 | 触发条件 | 端口 | CORS | 数据源 |
|------|----------|------|------|--------|
| **独立** | 直接启动 `AgentRTApplication` | 5700 | 开启 | PostgreSQL（独立库） |
| **嵌入** | 被 backend 通过 `@EnableAgentRT` 引入 | 由宿主决定（5800） | 关闭 | PostgreSQL（共享库，独立 schema） |

**核心请求链路**：
```
ChatController → ChatService → PromptEntry → CreateUserMessage → MainLoopRunner
  → LoopIterExecutor → SessionProcessor → StreamDispatch (SSE)
    → ToolCallExecutor → ToolInvoker → [内置/MCP/REST/CLI 工具]
```

**关键能力**：
- 36 个 REST Controller（会话、对话、交互、MCP、记忆、调度、DgSpace 等）
- 20+ 类内置 Agent 工具（bash、file read/write/edit、glob/grep、DB query、MCP bridge、REST bridge、memory、group、todo 等）
- 上下文压缩管线（L2~L5 四级压缩 + 溢出应急处理）
- 多 Agent 圆桌编排（GroupOrch → SeatDispatcher → GroupRouting）
- MCP 双向集成（既是客户端消费外部 MCP，又是服务端暴露 `/mcp` SSE 端点）
- REST Catalog 同步（从 Consul 发现 Akso 微服务，桥接为可调用工具）
- DgSpace Git 同步（定时拉取 agent/avatar/skill 配置仓库）
- WebPTY 终端（WebSocket 远程 shell）
- ACP 协议（IDE/编辑器集成）
- LLM Provider 管理（通义/GLM/DeepSeek/Ollama，OAuth 流程）

**数据存储**：
- PostgreSQL：会话、消息、记忆、交互、作业、分享等全部运行时数据
- DgSpace Git：Agent 定义、Avatar 配置、技能描述、分组编排
- Caffeine：会话热缓存（bounded + TTL）
- 文件系统：磁盘存储模式下的会话/记忆文件

**特殊约定**（见 CLAUDE.md）：
- `RestSwaggerCatalogSync.java:64-72` — 跳过 `gateway-` 和 `unknown` 分区
- `RestSwaggerCatalogSync.java:124-127` — 过滤 `excludeGroups`（`ccp.server`, `winex.appfw`）

---

### 2. backend — Agent 管理控制台

**定位**：管理层面的 REST API 服务器，负责 Agent 定义、资源绑定、工作空间等管理型 CRUD 操作。嵌入 agt2java 共享 JVM，对外统一暴露端口。

**核心架构**：
- **主数据源**：SQLite（`.run/agentic.db`，MyBatis-Plus）—— 存储所有管理元数据（25 张表）
- **次数据源**：PostgreSQL（条件桥接，`agentrt.datasource.bridge.enabled=true`）—— 透查 agt2java 运行时数据
- **嵌入 agt2java**：通过 `@EnableAgentRT` 注解引入运行时，`/agentrt/*` 端点由 agt2java 处理

**API 端点**（`/api/*`）：

| 路径前缀 | 负责内容 |
|----------|----------|
| `/api/app-agents` | Agent 定义 CRUD、发布/下线生命周期 |
| `/api/avatar-instances` | Avatar（实例角色）CRUD、状态切换、配置文件 |
| `/api/skills` | 技能资源 CRUD、Agent/Avatar 绑定 |
| `/api/tools/*` | 工具资源 CRUD、Agent/Avatar 绑定 |
| `/api/mcp/*` | MCP 服务 CRUD、连接/断开/同步工具 |
| `/api/a2ui-templates` | A2UI 模板 CRUD、版本晋升、绑定 |
| `/api/sessions` | 会话列表/详情/创建/更新/删除 |
| `/api/agentrt-bridge` | 只读桥接查询 agt2java 会话/消息/todo |
| `/api/memories` | 记忆目录/列表/详情/归档/审计 CRUD |
| `/api/workspace` | 工作空间 CRUD + 文件树懒加载 |
| `/health` | 健康检查 |

**数据模型**（SQLite 25 张表）：
- Agent 定义 + 版本
- Avatar 实例 + 配置文件 + 版本
- 6 类资源绑定表（agent-avatar ↔ skill/tool/MCP/A2UI）
- 运行时镜像表（从 agt2java PG 同步的 sessions/messages/parts/memory）

---

### 3. chatmsg — 对话 UI 组件库

**定位**：可嵌入的 Vue 3 对话界面组件库（npm 包 `agentrt-chat`），负责消息渲染、SSE 消费、prompt 生命周期管理。被 frontend 和 desktop 两个宿主消费。

**⚠️ 严格只读约定**：代码变更需明确授权；Java 后端必须适配 chatmsg 的 SSE 协议，不能反过来。

**公开 API**（`src/index.ts`）：
- `SessionPageView` — 全页嵌入式对话 UI（主组件）
- `PromptArea` — 独立输入区组件
- `InlineCommandPalette` — 命令面板
- `ZhDictionary` — 中文 i18n
- `provideAgentrtSessionDirectory` / `getAgentrtSessionDirectory` — 目录上下文
- `ensureSessionRestAuth` / `injectRestAuthForSession` — REST 认证注入
- `fetchDbStatus` / `patchSessionDatasource` — 数据源 API
- `fetchAgentConnectors` / `patchSessionConnector` — 连接器 API

**内部架构层级**：
| 层级 | 目录 | 职责 |
|------|------|------|
| 嵌入层 | `embedded/` | SessionPageView 组装、props、嵌入对话框宿主 |
| 页面编排层 | `sespage/` | PageHandlers/PageState/PageSingletons、事件流编排 |
| 会话层 | `session/` | SessionDataContext、SSE、SessionApi、路由、认证 |
| 单轮层 | `sesturn/` | TurnView、AssistantTimelineView、工具分组、推理卡片 |
| 消息片段层 | `msgpart/` | 双级注册表（PART_MAPPING + ToolRegistry）、工具/文本/推理渲染 |
| 输入层 | `prompt/` | PromptArea、PromptSubmitHandler、命令面板、文件上传 |
| Markdown层 | `markdown/` | MarkdownView、A2UI 扩展、Chart 扩展、morphdom DOM diff |
| 运行时层 | `runtime/` | GlobalSyncContext、i18n、主题、平台检测 |
| Widget层 | `widget/` | 原子 UI 组件（Button/Icon/Tabs/Toast/Dialog） |

**SSE 协议约定**：
- 消费的事件类型：`message.part.updated`、`message.updated`、`session.status`、`interact.*`、`prompt.start/complete/error`
- **禁止** `assistant.*` 事件类型（前端丢弃）
- 16ms 合并窗口去重 SSE 事件
- 空闲信号三源合并（`session.status idle` + `prompt.complete` + `prompt_error`）→ 单次 `onPromptStop`

**技术栈**：Vue 3 · TypeScript · Tailwind CSS · Immer · marked + katex + shiki · echarts · morphdom · DOMPurify · Zod · remeda · docx/jspdf/xlsx（导出） · win-design-next/win-design-ai/win-design-a2ui-vue（设计系统）

---

### 4. frontend — Web 管理壳

**定位**：面向用户的 Web SPA，提供导航框架和所有管理页面（Agent、技能、自动化、文件、连接器、数据源、记忆）。核心对话体验由 chatmsg 提供。

**导航结构**（无 Vue Router，用 Pinia `shell.section` 状态切换）：

| section | 页面组件 | 数据来源 |
|---------|----------|----------|
| `tasks` | TasksWelcome + SessionPageView | agt2java API + chatmsg SSE |
| `agents` | AgentHubPage + AgentCard + CreateAgentModal | **Mock 数据**（待接入） |
| `skills` | SkillsPage + SkillCard | **Mock 数据**（待接入） |
| `automation` | AutomationPage + AutomationCard | **Mock 数据**（待接入） |
| `more` → files | FilesPage | backend `/api/workspace/file-tree` |
| `more` → connections | ConnectionsPage | **Mock 数据**（待接入） |
| `more` → data-sources | DataSourcesPage | **Mock 数据**（待接入） |
| `more` → memories | MemoriesPage | **Mock 数据**（待接入） |

**布局**：左 ShellSidebar（导航 + 会话列表 + 工作空间分组） | 中内容区（chatmsg 或管理页） | 右 ShellRightSidebar（文件树）

**API 代理**（`vite.config.ts`）：
- `/agentrt/*` → `localhost:5800`（agt2java 运行时端点）
- `/api/*` → `localhost:5800`（backend 管理端点）

**关键 composables**：
- `useSessionList` — 会话 CRUD（list/create/delete，调 agt2java）
- `useGroupList` — 圆桌分组列表 + 启动
- `useWorkspaceList` — 工作空间分组下的会话列表
- `useWorkspaceStore` — 工作空间 CRUD（调 backend）

**Electron 感知**：TasksWelcome 检测 `window.api?.invoke`，调用 `config:selectDgspacePath` 打开原生目录选择器。

---

### 5. desktop — Electron 桌面壳

**定位**：打包分发用原生桌面应用，将 backend JAR + **frontend** SPA + JRE 捆绑为一个可安装产品（名称 "IHS-灵犀智能体"）。

> **当前状态**：desktop 暂时嵌入 chatmsg SPA 作为内容区；将来将切换为打包完整的 frontend SPA（包含导航、Agent 管理等全部页面），届时 desktop 将是一个完整的桌面端应用而非仅对话窗口。

**运行模式**：

| 模式 | 说明 | 当前状态 |
|------|------|----------|
| **local** | 本机启动 Java backend 进程 | ✅ 可用 |
| **remote** | 连接远程 backend URL | ❌ UI 显示"暂未开放" |

**核心架构**：
- **Shell 窗口**：自定义 TitleBar（40px） + 内容区 + StatusBar（28px）
- **内容区**：WebContentsView 加载前端 SPA（当前为 chatmsg，将来为 frontend）
- **BackendProcess**：spawn `java -jar agentrt-exec.jar`，健康轮询 `/agentrt/health`（2s）
- **StaticServer**：生产模式下内建 HTTP 服务——serve 前端静态文件 + 反向代理 `/agentrt/*` 和 `/api/*` 到 backend（含 SSE 流式支持）
- **NotificationBridge**：拦截前端 BrowserView 的 `notify:` console 日志 → 转为 OS 桌面通知
- **TrayManager**：系统托盘图标（健康/错误状态切换）
- **UpdateManager**：electron-updater 自动更新

**打包流程**（`scripts/pack.sh` 7 步）：
1. npm install
2. 构建 agt2java JAR（Maven）→ `resources/backend/agentrt-exec.jar`
3. 构建 chatmsg SPA（Vite）→ `resources/chatmsg/` **（将来改为构建 frontend SPA → `resources/frontend/`）**
4. 下载/捆绑 JRE 17（Adoptium/Temurin）→ `resources/backend/jre/`
5. Electron Forge make → .dmg (macOS) / .exe (Windows) / .AppImage (Linux)

**IPC 通道**（typed discriminated union）：
- `backend:*` — 状态/启动/停止/重启/配置
- `config:*` — 获取/设置配置
- `window:*` — 最小化/最大化/关闭
- `update:*` — 检查/下载/安装更新
- `notify:*` — 桌面通知
- `settings:*` — 设置面板

**资源目录**（`resources/`，打包为 `extraResource`）：
- `backend/agentrt-exec.jar` — backend + agt2java fat JAR
- `backend/jre/` — 捆绑 JRE 17
- `chatmsg/` — chatmsg 构建产物 **（将来替换为 `frontend/` — frontend 构建产物）**
- `static/` — 托盘图标
- `icons/` — 应用图标

---

## 交互关系详述

### 数据流与 API 路径

```
用户操作
  │
  ├── Web 浏览器 ──▶ frontend (5173)
  │     │  Vite proxy
  │     ├── /agentrt/* ──▶ backend:5800 ──▶ agt2java (嵌入) ──▶ PostgreSQL
  │     ├── /api/*     ──▶ backend:5800 ──▶ SQLite (管理数据)
  │     └── chatmsg SSE ──▶ agt2java /agentrt/event ──▶ StreamDispatch
  │
  ├── 桌面应用 ──▶ desktop Electron
  │     │  StaticServer 代理
  │     ├── /agentrt/* ──▶ BackendProcess (localhost:{port}) ──▶ agt2java ──▶ PostgreSQL
  │     ├── /api/*     ──▶ BackendProcess (localhost:{port}) ──▶ backend ──▶ SQLite
  │     ├── 静态文件   ──▶ resources/chatmsg/ (当前) → resources/frontend/ (将来)
  │     └── OS 通知    ──▶ NotificationBridge (console → electron.Notification)
  │
  └── IDE ──▶ ACP 协议 ──▶ agt2java core/acproto ──▶ AcprotoSessionManager
```

### 嵌入与依赖关系

```
backend ──Maven依赖──▶ agt2java (agentrt:0.1.14-SNAPSHOT)
frontend ──npm依赖──▶ chatmsg (agentrt-chat:^0.5.3)
desktop ──打包嵌入──▶ backend JAR + chatmsg SPA (当前) → frontend SPA (将来) + JRE

agt2java ──Git同步──▶ dgspace (配置仓库)
backend ──只读桥接──▶ agt2java PostgreSQL (条件启用)
```

### 端口分配

| 服务 | 默认端口 | 说明 |
|------|----------|------|
| agt2java（独立模式） | 5700 | 直接启动 AgentRTApplication |
| backend（嵌入模式） | 5800 | AgenticApplication，含 agt2java |
| chatmsg dev/preview | 3700 | Vite dev server |
| frontend dev | 5173 | Vite dev server |
| PostgreSQL | 5434 (dev) / 5432 (default) | 运行时数据 |
| ihsmdt MCP | 8091 | MDT MCP 服务器 |
| Consul | 8500 | REST catalog 服务发现 |

---

## 开发约定速查

1. **chatmsg 只读**：除非明确授权，不修改 chatmsg 代码；agt2java 须适配 chatmsg SSE 协议
2. **SSE 事件禁令**：后端不得发送 `assistant.*` 类型事件
3. **测试清理端口**：测试完毕主动 `kill $(lsof -ti:<port>)`，不留残余进程
4. **REST Catalog 过滤**：跳过 `gateway-` 和 `unknown` 分区；排除 `ccp.server`、`winex.appfw` 分组
5. **backend 双数据源**：SQLite（管理）+ PostgreSQL（桥接，条件启用），MyBatis-Plus vs JPA 各管各的
6. **desktop 单实例**：`app.requestSingleInstanceLock()`，二次启动只激活已有窗口

---

## 文档与工具

| 路径 | 内容 |
|------|------|
| `AGENTS.md` | 项目协作约定 SSOT |
| `CLAUDE.md` | Claude Code 入口 + 代码关键点 |
| `agt2java/docs/architecture/` | 运行时架构文档 |
| `agt2java/docs/conventions.md` | 代码规范 |
| `chatmsg/docs/chatmsg使用文档.md` | chatmsg API 与嵌入指南 |
| `chatmsg/docs/EVENT_TREE.md` | SSE 事件 → 前端渲染映射 |
| `chatmsg/docs/COMP_TREE.md` | 组件关系树 |
| `docinfos/` | 设计文档、DB 表规格、测试用例 |
| `devctl.sh` | 开发控制脚本（启停/查端口/看日志） |
