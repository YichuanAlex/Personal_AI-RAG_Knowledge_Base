# Bundle 外部 CLI 工具 — 总体设计方案

> 版本：v0.1（2026-06-03）
> 状态：mdt-agt 参考实现已落地（mail + tfs）；AgentRT 平台侧桥接 ⚠️ 部分

---

## 1. 需求

### 1.1 核心目标

业务 Bundle（如 `mdt-agt`）在 **不修改 AgentRT Java 内核** 的前提下，应能挂载 **领域专用、可独立演进** 的工具能力（邮件、TFS/DevOps 等）。这些能力与内置 `read`/`bash`/MCP 并列，供主智能体在编排会诊流程时调用。

用户期望：

- Bundle 的 `tools/` 目录提供 **可安装的 Python CLI 包**（`mail-cli`、`tfs-cli`），人类与 Agent 共用同一套命令
- 通过 **`cli-index.yaml`** 声明索引，平台可扫描、文档化、并按 Agent 策略决定是否暴露给 LLM
- 单次调用返回 **统一 JSON 信封**（`success` / `data` / `error`），便于 `bash` 解析或未来原生桥接
- **临床写操作走 MCP**（`mdt-clinical` 等）；`tools/` 仅承载办公协同、DevOps、邮件等 **辅助 CLI**，避免与 MCP 职责重叠

### 1.2 与内置工具、MCP 的边界

| 类型 | 典型能力 | 执行方式 | mdt-agt 示例 |
|------|----------|----------|----------------|
| 内置工具 | 文件、Shell、网络、记忆、task | JVM `@Tool` / `ToolCallback` | `read`、`bash`、`task` |
| MCP 工具 | 临床数据、院内接口、强类型写操作 | `McpToolCallback` | `mdt_clinical_*`（73 工具） |
| **Bundle CLI** | 邮件、TFS、可脚本化外系统 | 子进程 `*-cli run`（当前） | `read_email`、`tfs_get_work_item` |

原则：**Bundle CLI 不替代 MCP**；新增临床能力应优先扩展 MCP Server，而非在 `tools/` 内嵌任意二进制。

### 1.3 统一调用契约

| 维度 | 要求 | mdt-agt 现状 |
|------|------|----------------|
| 发现工具 | `*-cli list [--json]` 返回工具名列表 | ✅ |
| 执行工具 | `*-cli run <name> --json '<args>' [--json-output]` | ✅ |
| 成功响应 | `{"success": true, "data": ...}` | ✅ `envelope.ok()` |
| 失败响应 | `{"success": false, "error": "..."}`，进程 exit 1 | ✅ `envelope.fail()` |
| 配置 | YAML + `${ENV}` 占位，不提交密钥 | ✅ `email.yaml` / `tfs.yaml` |
| 索引 | `apiVersion: agentrt.cli-index/v1` | ✅ `tools/cli-index.yaml` |

### 1.4 安全与运维

| 约束 | 要求 | 实现状态 |
|------|------|----------|
| 密钥不入库 | PAT、邮箱密码用环境变量或本地 yaml（gitignore） | ✅ example + `.gitignore` |
| Agent 可见性 | 由 `AgentInfo.tools.allow/deny` 控制是否进入 LLM 工具列表 | ⚠️ 依赖平台桥接策略 |
| 写操作审计 | TFS 创建/改状态/发邮件应可记录到会话 ToolPart | ⚠️ 经 bash 时与内置工具同等 |
| 超时 | 单次 CLI 调用应有上限（建议 60–120s） | ⚠️ 由调用方 `bash` timeout 保证 |
| 临床隔离 | 禁止在 CLI 包内实现 HIS 写库 | ✅ 设计约束 + 对接标准 |

---

## 2. 架构总览

Bundle CLI 采用 **「索引 + 独立 Python 包 + 统一信封」** 模式；AgentRT 侧通过 **bash 子进程** 或（目标）**CliToolBridge** 调用。

```
Coordinator Agent (Primary)
  └─ bash / 未来 CliToolBridge
      └─ mail-cli run read_email --json '{...}' --json-output
      └─ tfs-cli run tfs_get_work_item --json '{...}' --json-output
          └─ tools.py → TOOL_HANDLERS[name](args)
              └─ IMAP/SMTP | TfsClient (REST)
```

