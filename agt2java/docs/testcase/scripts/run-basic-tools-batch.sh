#!/usr/bin/env bash
# 批量发送 basic-tools-natural-language-test.md 中的 prompt（51 条）
# 用例：../basic-tools-natural-language-test.md
# 用法: ./run-basic-tools-batch.sh <session_id> [delay_seconds]
set -euo pipefail
DIR='/Users/admin/Documents/agentrt/ihsmdt/mdt-agt'
ENC=$(python3 -c "import urllib.parse; print(urllib.parse.quote('$DIR'))")
BASE="http://127.0.0.1:5700"
SID="${1:-}"
DELAY="${2:-18}"

if [[ -z "$SID" ]]; then
  echo "用法: $0 <session_id> [delay_seconds]"
  exit 1
fi

PROMPTS=(
  '请读取 /Users/admin/Documents/agentrt/agentrt/agt2java/pom.xml 文件的前 5 行'
  '请列出 /Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/base/action/ 目录'
  '请用 glob 匹配 /Users/admin/Documents/agentrt/agentrt/agt2java/src 下所有路径包含 Controller 的 Java 文件'
  '请在 /Users/admin/Documents/agentrt/agentrt/agt2java/pom.xml 中搜索关键词 spring-boot'
  '请用 write 创建 /tmp/agentrt_fs_test.txt，内容为 "FS_WRITE_OK"'
  '请用 edit 把 /tmp/agentrt_fs_test.txt 的内容替换为 "FS_EDIT_OK"'
  '请用 multiedit 对 /tmp/agentrt_fs_test.txt 做两件事：第一行改为 "MULTIEDIT_LINE1"，再追加一行 "MULTIEDIT_LINE2"'
  '请用 apply_patch 把 /tmp/agentrt_fs_test.txt 的内容里 "MULTIEDIT_LINE1" 替换为 "PATCH_APPLIED"'
  '请用 bash 执行 cat /tmp/agentrt_fs_test.txt 验证最终内容'
  '请用 web_fetch 抓取 https://httpbin.org/get 的内容'
  '请用 web_search 搜索 "Spring Boot 3.4.5 release notes 2025"'
  '请用 code_search 搜索 SessionService 相关的代码定义'
  '请用 memory_write 写入一条记忆，key 是 basic_test_1，内容为 "写入测试成功-2026"'
  '请用 memory_get 读取 key 为 basic_test_1 的记忆'
  '请用 memory_append 往 basic_test_1 追加一段文本 " 追加内容成功"'
  '请用 memory_search 搜索包含 "写入测试" 的记忆'
  '请用 memory_list 列出所有记忆路径'
  '请用 todowrite 创建一条 todo：id 是 t1，内容 "基础工具测试待办"，状态 pending，优先级 high'
  '请用 todoread 读取当前会话的所有 todo'
  '请用 task 创建一个子任务，让它用 bash 执行 echo TASK_OK'
  '请用 batch 批量执行两个 bash 命令：echo BATCH_1 和 echo BATCH_2'
  '请用 plan_enter 进入计划模式'
  '请用 plan_exit 退出计划模式（如果还在计划模式的话）'
  '请用 ask_question 问我一个问题：你最喜欢的颜色是什么？选项有三个：红色、蓝色、绿色'
  '请用 display_surface 显示一个简单卡片，标题 "测试卡片"，内容 "这个卡片由 display_surface 工具生成"'
  '请用 await_surface 显示一个等待式卡片，key 为 test_await，内容 "请确认此信息"、要有确认和取消按钮'
  '请用 mcp_status 查看当前 MCP 连接状态'
  '请用 lsp 对 /Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/base/action/SystemController.java 执行一次 documentSymbol'
  '请用 skill 加载可用的 skill 列表'
  '请用 db_query 执行 SELECT 1（如果没有配置数据源，只要不崩溃就通过）'
  '请用 invalid 工具随便做点什么（预期应返回错误提示，不崩溃就通过）'
  '请用 application_get_by_id 查询申请 ID 37'
  '请用 application_page 分页查申请列表，页号 1，每页 5 条'
  '请用 application_find_by_patient 查患者编号为 497252342660659200 的申请'
  '请用 arrangement_find_by_application 查申请 37 的会诊安排'
  '请用 participant_find_by_arrangement 查安排 ID 为 1 的参与者列表（如果没有安排则记下返回结果）'
  '请用 opinion_find_by_arrangement 查安排 ID 为 1 的意见列表'
  '请用 patient_profile_find_by_application 查申请 37 的患者画像'
  '请用 session_record_find_by_arrangement 查安排 1 的会诊记录'
  '请用 team_find_by_diagnosis_code 查诊断编码 C34.101 对应的 MDT 团队模板'
  '请用 query_medtech_report_list 查患者就诊号 497252342660659200 的医技报告列表'
  '请用 ontology_list_disease_types 列出所有已知病种'
  '请用 ontology_search 在本体中搜索 "肺恶性肿瘤"'
  '请用 get_mcp_version 获取 MCP 服务版本'
)

LOG="/tmp/agentrt-basic-tools-batch-$(date +%Y%m%d-%H%M%S).log"
echo "session=$SID delay=${DELAY}s log=$LOG" | tee "$LOG"
for i in "${!PROMPTS[@]}"; do
  n=$((i + 1))
  text="${PROMPTS[$i]}"
  body=$(python3 -c "import json,sys; print(json.dumps({'parts':[{'type':'text','text':sys.argv[1]}],'agent':'coordinator','model':{'providerID':'wxp-dashscope','modelID':'glm-5.1'}}))" "$text")
  code=$(curl -sS -o /dev/null -w '%{http_code}' -X POST "${BASE}/session/${SID}/prompt_async?directory=${ENC}" \
    -H 'Content-Type: application/json' -d "$body")
  echo "[$(date +%H:%M:%S)] #${n} HTTP ${code} ${text:0:60}..." | tee -a "$LOG"
  sleep "$DELAY"
done
echo "DONE $(date)" | tee -a "$LOG"
