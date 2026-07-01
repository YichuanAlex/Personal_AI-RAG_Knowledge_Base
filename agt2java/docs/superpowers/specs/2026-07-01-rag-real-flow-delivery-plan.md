# RAG 真实全流程交付施工计划

> 日期：2026-07-01  
> 状态：开工版 SSOT  
> 面向：施工队 / DeepSeek / 前端与后端联调  
> 目标：今天完成可浏览器联调的真实 RAG 全流程，包括文档处理、富文本解析、后端真实 RAG、前端知识库管理与召回测试。

## 1. 管理结论

当前 RAG 主干方案正确，未走偏：独立 `agentrt-rag` 模块、`RagService` 门面、pgvector HNSW、BGE embedding、BM25、RRF hybrid、rerank、small-to-big、metadata filter、Agent `knowledge_search` 与 `<knowledge>` 注入均符合企业级 RAG 主线。

但今天施工目标已经从旧文档里的“mock/文本管理台 v1”升级为“真实 RAG 全流程联调”。因此施工以本文为今日开工口径，旧文档作为背景与历史依据，不再作为今日范围唯一依据。

## 2. 现有文档口径检查

| 文档 | 状态 | 用法 |
|---|---|---|
| `docinfos/设计方案/RAG实施规格.md` | 主架构规格，方向正确 | 作为架构边界、模块约束、长期分期依据 |
| `agt2java/docs/superpowers/specs/2026-06-30-knowledge-management-ui-design.md` | UI v1 规格，偏旧 | 作为页面结构参考；其中“mock/仅文本/后置PDF”已被今天目标覆盖 |
| `temp/RAG-todo-latest.md` | 昨日生产化清单 | 作为历史进度参考；今天要按真实文件/富文本目标重排 |
| `temp/RAG-todo-full.md` | 完整 backlog | 可作长期 backlog；不要直接照旧“今天目标”执行 |
| 本文 | 今日施工 SSOT | 施工队按本文 Phase 0 → Phase 4 执行 |

## 3. 今日目标

今天的目标不是只证明单测通过，也不是只做 UI 美化，而是跑通一个可演示、可联调、可继续评估的真实 RAG 闭环：

```text
真实文档/富文本上传
  → 文档解析（md/txt/pdf/html）
  → 清洗与结构化文本
  → 切块 / chunk preview
  → embedding + BM25 tokens
  → pgvector 入库
  → 文档列表可见
  → 前端召回测试可调参
  → Agent 对话可通过 <knowledge> / knowledge_search 命中
```

## 4. 阶段划分

### Phase 0 — 开工闸门与接口归一

目标：避免施工队一上来做错服务、错接口、错验收口径。

必做：
1. 确认前端 `/api/knowledge/*` 最终由哪个服务承载：`backend` 还是 `agt2java`。
2. 确认 Vite/网关代理路径。
3. 确认前端不可直连无鉴权 `/agentrt/api/rag/*`，除非明确作为调试口。
4. 处理硬编码 API Key：本地/私有配置可用，不能继续扩大明文传播。
5. 记录当前服务端口、context path、启动命令。

验收：
- `/api/knowledge/summary`、`/api/knowledge/list`、`/api/knowledge/retrieve-test` 路径明确，不再猜。
- `mvn -q -pl agentrt-rag test` 通过。

### Phase 1 — 文档处理与解析真实化（今天第一优先级）

目标：把摄入入口从 demo 文本升级为真实文档处理。

必做：
1. 文件上传协议：推荐 `multipart/form-data`，至少支持 `.md`、`.txt`、`.pdf`，并为 `.html`/富文本提供入口。
2. `DocumentSource` 或上传 DTO 扩展：`format`、`sourceUri`、`originalFilename`、`bytes/base64` 或 multipart 文件。
3. PDF Reader 改为真实二进制输入，不再用 String/ISO-8859-1 绕行。
4. HTML/富文本 Reader：清洗 `script/style`，保留标题、段落、列表、表格文本、链接文本，输出 Markdown/结构化纯文本。
5. 解析结果回传：`status`、`format`、`parsedChars`、`chunks`、`embedded`、`failures`。
6. 修复 BM25-only 摄入风险：embedding 为空时 `PgVectorStore.upsert` 不能 NPE。

验收：
- 上传真实 `.md` 文件：chunks > 0，列表可见，检索命中。
- 上传真实 `.txt` 文件：chunks > 0，列表可见，检索命中。
- 上传真实小 PDF：解析文本非空，chunks > 0，检索命中。
- 上传/粘贴 HTML 富文本：标题/列表/表格文本可检索，`script/style` 不入库。
- PDF 无效/加密/空内容时前端能看到明确失败原因。

### Phase 2 — 后端 RAG 联调闭环

目标：确保真实摄入数据能经过 RAG 引擎完整召回。