### 2.1 目录与索引（mdt-agt）

```
ihsmdt/mdt-agt/tools/
├── cli-index.yaml          # agentrt.cli-index/v1
├── README.md
├── mail/                   # entryPoint: mail-cli
│   ├── pyproject.toml
│   ├── config/email.example.yaml → email.yaml
│   └── mail_cli/
│       ├── cli.py          # list | run
│       ├── tools.py          # read_email, send_email
│       ├── envelope.py
│       └── config.py
└── tfs/                    # entryPoint: tfs-cli
    ├── pyproject.toml
    ├── config/tfs.example.yaml → tfs.yaml
    └── tfs_cli/
        ├── cli.py
        ├── tools.py        # 14 × tfs_*
        ├── tfs_client.py
        └── tfs_similar.py
```

**`cli-index.yaml` 示例**：

```yaml
apiVersion: agentrt.cli-index/v1
groups:
  - id: tfs
    path: tfs
    entryPoint: tfs-cli
  - id: mail
    path: mail
    entryPoint: mail-cli
```

### 2.2 命令面（人类 / Agent 共用）

安装（开发态）：

```bash
cd ihsmdt/mdt-agt/tools
pip install -e mail tfs
cp mail/config/email.example.yaml mail/config/email.yaml
cp tfs/config/tfs.example.yaml tfs/config/tfs.yaml
```

发现与执行：

```bash
# 列出工具
mail-cli list --json
tfs-cli list --json

# 执行（JSON 参数 + JSON 信封输出）
mail-cli run read_email --json '{"account":"coordinator","folder":"INBOX","limit":5}' --json-output
mail-cli run send_email --json '{"account":"coordinator","to":"a@b.com","subject":"主题","body":"正文"}' --json-output

tfs-cli run tfs_get_work_item --json '{"projectId":"mdt","workItemId":12345}' --json-output
tfs-cli run tfs_fetch_query_results --json '{"projectId":"mdt","queryName":"open_tasks","top":20}' --json-output
```

Agent 侧典型包装（当前）：

```bash
tfs-cli run tfs_add_work_item_comment --json '{"projectId":"mdt","workItemId":1,"comment":"由 Agent 添加"}' --json-output
```

### 2.3 响应信封

```json
// 成功
{ "success": true, "data": { "id": 12345, "title": "..." } }

// 失败（stderr 同类结构，exit code 1）
{ "success": false, "error": "queryId 须为 GUID" }
```

非 `--json-output` 时：`data` 为字符串则原样输出，否则 pretty-print JSON；失败行前缀 `错误:`。

### 2.4 配置解析优先级

**邮件**（`mail_cli/config.py`）：

| 配置项 | 来源顺序 |
|--------|----------|
| 配置文件 | `EMAIL_CONFIG_FILE` → `mail/config/email.yaml` → `~/.agentrt/clis/email.yaml` |
| 账号 | 参数 `account` / `mailbox` → `EMAIL_ACCOUNT` → `defaultAccount` |
| 密钥 | yaml 中 `${SMTP_PASSWORD}`、`${IMAP_PASSWORD}` 展开 |

**TFS**（`tfs_cli/config.py`）：

| 配置项 | 说明 |
|--------|------|
| `defaultProject` | 未传 `projectId` 时使用 |
| `projects.{id}` | `url`、`collection`、`project`、`pat`（支持 `${TFS_PAT}`） |
| `queries[]` | 具名 WIQL 或 `queryId`，供 `tfs_fetch_query_results` |
| `collections` | `tfs_get_collections` / `tfs_set_collection` |

### 2.5 工具清单

#### mail-cli（2）

| 工具名 | 用途 | 主要参数 |
|--------|------|----------|
| `read_email` | IMAP 拉取最近邮件摘要 | `account`, `folder`（默认 INBOX）, `limit`（1–50，默认 10） |
| `send_email` | SMTP 发信（含附件） | `account`, `to`, `subject`, `body`, `cc`, `bcc`, `attachments[]` |

