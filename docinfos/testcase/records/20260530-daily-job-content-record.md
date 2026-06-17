# DailyJob 会话日志摘要改造 — 验收记录

**日期**：2026-05-30  
**依据**：`docs/系统架构/DailyJob-content改造计划.md`、`记忆系统.html`

## 自动

- `mvn -Dtest=DailySessionLogBuilderTest test` — 单元测试

## 手工（agentrt-verify）

1. `./devctl.sh restart agt2java`
2. 新建会话，发送 2–3 轮用户消息
3. 等待 daily Job（或临时将 `memory.schedule.daily.intervalMinutes` 调小）
4. PostgreSQL 检查：

```sql
SELECT directory, path, source, confidence, left(content, 120), description, content_hash
FROM agentrt_memory
WHERE directory = 'daily'
ORDER BY updated_at DESC
LIMIT 5;
```

**预期**：

- `content` 含 `[会话日志]`、title、用户要点；不含 `archived at {13位epoch}`
- `description` 非空，≤150 字
- `source=PASSIVE`，`confidence=0.7`（或衰减后略低）
- 无新消息时连续两轮 Job：`content_hash` 不变可跳过（JobLog 含 `skippedUnchanged`）
