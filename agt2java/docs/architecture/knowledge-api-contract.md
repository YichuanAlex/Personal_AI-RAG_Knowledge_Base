# /api/knowledge 契约 — SSOT

> **修改本文件前必须先读 `backend/.../KnowledgeController.java` 和 `agt2java/.../RagAdminController.java`。**
> 任何前后端 endpoint 变动必须同时更新本文件。

## 模块地图

```
backend/src/main/java/com/winning/ihs/agentic/modules/knowledge/
  KnowledgeController.java           ← ★ 主 Controller，/api/knowledge，全端点
  KnowledgeManagementService.java    ← 业务逻辑层
  dto/                                ← 请求/响应 DTO

agt2java/src/main/java/com/winning/ihs/agentrt/base/action/
  RagAdminController.java            ← 【旧版/废弃】/api/rag，仅保留参考
                                       agentrt.rag.enabled=false 时不可用
                                       @Deprecated → 请使用 backend 的 KnowledgeController

agt2java/src/main/java/com/winning/ihs/agentrt/rag/
  api/                                ← agentrt-rag 模块的低层 API（RagService 接口等）
                                        被 backend KnowledgeManagementService 调用

frontend/src/
  api/knowledgeApi.ts                 ← ★ 前端 API 层，与 backend KnowledgeController 一一对应
  types/knowledge.ts                  ← ● 前后端共享的类型定义（SSOT for TS types）
  composables/useKnowledgeList.ts     ← 文档列表 composable
  composables/useKnowledgeHealth.ts   ← 健康检查 composable
  components/knowledge/               ← 知识库 UI 组件
```

## 端点契约表（SSOT）

| 方法 | 路径 | 后端入口 | 前端调用 | 说明 |
|------|------|---------|---------|------|
| POST | `/api/knowledge/summary` | `KnowledgeController.summary()` | `getKnowledgeSummary(dir)` | 统计摘要 |
| POST | `/api/knowledge/list` | `KnowledgeController.list()` | `listKnowledge(req)` | 文档列表（分页） |
| POST | `/api/knowledge/upload` | `KnowledgeController.upload()` | `uploadKnowledge(body)` | JSON 上传 |
| POST | `/api/knowledge/upload-file` | `KnowledgeController.uploadFile()` | `uploadKnowledgeFile(dir,file,...)` | FormData multipart |
| POST | `/api/knowledge/delete` | `KnowledgeController.delete()` | `deleteKnowledge(id,dir)` | 删除文档 |
| POST | `/api/knowledge/retrieve-test` | `KnowledgeController.retrieveTest()` | `retrieveTest(req)` | 检索测试 |
| POST | `/api/knowledge/health` | `KnowledgeController.health()` | `useKnowledgeHealth.fetchHealth()` | 健康检查 |
| POST | `/api/knowledge/config` | `KnowledgeController.getConfig()` | `getKnowledgeConfig()` | 读取配置 |
| POST | `/api/knowledge/config/save` | `KnowledgeController.saveConfig()` | `saveKnowledgeConfig(cfg)` | 保存配置 |
| POST | `/api/knowledge/config/ping` | `KnowledgeController.ping()` | `pingKnowledge(config?)` | 验活/测试连接 |

## 旧版端点（/api/rag）— 不应再使用

| 方法 | 路径 | 后端入口 | 状态 |
|------|------|---------|------|
| POST | `/api/rag/ingest` | `RagAdminController.ingest()` | @Deprecated |
| POST | `/api/rag/retrieve` | `RagAdminController.retrieve()` | @Deprecated |
| POST | `/api/rag/list-docs` | `RagAdminController.listDocs()` | @Deprecated |
| DELETE | `/api/rag/docs/{docId}` | `RagAdminController.deleteDoc()` | @Deprecated |
| GET | `/api/rag/health` | `RagAdminController.health()` | @Deprecated |

## 修改规则（铁律）

1. **新增/修改 endpoint → 先改本文件，再改代码。** 前端和后端以本文件为准对齐。
2. **永远不要改 RagAdminController。** 它只在 `agentrt.rag.enabled=true` 时作为旧版兼容存在。所有新功能走 `backend/KnowledgeController`。
3. **前端 `knowledgeApi.ts` 只能调 `/api/knowledge/*`。** 禁止写死 `/api/rag/*`。
4. **前后端类型命名对齐**：Java DTO → 前端 types/knowledge.ts，同名字段。
5. **Vite 代理**：`/api` → `http://localhost:5800`（`vite.config.ts`），无需特殊配置。
6. **响应格式**：`{ success: boolean, message: string, data: T }`（`ApiResponse<T>`），前端 `post()`/`get()` 自动解包 `data`。