`send_email` 附件项：`filename` + `contentBase64` 或 `filePath`；文本类扩展名带合适 `Content-Type`。

#### tfs-cli（14）

| 工具名 | 用途 | 主要参数 |
|--------|------|----------|
| `tfs_fetch_query_results` | WIQL/具名查询列表 | `projectId`, **其一** `queryName` \| `queryId` \| `wiql`, `top` |
| `tfs_find_similar_closed_work_items` | 相似已关闭工作项 | `projectId`, `keywords`, `top`, `areaPathUnder` 等 |
| `tfs_list_repositories` | 列出 Git 仓库 | `projectId` |
| `tfs_get_work_item` | 工作项详情（含子项、标签、需求分析字段） | `projectId`, `workItemId` |
| `tfs_get_work_item_relations` | 关系与链接 | `projectId`, `workItemId` |
| `tfs_create_work_item` | 创建工作项（可挂父级） | `projectId`, `type`, `title`, `description`, `assignedTo`, `parentId` |
| `tfs_upload_work_item_attachment` | 上传附件到工作项 | `projectId`, `workItemId`, `filePath`, `comment` |
| `tfs_add_work_item_tags` | 打标签 | `projectId`, `workItemId`, `tags`, `merge` |
| `tfs_add_work_item_comment` | 添加讨论评论 | `projectId`, `workItemId`, `comment` |
| `tfs_update_demand_analysis` | 更新 `Winning.Demand.Analysis` | `projectId`, `workItemId`, `analysis` |
| `tfs_update_work_item_state` | 更新状态 | `projectId`, `workItemId`, `state` |
| `tfs_download_attachments` | 下载工作项附件到目录 | `projectId`, `workItemId`, `outputDir` |
| `tfs_get_collections` | 列出 TFS 集合 | — |
| `tfs_set_collection` | 切换当前集合 | `collection` |

### 2.6 与 AgentRT 运行时集成（目标 vs 现状）

| 集成点 | 目标形态 | 现状 |
|--------|----------|------|
| Bundle 扫描 | `ResourceType.TOOLS` + `cli-index.yaml` 生成工具元数据 | ⚠️ 对接标准已约定，自动注册待完善 |
| LLM 调用 | `CliToolBridge`：按索引 spawn `entryPoint run`，解析信封 | ⚠️ 多通过 `bash` 拼命令 |
| 权限 | `AgentResourceAllow` 对 `mail_*` / `tfs_*` 独立 allow/deny | ⚠️ 与 bash 同级 |
| 文档 | `tools/{id}/manifest.md` 与 CLI 参数对齐 | ❌ mdt-agt 未建 manifest |

---

## 3. 参考实现对比

### 3.1 mdt-agt Bundle CLI（本方案基准）

```
特征                  做法
──────────────────  ────────────────────────────────
工具定义              Python TOOL_HANDLERS 字典
CLI 框架              click（list / run）
配置                  YAML + 环境变量占位
输出                  统一 envelope（success/data/error）
索引                  cli-index.yaml v1
临床数据              明确不走 CLI，走 MCP
```

### 3.2 AgentRT 内置 bash

```
特征                  Bundle CLI                    bash 直接调用
──────────────────  ────────────────────────────  ─────────────────────
参数校验              tools.py 内校验               无
可发现性              list --json                   无
多工具包              cli-index 多 group            单次命令
输出结构              固定 JSON 信封                 自由文本
推荐场景              稳定领域 API                  一次性脚本
```

### 3.3 MCP（mdt-clinical）

```
特征                  Bundle CLI                    MCP
──────────────────  ────────────────────────────  ─────────────────────
协议                  本地子进程 + JSON             MCP JSON-RPC
类型/schema           代码内约定（待 manifest）     服务端 tools/list
连接管理              无长连接                      McpClientService 重连
适用                  邮件、TFS、办公自动化          临床读写、院内接口
```

---

## 4. 差距分析

> 标注：✅ 已实现 · ⚠️ 部分实现 · ❌ 未实现

### P0 — 参考包可用性（✅ mdt-agt 已完成）

#### 4.1 双 CLI 包与索引 ✅

