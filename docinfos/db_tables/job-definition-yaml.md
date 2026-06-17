# 资源任务定义 `*.job.yaml` 配置说明

> **实现 SSOT：** `JobDefYamlParser`、`JobDefScanner`（`core/job/def/`）  
> **设计参考：** [智能体任务调度.md](../设计方案/智能体任务调度.md) §5（设计稿部分字段尚未解析，见 §7）  
> **落库表：** [agentrt_job_def.yaml](./agentrt_job_def.yaml)

---

## 1. 文件约定

| 项 | 说明 |
|------|------|
| 文件名 | `*.job.yaml`（如 `e2e-smoke.job.yaml`） |
| 放置位置 | 数字空间：`{system\|user 仓}/jobs/` 或 `{resourceRoot}/jobs/`；legacy bundle：`{bundlePath}/jobs/` |
| 扫描时机 | `job.enabled=true` 且 `deployment=cluster` 时，启动阶段 `JobDefScanner` 扫描并 upsert |
| 库表主键 | `job_key = resource:{scope}:{metadata.name}`，例：`resource:workspace:system:e2e-smoke` |
| 顶层 `apiVersion` / `kind` | **可选**，解析器不校验，仅作文档标识 |

---

## 2. 完整模板（当前实现均支持）

```yaml
apiVersion: agentrt.io/job/v1   # 可选
kind: JobDefinition             # 可选

metadata:
  name: my-job                  # 必填
  displayName: 显示名称          # 可选，缺省 = name
  display_name: 显示名称         # 可选，与 displayName 二选一
  description: 任务说明        # 可选

spec:
  handler: memory.daily         # 必填（须在 Handler 注册表中）
  enabled: true                 # 可选，默认 true；未知 handler 会强制 false

  params:                       # 可选，JSON 入库；见 §3.2
    agent: coordinator
    prompt: |
      任务提示词

  runMode: BEAN                 # 可选；缺省：memory.* → BEAN，其它 → GLUE_PROMPT

  trigger:                      # 建议必填
    type: cron                  # cron | fixed_delay | fixed_rate | once
    expression: "0 0 8 * * ?"   # type=cron 时
    timezone: Asia/Shanghai     # 或 timeZone
    interval: 60m               # type=fixed_delay / fixed_rate 时

  route:                        # 可选
    strategy: any               # any | hash_workspace | least_busy
    timeoutSeconds: 600         # 可选，默认 3600
    maxRetries: 1               # 可选，默认 0
    retryIntervalSeconds: 60    # 可选，默认 60

  misfireStrategy: IGNORE       # IGNORE | EXECUTE_ONCE，默认 IGNORE
  blockStrategy: SERIAL         # SERIAL | DISCARD_LATER | COVER_EARLY，默认 SERIAL
  owner: user@example.com       # 可选
  scope: workspace              # 可选；以 workspace 开头时由扫描器 scope 覆盖
```

---

## 3. 字段说明

### 3.1 `metadata`

| 字段 | 必填 | 说明 |
|------|------|------|
| `name` | 是 | 任务名，组成 `job_key` 第三段；缺失则解析失败 |
| `displayName` / `display_name` | 否 | 展示名 |
| `description` | 否 | 描述 |

### 3.2 `spec` 执行

| 字段 | 必填 | 说明 |
|------|------|------|
| `handler` | 是* | Handler 注册名（非 Java 全类名） |
| `enabled` | 否 | 默认 `true`；**handler 不存在时入库 `enabled=0`** |
| `params` | 否 | 任意 JSON 对象，序列化进 `params_json` |
| `runMode` | 否 | `BEAN` / `GLUE_PROMPT`；未写时按 handler 推断 |
| `owner` | 否 | 负责人，落库 `owner` |
| `scope` | 否 | 默认 `workspace`；若以 `workspace` 开头，**实际 scope 用扫描目录**（如 `workspace:system`） |

**已注册 handler：**

| handler | 用途 | `params` 要点 |
|---------|------|----------------|
| `memory.daily` | 日记忆整理 | 一般无需 params |
| `memory.longTerm` | 长期记忆整理 | 一般无需 params |
| `prompt.run` | 无 UI 建 `ses_job_*` session（Headless MainLoop 逐步补齐） | `agent`、`prompt`；`agent` 也可写入 `agent_code` |
| `noop` | 空跑成功 | 无 |

### 3.3 `spec.trigger`

| type | YAML 字段 | 入库 `trigger_expr` 示例 |
|------|-----------|---------------------------|
| `cron` | `expression` + 可选 `timezone` / `timeZone` | Spring **6 段**：`秒 分 时 日 月 周`（如 `0 5 18 * * ?` = 每天 **18:05:00**，不是 18:00:05） |
| `fixed_delay` | `interval` | `fixed_delay:60m` |
| `fixed_rate` | `interval` | `fixed_rate:60m` |
| `once` | — | `once` |
| 其它 | 可选 `expression` | 原样写入 |

