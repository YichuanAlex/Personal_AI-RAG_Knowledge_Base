# AgentRT 智能体任务调度 · 测试用例

> **版本**：2026-06-04  
> **设计**：[智能体任务调度.md](../设计方案/智能体任务调度.md)  
> **实施**：[2026-06-04-agent-job-scheduler.md](../superpowers/plans/2026-06-04-agent-job-scheduler.md)  
> **一键脚本**：[`scripts/run-agent-job-tests.sh`](./scripts/run-agent-job-tests.sh)

---

## 0. 验收门禁（必须全部满足）

| 层级 | 命令 | 通过标准 |
|------|------|----------|
| **L1 单元** | `./docs/testcase/scripts/run-agent-job-tests.sh --unit` | 表中 **JOB-UT-*** 对应用例 **100% PASS**，0 failures、0 errors |
| **L2 集成** | `./docs/testcase/scripts/run-agent-job-tests.sh --it` | **JOB-IT-015** PASS（NoOp 控制面）；原 JOB-IT-001~014 已移除，集群 PG 行为由 **L3/E2E** + `sync-agent-job-schema.sh` 对真实库验证 |
| **L3 集群冒烟** | `./docs/testcase/scripts/run-agent-job-tests.sh --live` | **JOB-E2E-*** 脚本断言全绿 |
| **L4 回归** | `agentrt-verify`（浏览器新建会话 + memory 工具） | **JOB-E2E-010** 手工勾选 |

**发布/合并前硬性要求：** L1 + L2 + L3 全绿；L4 在改动影响 Memory/主路径时必做。

---

## 1. 用例编号规则

| 前缀 | 含义 | 运行方式 |
|------|------|----------|
| `JOB-UT-nnn` | 单元测试，Mock Mapper/Handler | `mvn test` |
| `JOB-IT-nnn` | 集成测试（现仅 NoOp 控制面；PG 用例已移除） | `mvn test` |
| `JOB-E2E-nnn` | 端到端，双实例 / curl / 可选浏览器 | shell 脚本 + 手工 |

每个用例映射 **测试类#方法**（实现时名称须一致，便于 CI 对账）。

---

## 2. L1 单元测试（JOB-UT）

### 2.1 定义与解析

| ID | 测试类#方法 | 前置 | 步骤 | 预期 |
|----|-------------|------|------|------|
| JOB-UT-001 | `JobKeyTest#formatsCanonicalKey` | 无 | `JobKey.of("resource","workspace:mdt","opd-scan")` | `resource:workspace:mdt:opd-scan` |
| JOB-UT-002 | `JobDefYamlParserTest#parsesMinimalCronJob` | 样例 YAML 在 test/resources | parse | handler/trigger/cron 字段正确 |
| JOB-UT-003 | `JobDefYamlParserTest#rejectsMissingName` | 缺 name 的 YAML | parse | 抛 `JobDefParseException` |
| JOB-UT-004 | `JobDefYamlParserTest#unknownHandlerMarksDisabled` | handler=not.exists | parse + toRecord | `enabled=false` |
| JOB-UT-005 | `JobDefYamlParserTest#parsesMisfireAndBlock` | 含 misfire/block | parse | `EXECUTE_ONCE` / `COVER_EARLY` |
| JOB-UT-006 | `JobDefRepositoryTest#upsertInsertsThenUpdates` | Mock JobDefMapper | upsert 两次 | 第二次 update 被调用 |

### 2.2 Cron 与调度生成

| ID | 测试类#方法 | 前置 | 步骤 | 预期 |
|----|-------------|------|------|------|
| JOB-UT-010 | `CronNextFireCalculatorTest#nextAfterSpringCron` | expr=`0 0 8 * * ?` | next from T0 | 下一触发日为 8:00 |
| JOB-UT-011 | `CronNextFireCalculatorTest#fixedDelayAddsInterval` | fixedDelay 5m | next | T0+5m |
| JOB-UT-012 | `TodoGeneratorTest#serialSkipsWhenRunningExists` | def SERIAL；todo running | generate | 无新 insert |
| JOB-UT-013 | `TodoGeneratorTest#discardLaterSkipsWhenRunning` | DISCARD_LATER + running | generate | 无 insert |
| JOB-UT-014 | `TodoGeneratorTest#coverEarlyCancelsRunning` | COVER_EARLY + running | generate | 旧 todo killed/cancelled + 新 pending |
| JOB-UT-015 | `TodoGeneratorTest#misfireIgnoreAdvancesNextFireOnly` | IGNORE；next_fire 落后 2 周期 | generate | 仅 0 条补偿 todo；next_fire 跳到未来 |
| JOB-UT-016 | `TodoGeneratorTest#misfireExecuteOnceInsertsCompensate` | EXECUTE_ONCE；落后 1 周期 | generate | 1 条 pending，`trigger_mode=misfire_compensate` |
| JOB-UT-017 | `TodoGeneratorTest#uniqueJobKeyFireAtIgnoresDuplicate` | 已存在同 job_key+fire_at | generate | 捕获唯一约束，不抛出不中断调度线程 |