- `mail-cli`、`tfs-cli` 可 `pip install -e`
- `cli-index.yaml` 登记 `entryPoint` 与相对路径

#### 4.2 统一 list/run 与信封 ✅

- `cli.py` 双命令与 `--json-output`
- 异常捕获 → `fail()` + `sys.exit(1)`

#### 4.3 配置与密钥隔离 ✅

- `*.example.yaml` + `config/.gitignore`
- `${TFS_PAT}`、`${SMTP_PASSWORD}` 等展开

### P1 — 平台桥接（进行中）

#### 4.4 自动注册为 LLM 工具 ⚠️

**现状**：对接标准规定 `tools/cli-index.yaml`；运行时多依赖 Agent 通过 `bash` 调用 `*-cli`。

**待办**：

- `CliToolBridge`：读取索引 → 为每个 `TOOL_HANDLERS` 生成 `ToolCallback`（或文档化别名）
- 工具名约定：`mail_read_email`、`tfs_get_work_item`（避免与内置/MCP 冲突）

#### 4.5 manifest / JSON Schema ❌

**现状**：无 `tools/mail/manifest.md`、`tools/tfs/manifest.md`。

**待办**：

- 每个 group 一份 manifest：描述、参数 schema、示例、安全域（read/write）
- 与 `list --json` 输出交叉校验（CI）

#### 4.6 权限与审计 ⚠️

**待办**：

- `coordinator` 默认 allow 邮件读 + TFS 读；写操作（`send_email`、`tfs_create_work_item`）走 deny 或 ASK
- ToolPart 记录 `cliGroup` + `toolName` + 脱敏参数

### P2 — 增强

#### 4.7 新 CLI 包模板 ❌

**待办**：`tools/_template/`（pyproject、envelope、cli-index 片段、example 配置）。

#### 4.8 结果多模态 ❌

**待办**：大附件/长 WIQL 结果溢出到 workspace 文件，信封只返回路径摘要（对齐内置工具磁盘溢出策略）。

#### 4.9 集成测试 ❌

**待办**：`tests/test_cli_envelope.py` 对 mock IMAP/TFS 做契约测试；可选 mark 真实环境 E2E。

---

## 5. 改进实施计划

### Phase 1：参考实现固化 — ✅ 已完成（mdt-agt）

```
序号  任务                              涉及路径                              状态
───  ────────────────────────────────  ────────────────────────────────────  ──────
1.1  mail-cli 读/send                   tools/mail/                           ✅
1.2  tfs-cli 14 工具                     tools/tfs/                            ✅
1.3  cli-index.yaml                      tools/cli-index.yaml                  ✅
1.4  配置示例与 gitignore                */config/                             ✅
```

### Phase 2：平台桥接 — 进行中

```
序号  任务                              涉及组件                              状态
───  ────────────────────────────────  ────────────────────────────────────  ──────
2.1  扫描 cli-index 生成工具元数据       BundleLoader / ResourceService        ⚠️
2.2  CliToolBridge 子进程调用            tools/cli/（待建）                     ❌
2.3  Agent allow/deny 细粒度            coordinator + AgentInfo               ⚠️
2.4  manifest.md + schema               tools/{mail,tfs}/                     ❌
```

### Phase 3：生态 — 未开始

```
序号  任务                              说明                                  状态
───  ────────────────────────────────  ────────────────────────────────────  ──────
3.1  CLI 包脚手架                        新领域工具 30 分钟接入                 ❌
3.2  大结果溢出                          与 ToolCallHandler 对齐                ❌
3.3  CI 契约测试                         list/run/envelope                       ❌
```

---

## 6. 测试策略

### 6.1 本地人工冒烟（不需要 AgentRT）

```bash
cd ihsmdt/mdt-agt/tools
pip install -e mail tfs

mail-cli list --json
mail-cli run read_email --json '{"account":"coordinator","limit":3}' --json-output

tfs-cli list --json
tfs-cli run tfs_get_collections --json '{}' --json-output
tfs-cli run tfs_get_work_item --json '{"projectId":"mdt","workItemId":<已知ID>}' --json-output
```

### 6.2 契约测试（不需要真实外网）

