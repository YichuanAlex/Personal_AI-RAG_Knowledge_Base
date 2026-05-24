# Batch 8 工具浏览器验收记录（2026-05-19）

> **对应用例**：Batch 快测 · 详见 [reports/tools-test-report.md](../reports/tools-test-report.md)

## 测试目标

- 单次 `batch` 调用，包含 **8 种不同工具**
- 在 `http://127.0.0.1:5010/` 内置浏览器可见
- 标记：`[BATCH8_TEST]`，完成回复 `BATCH8_DONE`

## 预设 8 工具（一次 batch）

| # | 工具 | 参数摘要 |
|---|------|----------|
| 1 | bash | `echo BATCH8_DEMO` |
| 2 | list | `agt2java/docs/testcase` |
| 3 | glob | `**/*.md` @ testcase |
| 4 | read | `reports/tools-test-report.md` |
| 5 | grep | `BatchTool` @ testcase |
| 6 | websearch | `AgentRT batch tool` |
| 7 | mcp_status | `{}` |
| 8 | write | `/tmp/batch8-demo-record.txt`（本 batch 唯一写操作） |

## 执行步骤与结果

| 步骤 | 时间 (约) | 结果 |
|------|-----------|------|
| 1. `./devctl.sh restart all` | 07:02 | ✅ 5700/3700/8091/5010 均运行中 |
| 2. 打开 `http://127.0.0.1:5010/` | 07:03 | ✅ MDT智能工作台加载正常 |
| 3. 输入并发送 `[BATCH8_TEST]` 指令 | 07:03 | ✅ 已发送（见截图 batch8-01） |
| 4. 等待推理完成 | ~2 min | ✅ 出现「批量调用 8 项 成功 8 / 失败 0」 |
| 5. 展开 batch 卡片 | 07:05 | ✅ 8 个子工具均可展开显示（见截图 batch8-02） |
| 6. 助手文本回复 | — | ✅ `BATCH8_DONE` |

## 浏览器实测子工具列表（与预设对照）

| # | UI 显示 | 对应工具 | 状态 |
|---|---------|----------|------|
| 1 | 终端 echo BATCH8_DEMO | bash | ✅ |
| 2 | 列表 …/agt2java/docs/testcase | list | ✅ |
| 3 | 文件搜索 pattern=**/*.md | glob | ✅ |
| 4 | 读取文件 tools-test-report.md | read | ✅ |
| 5 | 内容搜索 pattern=BatchTool | grep | ✅ |
| 6 | 网页搜索 AgentRT batch tool | websearch | ✅ |
| 7 | MCP Status connected mdt-clinical | mcp_status | ✅ |
| 8 | 写入 batch8-demo-record.txt /tmp/ | write | ✅ |

## 截图留证

仓库路径：`../screenshots/`（相对本 records 目录为 `testcase/screenshots/`）

| 文件 | 说明 |
|------|------|
| [batch8-01-before-send.png](../screenshots/batch8-01-before-send.png) | 发送前输入框含完整 8 工具指令 |
| [batch8-02-batch-expanded-8-tools.png](../screenshots/batch8-02-batch-expanded-8-tools.png) | 展开后 8 个子项 + `BATCH8_DONE` |

在 **5010 工作台当前对话** 中搜索 `[BATCH8_TEST]` 可复现同一条消息记录。

## Maven 回归（同日前置）

- `mvn -Dtest=BatchToolTest test`：19 项通过（含同路径写冲突拒绝用例）

## 验收结论

**通过**：一次 batch、8 种不同工具、全部成功；UI 批处理卡片可展开查看 8 个子工具；与当前 `BatchTool` 禁入名单 + 同路径写冲突策略一致（本批仅 1 个 write，路径 `/tmp/batch8-demo-record.txt`）。

## 工具标题 i18n 复测（2026-05-19 下午）

- 标记：`[BATCH8_I18N]`，回复 `BATCH8_I18N_DONE`
- 批量卡片：**批量调用 8 项 成功 8 / 失败 0**
- 子项标题：**网页搜索**、**MCP 状态**、**文件搜索**、**内容搜索**（无单独「搜索」）
- 截图：[batch8-i18n-labels-verify.png](../screenshots/batch8-i18n-labels-verify.png)