### 2.3 Leader 与 Scheduler

| ID | 测试类#方法 | 前置 | 步骤 | 预期 |
|----|-------------|------|------|------|
| JOB-UT-020 | `LeaderElectionTest#acquiresWhenLeaseExpired` | lease_until < now | tryAcquire | true；holder=本实例 |
| JOB-UT-021 | `LeaderElectionTest#failsWhenOtherHoldsValidLease` | 他人 holder + 未过期 | tryAcquire | false |
| JOB-UT-022 | `LeaderElectionTest#renewsWhenAlreadyHolder` | holder=self | renew | lease_until 延长 |
| JOB-UT-023 | `JobSchedulerTest#nonLeaderDoesNotCallGenerator` | leader=false mock | tick | generator 0 次 |
| JOB-UT-024 | `JobSchedulerTest#leaderCallsGeneratorOncePerTick` | leader=true | tick | generator 1 次 |

### 2.4 执行器、重试、告警

| ID | 测试类#方法 | 前置 | 步骤 | 预期 |
|----|-------------|------|------|------|
| JOB-UT-030 | `JobHandlerRegistryTest#resolvesMemoryHandlers` | 注册 Memory* | get("memory.daily") | 非空 |
| JOB-UT-031 | `MemoryDailyJobHandlerTest#delegatesToJobServiceRunDaily` | Mock JobService | execute | runDaily 调用 1 次 |
| JOB-UT-032 | `MemoryLongTermJobHandlerTest#delegatesToJobServiceRunLongTerm` | Mock | execute | runLongTerm 1 次 |
| JOB-UT-033 | `JobExecutorTest#completesSuccessTodo` | pending todo；Handler SUCCESS | runOnce | completed；duration_ms>0 |
| JOB-UT-034 | `JobExecutorTest#retriesOnFailureBeforeMax` | max_retries=2；Handler FAIL | runOnce | pending；attempt=2；fire_at 推迟 |
| JOB-UT-035 | `JobExecutorTest#finalFailInvokesAlarm` | max_retries=0；FAIL | runOnce | failed；alarmSink.onFinalFail 1 次 |
| JOB-UT-036 | `JobExecutorTest#reporterCalledOnTerminal` | Mock Reporter | completed | report 1 次，字段含 todoId |
| JOB-UT-037 | `RouteSelectorTest#anyAllowsAllOnlineInstances` | 3 ONLINE | canClaim | 均为 true |
| JOB-UT-038 | `RouteSelectorTest#hashWorkspaceOnlyOneSlot` | 2 ONLINE；hash 策略 | canClaim | 恰好 1 实例 true |
| JOB-UT-039 | `RouteSelectorTest#leastBusyPicksMinActiveJobs` | active_jobs 3,1,2 | select | 实例 B |

### 2.5 Watchdog、Monitor、Standalone、控制面

| ID | 测试类#方法 | 前置 | 步骤 | 预期 |
|----|-------------|------|------|------|
| JOB-UT-040 | `JobWatchdogTest#marksTimeoutAndKillsRegistry` | running 超时 | scan | timeout；registry.cancel 调用 |
| JOB-UT-041 | `JobWatchdogTest#slowTaskNotTriggeredUnderThreshold` | duration < 0.8*timeout | onComplete hook | 无 onSlowTask |
| JOB-UT-042 | `JobMonitorTest#backlogTriggersAlarm` | pending=60；阈值 50 | check | onQueueBacklog |
| JOB-UT-043 | `LoggingJobAlarmSinkTest#logsFinalFail` | event | onFinalFail | log 含 job_key |
| JOB-UT-044 | `NoOpJobControlPlaneTest#reporterDoesNotThrow` | NoOp | report | 无异常 |
| JOB-UT-045 | `StandaloneJobRunnerTest#runsBuiltinWithoutDb` | mode=standalone mock | tick | Handler 执行；无 Mapper 调用 |
| JOB-UT-046 | `BuiltinJobCatalogTest#registersMemoryDefsFromConfig` | memory.schedule enabled | registerAll | def 表 upsert memory.daily/longTerm |