| 用例 | 断言 |
|------|------|
| 无效 JSON 参数 | `success: false`，exit 1 |
| 未知工具名 | `error` 含「未知」 |
| `list --json` | `data.tools` 长度 = 2 / 14 |
| 缺配置 | `error` 提示 yaml 路径 |

### 6.3 Agent E2E（需要 LLM + 凭据）

| 场景 | 预期 |
|------|------|
| Coordinator 查邮件 | `bash` 调用 `mail-cli run read_email` → 会话可见摘要 |
| 关联 TFS 缺陷 | `tfs_get_work_item` + `tfs_add_work_item_comment` |
| 临床写患者数据 | **仅** MCP，不出现 `mail-cli`/`tfs-cli` 误用 |

### 6.4 验证矩阵

```
测试场景               Phase 1     Phase 2     Phase 3
────────────────────  ──────────  ──────────  ──────────
list/run 信封           ✅
mail 读/send            ✅（凭据）
tfs 14 工具             ✅（凭据）
cli-index 扫描          —           ⚠️
CliToolBridge           —           ❌
manifest/schema         —           ❌
权限分级                —           ⚠️
CI 契约                 —           —           ❌
```

---

## 7. 关键设计决策

### Q1：为什么用独立 Python CLI 而不是全写进 Java？

领域工具（IMAP、TFS REST）迭代快、依赖多，放在 Bundle 内 **可版本化、可单独 pip 安装**，不阻塞 AgentRT 发版。Java 侧只保留薄桥接（索引 + 子进程 + 信封解析）。

### Q2：为什么临床不走 CLI？

临床接口需要 MCP 的类型化 schema、审计、院内网络策略与 `mdt-clinical` 统一治理；CLI 适合 **办公/DevOps** 类、低耦合脚本化能力。见 `对接标准.md` §4.8。

### Q3：Agent 现在怎么调用这些工具？

**当前推荐**：在 Skill/Agent 提示中给出标准 `bash` 命令模板（含 `--json-output`），由 `BashTool` 执行并解析 JSON。

**目标**：平台根据 `cli-index.yaml` 自动生成工具定义，Agent 直接 `tool_call`，无需手写 CLI 字符串。

### Q4：工具名为何带 `tfs_` / 邮件无前缀？

TFS 包内 14 个 handler Historically 带前缀，避免与 MCP 或未来内置工具重名；mail 仅 2 个且领域唯一，保持短名。桥接层可加 **`group_` 前缀**（如 `tfs_get_work_item` → 暴露名不变）。

### Q5： envelopes 为何不用 MCP 的 content 数组？

CLI 面向 **脚本与 bash 管道**，单行 JSON 信封最简单；与 MCP 多段 content 的互转留待 `CliToolBridge` 统一做适配。

---

## 8. 文件清单

```
路径（mdt-agt）                              状态    说明
─────────────────────────────────────────  ──────  ──────────────────────────
tools/cli-index.yaml                        ✅      索引 mail / tfs
tools/mail/pyproject.toml                   ✅      entry_points: mail-cli
tools/mail/mail_cli/cli.py                  ✅      list / run
tools/mail/mail_cli/tools.py                ✅      read_email, send_email
tools/mail/mail_cli/envelope.py             ✅      ok / fail / dumps
tools/mail/mail_cli/config.py               ✅      多账号 SMTP/IMAP
tools/tfs/pyproject.toml                    ✅      entry_points: tfs-cli
tools/tfs/tfs_cli/cli.py                    ✅      list / run
tools/tfs/tfs_cli/tools.py                  ✅      14 × TOOL_HANDLERS
tools/tfs/tfs_cli/tfs_client.py             ✅      REST 封装
tools/tfs/tfs_cli/tfs_similar.py            ✅      相似关闭项
tools/tfs/config/tfs.example.yaml           ✅      项目/查询/集合
agentrt/.../CliToolBridge.java              ❌      平台桥接（待建）
tools/mail/manifest.md                      ❌      规范形态文档
tools/tfs/manifest.md                       ❌      规范形态文档
```

**相关文档**：`对接标准.md` §4.8、`工具设计.md` §1（内置 vs MCP）、`docs/architecture/builtintools.md`。