必做：
1. `/api/knowledge/upload` 或 `/upload-file` 调 `RagService.ingest`。
2. `/api/knowledge/list`、`summary`、`delete`、`retrieve-test` 与真实库联通。
3. topK/minScore 前后端双重 clamp。
4. 检索错误不再静默吞掉，要区分“无结果”和“后端失败”。
5. `knowledge_search` 使用正确 workspaceScope，不再硬编码空 scope。
6. `<knowledge>` 注入在真实会话 step=1 生效，且位于 `<memory_preload>` 前。

验收：
- 上传 → 列表 → 检索 → 删除 → 再检索不命中，全链路通过。
- Vector-only / Hybrid / Hybrid-rerank 至少能返回可解释结果；rerank 不可用时明确提示或降级。
- 后端失败时前端展示错误横幅，不显示成“无结果”。

### Phase 3 — 前端知识库工作台打磨

目标：达到可给 PM/团队联调使用的 Dify 对标体验。

必做：
1. 文档页：文件上传/拖拽、列表、搜索、集合筛选、分页、删除确认。
2. 集合下拉：改成设计体系内可搜索选择，从 `summary.collections` 驱动。
3. 检索测试页：query、collection、topK、minScore、mode、耗时、命中数、score 可视化。
4. 三列模式对比：纯向量 / 混合 / 混合+重排。
5. 空/加载/错误态：骨架屏、空态引导、重试按钮、解析失败提示。
6. 设置/处理页：至少展示只读配置：embedding 模型、rerank 开关、chunk size/overlap、contextual、PDF/HTML 支持状态。

验收：
- 浏览器访问 `/knowledge` 可完成上传、列表、检索、删除。
- 页面不依赖 curl 才能证明成功。
- 空库、错误、加载、无命中状态都清晰。

### Phase 4 — 真实业务评估与交付报告

目标：证明效果，不靠感觉。

必做：
1. 建第一版真实业务黄金集：至少 10-20 条 query，后续扩到 50-100 条。
2. 记录每条 query 的期望文档/片段。
3. 对比 Vector-only / Hybrid / Hybrid-rerank。
4. 输出 recall@3、MRR、失败样例、优化建议。
5. 记录 p95 latency、embedding/rerank 是否降级、cost 风险。

验收：
- 有一份联调报告，包含真实文档、真实 query、结果截图/数据。
- 能明确说：哪些问题命中好，哪些失败，下一步优化什么。

## 5. 今日不开工项

以下不是今天第一阶段目标，避免跑偏：

- GraphRAG / OWL / SWRL / Neo4j。
- 多 provider 智能路由。
- 完整权限 ACL 审计模型。
- 大规模性能压测。
- 完整 CI Eval 面板。
- Docx/OCR 表格高级恢复，如时间不够可放后续；今天 PDF/HTML/MD/TXT 优先。

## 6. 施工队第一阶段任务清单

施工队即将开始的第一个 Phase 是：

> Phase 0 + Phase 1：开工闸门与文档处理真实化。

具体顺序：
1. 确认 `/api/knowledge/*` 服务归属和启动路径。
2. 跑 `mvn -q -pl agentrt-rag test`，确认当前基线绿。
3. 设计并实现真实文件上传协议，推荐 multipart。
4. 改 PDF Reader 为真实 byte[] 输入并补真实 PDF 测试。
5. 新增 HTML/富文本 Reader。
6. 扩展上传结果状态回传。
7. 修复 embedding 为空时的 upsert NPE 风险。
8. 前端接入文件上传与状态展示。
9. 用浏览器上传 md/txt/pdf/html 各一份，验证列表和检索。

## 7. 关键 TODO 对应

| 阶段 | TODO |
|---|---|
| Phase 0 | `TODO-92ab112c`、`TODO-6cf3ca52` |
| Phase 1 | `TODO-1bf94430`、`TODO-771e813b`、`TODO-0aff22ca`、`TODO-67bef6ae`、`TODO-dec44bd1` |
| Phase 2 | `TODO-e91886b1`、`TODO-27113983`、`TODO-f3390623`、`TODO-35aaae5a` |
| Phase 3 | `TODO-89e72518`、`TODO-2ee00582`、`TODO-b68ab2c9`、`TODO-fff9a6d0`、`TODO-88d07572`、`TODO-4747792d` |
| Phase 4 | `TODO-c15b80f7`、`TODO-cc5959ea`、`TODO-7bbc0c4e` |

## 8. 开工前复述要求

施工队动代码前必须复述以下 6 条：

1. 今日 SSOT 是本文，不是旧 v1 mock 管理台文档。
2. 先确认 `/api/knowledge/*` 路由归属，再改前端。
3. 第一阶段先做真实文档处理：md/txt/pdf/html/富文本。
4. PDF 必须走真实二进制协议，不再用 String 绕行。
5. 后端只委托 RagService，不重写 RAG 引擎逻辑。
6. 验收必须浏览器端到端，不能只 curl/单测。

## 9. 管理者验收口径

今天完成后，应能向管理者汇报：

- RAG 架构底座正确且已跑通。
- 真实文档上传与解析已打通。
- 前端知识库页可完成上传、检索、删除、调参。
- Agent 对话能使用知识库召回。
- 已有第一批真实 query 验证结果。
- 遗留问题进入 Phase 4 评估与长期天花板路线。