### 2.6 资源扫描与 Tools（Phase 2–3）

| ID | 测试类#方法 | 前置 | 步骤 | 预期 |
|----|-------------|------|------|------|
| JOB-UT-050 | `JobDefScannerTest#upsertOnChecksumChange` | @TempDir jobs/ | 扫描两次，第二次改文件 | version+1 |
| JOB-UT-051 | `JobDefScannerTest#skipsUnchangedChecksum` | 同文件 | 扫描两次 | upsert 仅 1 次 |
| JOB-UT-052 | `PromptRunJobHandlerTest#rejectsUnknownAgent` | agent=missing | execute | FAIL；不创建 session |
| JOB-UT-053 | `PromptRunJobHandlerTest#usesSesJobPrefix` | agent=coordinator mock loop | execute | sessionId 匹配 `ses_job_` |
| JOB-UT-054 | `JobScheduleToolTest#writesDialogDef` | Mock repository | invoke tool | source=dialog；handler=prompt.run |
| JOB-UT-055 | `JobScheduleToolTest#deniesNonWhitelistedHandler` | handler=evil | invoke | 错误返回，无 upsert |
| JOB-UT-056 | `JobPauseToolTest#setsEnabledFalse` | 已有 def | pause | enabled=0 |

### 2.7 HTTP API（MockMvc）

| ID | 测试类#方法 | 前置 | 步骤 | 预期 |
|----|-------------|------|------|------|
| JOB-UT-060 | `JobControllerTest#listDefsReturns200` | Mock repo | GET /agentrt/job/defs | 200 + JSON 数组 |
| JOB-UT-061 | `JobControllerTest#triggerInsertsOnceTodo` | enabled def | POST trigger | 201；todo pending |
| JOB-UT-062 | `JobControllerTest#killRunningTodo` | running + registry | POST kill | killed/timeout |

---

## 3. L2 集成测试（JOB-IT）

> **2026-06-04**：已移除 Testcontainers 与 JOB-IT-001~014（Mapper/调度 PG 集成测）。集群路径请执行 `scripts/sync-agent-job-schema.sh` 后跑 **JOB-E2E-002~005** 等对真实 PostgreSQL 的用例。

| ID | 测试类#方法 | 前置 | 步骤 | 预期 |
|----|-------------|------|------|------|
| JOB-IT-015 | `JobControlPlaneIT#noHttpOnNoOpReporter` | NoOp Reporter | report() | 不抛错、不发起 HTTP |

**已移除（由 E2E/手工 PG 替代）：** JOB-IT-001~006、010~014（原 `*MapperIT`、`JobSchedulerExecutorIT`、`JobWatchdogIT`、`JobEndToEndIT`）。

---

## 4. L3 端到端冒烟（JOB-E2E，脚本断言）

> 脚本：`scripts/run-agent-job-tests.sh --live`  
> 前置：`deployment.mode=cluster`，`job.enabled=true`，PostgreSQL 已执行 `sync-agent-job-schema.sh`。

| ID | 场景 | 步骤摘要 | 预期 |
|----|------|----------|------|
| JOB-E2E-001 | 单实例启动 | restart agt2java；sleep 15；SQL 查 def | 存在 `builtin:global:memory.daily` |
| JOB-E2E-002 | todo 生命周期 | 等待 2×scheduleTick；查 todo | 出现 completed；job_log 有 memory.daily |
| JOB-E2E-003 | 双实例 leader 唯一 | 启 2 个 agt2java 不同 `instance-id`；30s | `job_leader` 仅 1 holder；同 fire_at todo 计数=1 |
| JOB-E2E-004 | leader 故障转移 | kill holder 进程；等 30s | 另一 instance_id 成为 holder |
| JOB-E2E-005 | 双实例执行不重复写 | memory.daily 跑一轮；对比 memory 写入计数 | 较单实例跑两轮的增长**不翻倍**（允许 0~1 条差） |
| JOB-E2E-006 | API trigger | `POST /agentrt/job/trigger` | 201；todo completed 或 running→completed |
| JOB-E2E-007 | API kill | 造长时间 running；`POST .../kill` | status=killed/timeout |
| JOB-E2E-008 | 资源 job | 放置 `jobs/e2e-smoke.job.yaml`；重启 | def 出现；一次 trigger 完成 |
| JOB-E2E-009 | standalone | `deployment.mode=standalone` 单实例；无 job 表写入 | jobLog 文件有新行；进程不报错 |
| JOB-E2E-010 | 主路径回归 | chatmsg 新建会话 `memory_write` + `memory_get` | 工具成功；与 JOB-E2E-002 不冲突 |

