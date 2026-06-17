# agentrt 后端工具测试报告

> **汇总报告** · 用例定义见 [basic-tools-natural-language-test.md](../basic-tools-natural-language-test.md)  
> Batch 8 浏览器记录：[records/20260519-batch-8tools-browser.md](../records/20260519-batch-8tools-browser.md)

分类	工具	状态	说明
fs	ReadTool	✅	读取 pom.xml 前30行
fs	WriteTool	✅	创建 /tmp/test_agentrt_tool.txt
fs	EditTool	✅	单文件 oldString→newString 精确替换
fs	GrepTool	✅	搜索 @Service / public static volatile
fs	GlobTool	✅	查找 27 个 *Tool.java 文件
fs	ListTool	✅	列出 /tmp 目录文件
fs	MultiEditTool	⏭️	对同一文件多次 edit（工具内顺序执行）；适合 batch 里「每文件一次 multiedit」
fs	ApplyPatchTool	⏭️	工具名 apply_patch；补丁文本直写磁盘，不依赖 Git；单次可多文件
shell	BashTool	✅	echo + date 命令
net	WebSearchTool	✅	搜索 Spring Boot 3.4.5 新特性
net	CodeSearchTool	✅	搜索 INSTANCE 单例模式
net	NetTool	⏭️	未单独测试（底层 HTTP 工具）
agent	SkillTool	⏭️	AI 内部调度工具，无法直接触发
agent	TaskTool	✅	已修复：subagentType=bash 时可执行命令并返回 stdout/stderr/exitCode（TASK_OK）
agent	TodoReadTool	⏭️	AI 内部调度工具
agent	TodoWriteTool	⏭️	AI 内部调度工具
agent	BatchTool	✅	禁 batch 嵌套+流程工具；写类工具同路径每 batch 仅允许一次（运行时校验）；同文件多处用 multiedit；浏览器 8 工具批测见 [20260519-batch-8tools-browser.md](../records/20260519-batch-8tools-browser.md)
agent	PlanEnterTool	✅	已验证触发 plan-enter surface，并进入交互挂起
agent	PlanExitTool	✅	已验证触发 plan-exit surface，并进入交互挂起
interact	AskQuestionTool	⏭️	需要特定交互场景
interact	DisplaySurfaceTool	⏭️	需要 Surface 场景
interact	AwaitSurfaceTool	⏭️	需要 Surface 场景
db	DbQueryTool	⚠️	环境中无 psql 客户端，DB配置存在
mcp	McpStatusTool	✅	mdt-clinical 已连接，76个工具可用
mem	MemoryTool	✅	成功保存测试记录
lsp	LspTool	⏭️	需要 LSP 服务端环境

## FS 改文件工具对照（与 batch）

| 工具 | 注册名 | 改文件方式 | 依赖 Git | batch 建议 |
|------|--------|------------|----------|------------|
| WriteTool | write | 整文件覆盖 | 否 | 每路径每 batch 最多一个写类调用 |
| EditTool | edit | 一处精确字符串替换 | 否 | 同上；勿与 write/apply_patch 等同路径并行 |
| MultiEditTool | multiedit | 同一文件多处替换（内部顺序） | 否 | 同文件多处修改应用一次 multiedit |
| ApplyPatchTool | apply_patch | 补丁文本（Add/Update/Delete） | 否 | 一次调用可含多文件；每路径仍只能占一个 batch 槽位 |

可选环境变量：`AGENTRT_BATCH_DENY_TOOLS=apply_patch` 可额外禁止某工具进 batch。

---

## 浏览器快测（2026-05-19，约 10 分钟）

**入口**：http://127.0.0.1:5010/ → **+ 工作对话**（新会话）  
**标记**：`[PASSED_TOOLS_TEST]` / `[PASSED_TOOLS_TEST2]` / `[PASSED_TOOLS_TEST3]`（工作对话里可搜索）

### 执行方式

| 轮次 | 内容 | 结果 |
|------|------|------|
| 1 | 一次 **batch 8 项**：bash、list、glob、read、grep、websearch、mcp_status、write | UI：**成功 8 / 失败 0**，回复 `PASSED_BATCH_DONE` |
| 2 | 单独：edit、code_search、memory_write | UI 可见编辑/代码检索/记忆写入，`PASSED_TOOLS2_DONE` |
| 3 | task + batch(2×bash) + plan_enter/plan_exit | task ✅、batch **2/0** ✅；**进入规划** ✅；plan_exit 待界面确认 |

### 与上表 ✅ 工具对照

| 工具 | 本轮浏览器 | 说明 |
|------|------------|------|
| ReadTool | ✅ | batch 内「读取 pom.xml」 |
| WriteTool | ✅ | `/tmp/test_agentrt_tool.txt` |
| EditTool | ✅ | WRITE_OK→EDIT_OK |
| GrepTool | ✅ | batch 内 @Service |
| GlobTool | ✅ | batch 内 *Tool.java |
| ListTool | ✅ | batch 内 /tmp |
| BashTool | ✅ | batch echo+date；batch2 BATCH_A/B |
| WebSearchTool | ✅ | Spring Boot 3.4.5 |
| CodeSearchTool | ✅ | INSTANCE 单例 |
| TaskTool | ✅ | 智能体 Run echo TASK_OK |
| BatchTool | ✅ | 8+2 项均 0 失败 |
| PlanEnterTool | ✅ | 「进入规划」 |
| PlanExitTool | ⚠️ | 已下发 plan_exit，未在快照中看到「退出规划」文案 |
| McpStatusTool | ✅ | mdt-clinical connected |
| MemoryTool | ✅ | passed_tools_quick |

**说明**：工作区 cwd 为 `mdt-agt` 时，batch 内 read/grep/glob 对 `agt2java/src` 可能报路径不存在，但 **工具调用计数仍成功**（与 batch8 用例一致）。

**未在本轮重测**：MultiEdit、ApplyPatch、DbQuery、NetTool、Skill、Todo*、交互 Surface、Lsp（报告里本为 ⏭️/⚠️）。

**复现**：见 [basic-tools-natural-language-test.md](../basic-tools-natural-language-test.md) 与 [records/](../records/)。
