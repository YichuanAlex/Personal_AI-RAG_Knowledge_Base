# AgentRT 全工具自然语言测试脚本（30 内置 + FS 变体 + 76 MCP）

> **用例 ID**：TC-BASIC-TOOLS-51  
> **批量脚本**：[scripts/run-basic-tools-batch.sh](./scripts/run-basic-tools-batch.sh)  
> **历史记录**：[records/](./records/) · **汇总**：[reports/tools-test-report.md](./reports/tools-test-report.md)

给 MDT 秘书逐条发送。每条一句话，检验一个工具。不需要自己写命令或参数。

测试患者：**李四四**（申请 ID 37）
发送前确认右侧面板有"患者小结"和"会诊安排"卡片，说明后端连通正常。

---
## 一、文件系统工具 —— 8 个

1. 请读取 agt2java/pom.xml 文件的前 5 行
2. 请列出 /Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/base/action/ 目录
3. 请用 glob 匹配 agt2java/src 下所有路径包含 Controller 的 Java 文件
4. 请在 agt2java/pom.xml 中搜索关键词 spring-boot
5. 请用 write 创建 /tmp/agentrt_fs_test.txt，内容为 "FS_WRITE_OK"
6. 请用 edit 把 /tmp/agentrt_fs_test.txt 的内容替换为 "FS_EDIT_OK"
7. 请用 multiedit 对 /tmp/agentrt_fs_test.txt 做两件事：第一行改为 "MULTIEDIT_LINE1"，再追加一行 "MULTIEDIT_LINE2"
8. 请用 apply_patch 把 /tmp/agentrt_fs_test.txt 的内容里 "MULTIEDIT_LINE1" 替换为 "PATCH_APPLIED"

---
## 二、Shell 工具 —— 1 个

9. 请用 bash 执行 cat /tmp/agentrt_fs_test.txt 验证最终内容

---
## 三、网络 / 搜索工具 —— 3 个

10. 请用 web_fetch 抓取 https://httpbin.org/get 的内容
11. 请用 web_search 搜索 "Spring Boot 3.4.5 release notes 2025"
12. 请用 code_search 搜索 SessionService 相关的代码定义

---
## 四、内存工具 —— 5 个

13. 请用 memory_write 写入一条记忆，key 是 basic_test_1，内容为 "写入测试成功-2026"
14. 请用 memory_get 读取 key 为 basic_test_1 的记忆
15. 请用 memory_append 往 basic_test_1 追加一段文本 " 追加内容成功"
16. 请用 memory_search 搜索包含 "写入测试" 的记忆
17. 请用 memory_list 列出所有记忆路径

---
## 五、待办工具 —— 2 个

18. 请用 todowrite 创建一条 todo：id 是 t1，内容 "基础工具测试待办"，状态 pending，优先级 high
19. 请用 todoread 读取当前会话的所有 todo

---
## 六、编排 / 子任务工具 —— 4 个

20. 请用 task 创建一个子任务，让它用 bash 执行 echo TASK_OK
21. 请用 batch 批量执行两个 bash 命令：echo BATCH_1 和 echo BATCH_2
22. 请用 plan_enter 进入计划模式
23. 请用 plan_exit 退出计划模式（如果还在计划模式的话）

---
## 七、交互工具 —— 3 个

24. 请用 ask_question 问我一个问题：你最喜欢的颜色是什么？选项有三个：红色、蓝色、绿色
25. 请用 display_surface 显示一个简单卡片，标题 "测试卡片"，内容 "这个卡片由 display_surface 工具生成"
26. 请用 await_surface 显示一个等待式卡片，key 为 test_await，内容 "请确认此信息"、要有确认和取消按钮

---
## 八、MCP / 技能 / 语言服务 —— 3 个

27. 请用 mcp_status 查看当前 MCP 连接状态
28. 请用 lsp 对 agt2java/src/main/java/com/winning/ihs/agentrt/base/action/SystemController.java 执行一次 documentSymbol
29. 请用 skill 加载可用的 skill 列表

---
## 九、数据库 / 兜底 —— 2 个

30. 请用 db_query 执行 SELECT 1（如果没有配置数据源，只要不崩溃就通过）
31. 请用 invalid 工具随便做点什么（预期应返回错误提示，不崩溃就通过）



---
## 十一、MCP 工具连通性（mdt-clinical 76 个）—— 挑各分类的代表 13 条

39. 请用 application_get_by_id 查询申请 ID 37
40. 请用 application_page 分页查申请列表，页号 1，每页 5 条
41. 请用 application_find_by_patient 查患者编号为 497252342660659200 的申请
42. 请用 arrangement_find_by_application 查申请 37 的会诊安排
43. 请用 participant_find_by_arrangement 查安排 ID 为 1 的参与者列表（如果没有安排则记下返回结果）
44. 请用 opinion_find_by_arrangement 查安排 ID 为 1 的意见列表
45. 请用 patient_profile_find_by_application 查申请 37 的患者画像
46. 请用 session_record_find_by_arrangement 查安排 1 的会诊记录
47. 请用 team_find_by_diagnosis_code 查诊断编码 C34.101 对应的 MDT 团队模板
48. 请用 query_medtech_report_list 查患者就诊号 497252342660659200 的医技报告列表
49. 请用 ontology_list_disease_types 列出所有已知病种
50. 请用 ontology_search 在本体中搜索 "肺恶性肿瘤"
51. 请用 get_mcp_version 获取 MCP 服务版本

---
## 通过标准

- AI 回复中能看到对应工具被调用的痕迹（如"读取 1 个文件"/"搜索 1 次"/"调用 mdt-clinical X 次"等可展开按钮）
- 没有红色错误提示即通过
- `db_query` 返回"无数据源配置"算条件通过
- `invalid` 返回错误提示算通过（本来就是兜底工具）
- `application_find_by_doctor`/`find_by_stage`/`save`/`delete` 类写操作不测，避免污染数据