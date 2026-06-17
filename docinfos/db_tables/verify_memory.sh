#!/bin/bash
# 记忆系统运行时快速验证脚本
# 前提: 服务已启动, memory.enabled=true (application.yml)

BASE_URL="http://localhost:5700"
CONTENT_TYPE="Content-Type: application/json"

echo "=== 1. 写入记忆 ==="
curl -s -X POST "$BASE_URL/memory/write" \
  -H "$CONTENT_TYPE" \
  -d '{"directory":"memory","path":"MEMORY","content":"# 用户信息\n- 我喜欢用 Vim 编辑器\n- 我是 Go 后端开发者\n- 我偏好深色主题"}'
echo ""

echo "=== 2. 读取记忆 ==="
curl -s "$BASE_URL/memory/get?directory=memory&path=MEMORY"
echo ""

echo "=== 3. 搜索记忆(Vim关键词) ==="
curl -s -X POST "$BASE_URL/memory/search" \
  -H "$CONTENT_TYPE" \
  -d '{"query":"Vim","directory":"memory","maxResults":10,"minScore":0.3}'
echo ""

echo "=== 4. 追加记忆 ==="
curl -s -X POST "$BASE_URL/memory/append" \
  -H "$CONTENT_TYPE" \
  -d '{"directory":"memory","path":"MEMORY","content":"\n- 我讨厌写注释"}'
echo ""

echo "=== 5. 列出所有路径 ==="
curl -s "$BASE_URL/memory/list?directory=memory"
echo ""

echo "=== 6. 搜索记忆(偏好关键词) ==="
curl -s -X POST "$BASE_URL/memory/search" \
  -H "$CONTENT_TYPE" \
  -d '{"query":"偏好","directory":"memory","maxResults":5}'
echo ""

echo ""
echo "=== 验证完成 ==="
echo "接下来可以:"
echo "  - 在聊天界面发 '你还记得我的偏好吗？' → 观察LLM调用memory_search"
echo "  - 在聊天界面发 '记住我常用kubectl' → 观察LLM调用memory_write"
echo "  - 查看文件: .run/data/memory/memory/usr_default/MEMORY.md"
echo "  - 查看日志: grep 'SmartPreload' 或 'memory_write' 或 'memory_search'"