**`interval` 格式：** 数字 + 单位 `s` / `m` / `h`，例如 `30s`、`5m`、`60m`、`2h`（无单位时按 **分钟**）。

### 3.4 `spec.route`

| 字段 | 默认 | 说明 |
|------|------|------|
| `strategy` | `any` | `any`：任意在线实例；`hash_workspace`：按 scope 哈希单槽；`least_busy`：最闲实例 |
| `timeoutSeconds` | 3600 | 执行超时（秒） |
| `maxRetries` | 0 | 最大重试次数 |
| `retryIntervalSeconds` | 60 | 重试间隔（秒） |

### 3.5 调度策略

| 字段 | 取值 | 默认 |
|------|------|------|
| `misfireStrategy` | `IGNORE`、`EXECUTE_ONCE`（大小写不敏感） | `IGNORE` |
| `blockStrategy` | `SERIAL`、`DISCARD_LATER`、`COVER_EARLY` | `SERIAL` |

---

## 4. 示例

### 4.1 E2E 冒烟（`e2e-smoke.job.yaml`）

```yaml
apiVersion: agentrt.io/job/v1
kind: JobDefinition

metadata:
  name: e2e-smoke
  displayName: E2E Smoke Job
  description: 资源包任务冒烟；每 60 分钟触发 memory.daily

spec:
  handler: memory.daily
  enabled: true
  trigger:
    type: fixed_delay
    interval: 60m
  route:
    strategy: any
    timeoutSeconds: 600
    maxRetries: 0
    retryIntervalSeconds: 60
  misfireStrategy: IGNORE
  blockStrategy: SERIAL
```

> **注意：** 勿将 `timeoutSec` / `maxRetries` 写在 `spec` 顶层（解析器不读），应使用 `spec.route.timeoutSeconds` 等。

### 4.2 Cron 样例

见 `src/test/resources/job/sample-cron.job.yaml`。

### 4.3 `prompt.run`

```yaml
metadata:
  name: nightly-summary
  displayName: 夜间巡检摘要

spec:
  handler: prompt.run
  params:
    agent: ask
    prompt: |
      汇总今日待办并输出 Markdown。
  trigger:
    type: cron
    expression: "0 0 22 * * ?"
    timezone: Asia/Shanghai
  route:
    strategy: hash_workspace
    timeoutSeconds: 1800
    maxRetries: 1
  blockStrategy: SERIAL
```

---

## 5. 扫描与启用

1. `JobDefScanner` 发现 `*.job.yaml` → `JobDefYamlParser` 解析  
2. `job_key = resource:{扫描 scope}:{metadata.name}`  
3. `JobHandlerRegistry.contains(handler)` 为真且 `enabled=true` → 入库 `enabled=1`，否则 `enabled=0`  
4. 文件 **checksum 未变** → 跳过 upsert  

手动触发：`POST /agentrt/job/trigger`，body `{"jobKey":"resource:workspace:system:e2e-smoke"}`。

---

## 6. 相关命令

```bash
# 将 agentrt_job_* 表同步到 PostgreSQL
bash docs/testcase/scripts/sync-agent-job-schema.sh

# 任务调度测试门禁
bash docs/testcase/scripts/run-agent-job-tests.sh --unit
```

---

## 7. 设计稿有、代码尚未解析

以下字段写在 YAML 中**目前不会进库**（见设计稿 §5.1）：

- `metadata.tags` / `metadata.labels`
- `spec.alarmChannels`
- `spec.childJobKeys`
- `spec` 顶层的 `timeoutSec`、`maxRetries`（请改用 `spec.route.*`）
- `status`
- `spec.route.strategy` 的 `shard_broadcast`、`pin_instance`
- `trigger` 多触发器数组

---

## 8. 调度时刻与时间列格式

| 项 | 说明 |
|------|------|
| 首次 `next_fire_at` | 由 `JobNextFireSupport.initialNextFire` 计算，**严格大于登记时刻**的下一触发点（cron 不会「建完立刻跑」） |
| dialog 更新 | 仅改 `params`/agent 且 trigger 未变、原 `next_fire_at` 仍在未来 → 保留原时刻 |
| 手动触发 | `POST /job/trigger` 仍立即插入 todo（`fire_at=now`） |
| 库表时间列 | `agentrt_job_*` 时间点均为 `CHAR(19)`：`yyyy-MM-dd HH:mm:ss`（Asia/Shanghai）；升级见 `migrations/20260605_job_timestamps_char19.sql` |
| `prompt.run` | headless 走 `PromptService.promptSyntheticUser` + MainLoop；数字空间 agent 执行/登记 scope 用 `options.workspace_root`（非对话 `agent_bundle`） |

---

*文档版本：2026-06-05 · 与 `JobDefYamlParser` / headless `prompt.run` 实现对齐*