### 4.1 E2E SQL 片段（脚本内嵌）

```sql
-- JOB-E2E-003
SELECT COUNT(*) FROM agentrt_job_todo WHERE job_key LIKE '%memory.daily%' AND fire_at > :since;
SELECT holder_id FROM agentrt_job_leader WHERE lock_key='scheduler:global';

-- JOB-E2E-005（示例：对比 memory 行数增量，需按环境调整 directory）
SELECT COUNT(*) FROM agentrt_memory WHERE path LIKE 'session-summary/%' AND created_at > :since;
```

### 4.2 E2E curl 片段

```bash
BASE="${AGENTRT_BASE_URL:-http://127.0.0.1:5700/agentrt}"
curl -sf "$BASE/job/defs" | jq '.[0].jobKey'
curl -sf -X POST "$BASE/job/trigger" -H 'Content-Type: application/json' \
  -d '{"jobKey":"builtin:global:memory.daily"}'
```

---

## 5. 测试类与 Phase 映射（实施 checklist）

实现每 Phase 时**必须**新增对应测试类，合并前跑 L1 子集：

| Phase | 新增测试类（min） |
|-------|-------------------|
| 0 | `JobKeyTest`, `JobDefRepositoryTest` |
| 1 | `LeaderElectionTest`, `CronNextFireCalculatorTest`, `TodoGeneratorTest`, `JobSchedulerTest`, `JobExecutorTest`, `JobWatchdogTest`, `MemoryDailyJobHandlerTest`, `StandaloneJobRunnerTest` |
| 2 | `JobDefYamlParserTest`, `JobDefScannerTest`, `PromptRunJobHandlerTest` |
| 3 | `JobScheduleToolTest`, `JobControllerTest`, `RouteSelectorTest` |

---

## 6. CI / 本地命令

```bash
cd agt2java

# 全量门禁（推荐）
../docs/testcase/scripts/run-agent-job-tests.sh --all

# 分层
../docs/testcase/scripts/run-agent-job-tests.sh --unit
../docs/testcase/scripts/run-agent-job-tests.sh --it
../docs/testcase/scripts/run-agent-job-tests.sh --live
```

**Maven 显式列表（与脚本同步）：**

```bash
mvn test -Dtest=JobKeyTest,JobDefYamlParserTest,JobDefRepositoryTest,\
CronNextFireCalculatorTest,TodoGeneratorTest,LeaderElectionTest,JobSchedulerTest,\
JobHandlerRegistryTest,MemoryDailyJobHandlerTest,MemoryLongTermJobHandlerTest,\
JobExecutorTest,RouteSelectorTest,JobWatchdogTest,JobMonitorTest,LoggingJobAlarmSinkTest,\
NoOpJobControlPlaneTest,StandaloneJobRunnerTest,BuiltinJobCatalogTest,\
JobDefScannerTest,PromptRunJobHandlerTest,JobScheduleToolTest,JobControllerTest

mvn test -Dtest=JobControlPlaneIT
```

---

## 7. 失败处理与留证

| 情况 | 动作 |
|------|------|
| JOB-IT 失败 | 检查 `JobControlPlaneIT`；PG 相关问题改查 E2E 与 `sync-agent-job-schema.sh` |
| JOB-E2E-003/004 失败 | 查 `agentrt_job_leader`、`instance` 两表；附 `devctl.sh status` |
| JOB-E2E-010 失败 | 停止合并；按 `agentrt-bugfix` 排查主路径 |
| 验收完成 | 新建 `records/YYYYMMDD-agent-job-scheduler.md` 粘贴脚本输出 |

---

## 8. 用例总数

| 层级 | 数量 |
|------|------|
| JOB-UT | 46 |
| JOB-IT | 15 |
| JOB-E2E | 10 |
| **合计** | **71** |

验收签字条件：**71 条对应用例均有 PASS 记录**（E2E-010 允许手工勾选附截图路径）。
