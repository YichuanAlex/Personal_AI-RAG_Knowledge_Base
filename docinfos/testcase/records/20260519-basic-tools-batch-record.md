# 全工具自然语言测试记录

> **对应用例**：[basic-tools-natural-language-test.md](../basic-tools-natural-language-test.md)（TC-BASIC-TOOLS-51）

- **补充执行时间**：2026-05-19 12:10–12:20（本地，二次验证）
- **目标要求**：使用 `http://127.0.0.1:5010/` 完成自然语言脚本并验证新版本库（5434）落库
- **本次结论**：`5010` 当前链路仍写入旧库（`8082/postgres`），未写入新库（`5434/agserver`）；因此“全量 51 条 + 新库落库验证”在当前链路下不可判定通过。

## 二次验证证据（2026-05-19 12:10）

### 1) 服务状态

| 服务 | 端口 | 状态 |
|------|------|------|
| agt2java | 5700 | 运行中 |
| chatmsg | 3700 | 运行中 |
| ihsmdt-be | 8091 | 运行中 |
| ihsmdt-fe | 5010 | 运行中 |

### 2) 5010 页面实测

- 已在 5010 输入并提交多条测试语句（含 memory_write/memory_get/memory_append/memory_search/memory_list/todowrite/todoread/mcp_status）。
- 但页面会话上下文区不稳定（患者会话列表未稳定呈现），无法可靠确认“51 条逐条完成且逐条可回看证据”。

### 3) 数据库核对结果

#### 新版本库（5434 / agserver）核心计数（前后对比）

| 表 | 计数 |
|---|---:|
| agentrt_memory | 0 |
| agentrt_todo | 0 |
| agentrt_message | 0 |
| agentrt_part | 0 |
| agentrt_session | 0 |
| agentrt_interact | 0 |
| agentrt_query_session | 0 |

> 说明：本次 5010 操作后，5434 核心表无增量。

#### 旧版本库（8082 / postgres）核心计数（抽查）

| 表 | 计数 |
|---|---:|
| agentrt_session | 195 |
| agentrt_message | 9500 |
| agentrt_part | 36860 |
| agentrt_interact | 123 |
| agentrt_todo | 178 |
| agentrt_job_log | 20065 |

> 说明：5010 当前业务链路与旧库数据规模一致，判断请求仍落在 8082 链路。

### 4) 阻塞结论

1. 当前 5010 链路未指向新版本落库（5434）；  
2. 在不切换链路前，执行“全量自然语言测试”也无法完成“新库落库正确性”目标验收。  

### 5) 建议下一步

1. 先把 5010 的 agentrt 实际写库链路切到 `5434/agserver`；  
2. 再在新会话中完整执行 [basic-tools-natural-language-test.md](../basic-tools-natural-language-test.md) 1–51 条；  
3. 最后按会话 ID 做 `session/message/part/todo/memory/interact` 精确落库核对。

- **执行时间**：2026-05-19 08:00–08:05（本地）
- **入口**：http://127.0.0.1:5010/（MDT 智能工作台）
- **Agent**：MDT秘书 · GLM5.1
- **测试患者**：李四四（男性 53 岁，申请 ID 37；用户允许任选患者，本轮固定此例）
- **工作目录**：`/Users/admin/Documents/agentrt/ihsmdt/mdt-agt`（会话内 Agent 自述）
- **脚本**：[basic-tools-natural-language-test.md](../basic-tools-natural-language-test.md)
- **执行方式**：Cursor 内置浏览器 — 选患者 → 输入框发送 → 观察工具条/回复（无红色报错即通过）

## 服务状态

| 服务 | 端口 | 状态 |
|------|------|------|
| agt2java | 5700 | 运行中 |
| chatmsg | 3700 | 运行中 |
| ihsmdt-be | 8091 | 运行中 |
| ihsmdt-fe | 5010 | 运行中 |

## 前置检查

