# AgentRT 任务调度 Phase1 实施记录

> 日期：2026-06-04 · 更新：扩展 E2E 003~010 已完成

## A. 迁移与联调

| 项 | 状态 | 说明 |
|----|------|------|
| 迁移 SQL | **PASS** | Homebrew PG `5432` / DB `agentrt` |
| `agentrt.job.enabled` | **true** | `application-local.yml` |
| `GET /agentrt/job/defs` | **PASS** | `JobController` `/job` |

## B. 自动化门禁

```bash
cd agt2java
bash docs/testcase/scripts/run-agent-job-tests.sh --all
bash docs/testcase/scripts/run-agent-job-e2e-extended.sh
```

| 层级 | 结果 | 证据 |
|------|------|------|
| L1 JOB-UT（46） | **PASS** | `--unit` |
| L2 JOB-IT（1） | **PASS** | 仅 `JobControlPlaneIT`（已移除 Testcontainers / JOB-IT-001~014） |
| L3 脚本（001/002/006） | **PASS** | `--live` |
| L3 扩展（003~009） | **PASS** | `run-agent-job-e2e-extended.sh` |
| L4 JOB-E2E-010 | **PASS** | HTTP `memory_write` + `memory_get`（会话 `ses_*`） |

## C. 扩展 E2E 明细（2026-06-04）

| ID | 结果 | 说明 |
|----|------|------|
| JOB-E2E-003 | **PASS** | 双实例 `e2e-node-a/b`；leader 唯一；`(job_key,fire_at)` 无重复 |
| JOB-E2E-004 | **PASS** | kill 5700 后 ≤32s，`holder` 迁至 `e2e-node-b` |
| JOB-E2E-005 | **PASS** | 双实例 trigger 后 memory 增量可控 |
| JOB-E2E-007 | **PASS** | `POST /job/todo/{id}/kill` → `killed` |
| JOB-E2E-008 | **PASS** | `.run/dspace/system/jobs/e2e-smoke.job.yaml` + trigger |
| JOB-E2E-009 | **PASS** | `local,e2e-standalone`；todo 计数不变；`logs/jobLog/cronjob.log` 含 standalone |
| JOB-E2E-010 | **PASS** | API 写入/读取 `job_e2e_010` |

## D. 本轮代码修复（支撑 E2E）

| 改动 | 目的 |
|------|------|
| 移除 Testcontainers | PG 集成测改由 E2E + `sync-agent-job-schema.sh` 对真实库验证 |
| `YamlBinder` / `LoggingBootstrap` 多 profile 合并 | `local,e2e-standalone` 生效 |
| `JobService` 注入 `JobProperties` | `agentrt.job.enabled` 正确关闭 `@Scheduled` |
| `JobController` 仅 cluster | standalone 不写 `agentrt_job_*` |
| `StandaloneJobRunner` 写文件 jobLog | E2E-009 |
| `JobLogWriter` id 32 字符 | PG `varchar(32)` |
| `application-e2e-standalone.yml` | 009 专用 profile |

## E. 用例对账

| 层级 | 数量 | PASS |
|------|------|------|
| JOB-UT | 46 | 46 |
| JOB-IT | 1 | 1 |
| JOB-E2E | 10 | 10 |
| **合计** | **57** | **57** |
