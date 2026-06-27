---
name: job_create
description: "在当前智能体/分身自己 .agent/jobs/jobs.json 中追加定时任务。用 job_create 声明式追加（自动生成 id/时间戳），保留既有任务。只能创建自己的 job。"
metadata:
  category: resource-create
  priority: 5
  ui_hidden: true
---

# 创建定时任务（job_create）

## 何时使用

用户要求「加一个定时任务 / 配一个 cron / 每天几点跑 xxx / 加个调度」时使用。
只操作**当前智能体/分身自己** `.agent/jobs/` 下的资源，不能跨智能体/分身。

## 资源形态

`jobs/jobs.json` 是**聚合单文件**，结构 `{ "version": 1, "jobs": [ {...}, {...} ] }`。
`job_create` 往 `jobs` 数组追加一个 job 对象（自动生成 id/createdAt/updatedAt），保留既有任务。

## 工具

- `job_create` —— 声明式追加 cron job
- `agent_fs` —— 查看现有任务、reload

## 步骤

1. **追加任务**
   ```
   job_create(
     name     = "<任务名>",
     agentId  = "<执行该任务的智能体名>",   // 通常是自己
     cronExpr = "0 8 * * *",                // cron 表达式
     tz       = "Asia/Shanghai",            // 可选，默认 Asia/Shanghai
     message  = "<触发时发给智能体的消息>",
     description = "<描述>",                // 可选
     enabled  = true                        // 可选，默认 true
   )
   ```
   自动生成 uuid + 时间戳，追加到 jobs 数组，热加载。保留既有任务。

2. **查看现有任务**
   ```
   agent_fs(operation="read", path="jobs/jobs.json")
   ```

## 生成的 job 对象格式

```json
{
  "id": "<uuid>",
  "agentId": "<agentId>",
  "name": "<name>",
  "description": "<description>",
  "enabled": true,
  "createdAtMs": <毫秒时间戳>,
  "updatedAtMs": <毫秒时间戳>,
  "schedule": {
    "kind": "cron",
    "expr": "<cronExpr>",
    "tz": "<tz>"
  },
  "sessionTarget": "isolated",
  "wakeMode": "now",
  "payload": {
    "kind": "agentTurn",
    "message": "<message>"
  }
}
```

- `schedule.kind`：`cron`；`expr` 为 cron 表达式；`tz` 为时区
- `sessionTarget`：`isolated`（独立会话）
- `payload.kind`：`agentTurn`（触发一次智能体回合）

## 约束

- 只能写自己 `.agent/jobs/` 下；越界会被拒绝
- job_create 只追加不覆盖（保留既有任务）
- 内置管理智能体（build/plan/ask）无 .agent bundle，不能用本技能
- 创建智能体/分身本身不在此列——那是 BuildAgent 的 `agent_create`/`avatar_create`