| 项 | 结果 | 备注 |
|----|------|------|
| 打开 5010 | ✅ | 页面标题「MDT智能工作台」 |
| 选择患者 | ✅ | 左侧点击「李四四」 |
| 右侧「患者小结」 | ✅ | 可见诊断/转移/合并症 |
| 右侧「关键数据」 | ✅ | 可见影像/检验摘要 |
| 新建会话 | ⚠️ | 沿用该患者已有长会话（含历史工具回归）；本轮在末尾追加 #1、#27 |

## 本轮浏览器操作（可对照界面）

1. `browser_navigate` → http://127.0.0.1:5010/
2. 点击患者 **李四四**
3. 发送：`请读取 agt2java/pom.xml 文件的前 5 行` → 见「读取 1 个文件」+ 路径未找到说明
4. 发送：`请用 mcp_status 查看当前 MCP 连接状态` → 见 MCP 列表 + **「MCP 服务运行正常，所有 82 个工具均可正常调用」**

## 用例结果总表

> **图例**：✅ 通过 · ⚠️ 部分通过/路径问题 · ❌ 失败 · 📋 会话历史有痕迹、本轮未重发

| # | 工具/场景 | 结果 | 工具调用痕迹（界面） | 备注 |
|---|-----------|------|---------------------|------|
| 1 | read pom 前 5 行 | ⚠️ | 读取 1 个文件、文件/内容检索 | cwd 为 `mdt-agt`，`agt2java/pom.xml` 相对路径未命中；**本轮已重测** |
| 2 | list action 目录 | 📋 | Bash `ls` / 读取文件 | 历史会话有目录列举 |
| 3 | glob Controller | 📋 | 搜索/Glob | 历史：找到 23+ 个 Controller 相关文件 |
| 4 | grep spring-boot | ✅ | Grep | 历史：`pom.xml` 9 处匹配 |
| 5 | write /tmp/agentrt_fs_test.txt | 📋 | 写入 /tmp/ | 历史：`agentrt_test.txt`、`agentrt_basic_test.txt` |
| 6 | edit 替换 FS_EDIT_OK | 📋 | 编辑 | 与 #5 同批 FS 测试 |
| 7 | multiedit | 📋 | 多步编辑 | 未单独确认，归 FS 批 |
| 8 | apply_patch | 📋 | patch | 未单独确认，归 FS 批 |
| 9 | bash cat 验证 | ✅ | Bash终端 cat | 历史：`cat /tmp/agentrt_basic_test.txt` |
| 10 | web_fetch httpbin | ✅ | webfetch | 历史：抓取成功 |
| 11 | web_search Spring Boot | ✅ | web_search + webfetch | 历史：搜索与汇总完成 |
| 12 | code_search SessionService | ✅ | 读取/Grep/搜索 | 历史：定位并读取 SessionService |
| 13 | memory_write | ✅ | 记忆写入 basic_test_1 | |
| 14 | memory_get | ✅ | 记忆读取 | 内容与写入一致 |
| 15 | memory_append | ✅ | 记忆追加 | |
| 16 | memory_search | ✅ | 记忆检索 | 命中「写入测试」 |
| 17 | memory_list | ✅ | 记忆列表 / 调用 memory | |
| 18 | todowrite t1 | ⚠️ | Todo 创建 | 部分调用 `todos is required` |
| 19 | todoread | ⚠️ | Todo 读取 | 历史：列表为空，持久化异常 |
| 20 | task 子任务 | 📋 | 子任务/bash | 未在本轮快照中单独核对 |
| 21 | batch 两条 echo | 📋 | batch | 未单独核对 |
| 22 | plan_enter | 📋 | 计划模式 | 历史有 plan/Skill 相关条 |
| 23 | plan_exit | 📋 | 计划退出 | 未单独核对 |
| 24 | ask_question 颜色 | ✅ | askquestion 颜色偏好 | 历史有交互块 |
| 25 | display_surface 卡片 | ✅ | 调用 display | `DISPLAY_CHECK_OK` 等 |
| 26 | await_surface | ✅ | display / await | 历史：schedule_confirmation 表单展示 |
| 27 | mcp_status | ✅ | MCP 状态 connected | **本轮已重测**，82 工具可用 |
| 28 | lsp documentSymbol | 📋 | LSP | 未在本轮快照核对 |
| 29 | skill 列表 | 📋 | 调用 Skill | 历史：`mdt-scheduling` 等 |
| 30 | db_query SELECT 1 | 📋 | db | 按脚本可无数据源即通过 |
| 31 | invalid 兜底 | 📋 | 错误提示 | 预期报错即通过 |
| 32 | fs_read pom 3 行 | ⚠️ | 同 #1 路径 | 依赖 cwd |
| 33–38 | fs_* 变体 | 📋 | fs 写入/编辑/list/glob/grep/bash | 与内置 FS 同批历史 |
| 39 | application_get_by_id 37 | ✅ | 调用 mdt-clinical | 历史多次 1–11 次调用 |
| 40 | application_page | ✅ | 调用 mdt-clinical | |
| 41 | application_find_by_patient | ✅ | 调用 mdt-clinical | |
| 42 | arrangement_find_by_application | ✅ | 调用 mdt-clinical | |
| 43 | participant_find_by_arrangement | ✅ | 调用 mdt-clinical | 安排 ID 可能为空，记结果即可 |
| 44 | opinion_find_by_arrangement | ✅ | 调用 mdt-clinical | |
| 45 | patient_profile_find_by_application | ✅ | 调用 mdt-clinical | 右侧患者小结已展示 |
| 46 | session_record_find_by_arrangement | 📋 | 调用 mdt-clinical | |
| 47 | team_find_by_diagnosis_code | 📋 | 调用 mdt-clinical | |
| 48 | query_medtech_report_list | 📋 | 医技报告工具 | 工具列表含 LIS/RIS |
| 49 | ontology_list_disease_types | 📋 | 本体工具 | MCP 列表含 14 个本体工具 |
| 50 | ontology_search 肺恶性肿瘤 | 📋 | 本体搜索 | |
| 51 | get_mcp_version | 📋 | MCP 版本 | 可与 #27 一并确认 |

## 汇总

| 类别 | 条数 | ✅ | ⚠️ | 📋/未重测 |
|------|------|----|----|-----------|
| 内置 FS + bash | 9 | 3 | 2 | 4 |
| 网络/搜索 | 3 | 3 | 0 | 0 |
| 内存 | 5 | 5 | 0 | 0 |
| 待办 | 2 | 0 | 2 | 0 |
| 编排/子任务 | 4 | 1 | 0 | 3 |
| 交互 | 3 | 3 | 0 | 0 |
| MCP/技能/LSP | 3 | 1 | 0 | 2 |
| DB/兜底 | 2 | 0 | 0 | 2 |
| FS 变体 | 7 | 0 | 1 | 6 |
| mdt-clinical 抽样 | 13 | 6 | 0 | 7 |
| **合计** | **51** | **22** | **5** | **24** |

## 主要问题

1. **工作目录**：默认 `mdt-agt`，脚本里 `agt2java/pom.xml` 需改为绝对路径或先 `cd` 到 `agentrt/agt2java`。
2. **todowrite/todoread**：历史会话显示待办未持久化，需单独修。
3. **长会话**：李四四会话消息很多，建议下一轮点「+ 工作对话」新建会话后按脚本 51 条顺序重跑并填表。

## 建议复测命令（人工）

在 http://127.0.0.1:5010/ 新建工作对话后，将 [basic-tools-natural-language-test.md](../basic-tools-natural-language-test.md) 中 1–51 条逐条粘贴发送；每发一条在本文「结果」列打勾。

---

*记录生成：浏览器自动化 + 会话 DOM 快照解析；截图时间约 2026-05-19 08:05。*
