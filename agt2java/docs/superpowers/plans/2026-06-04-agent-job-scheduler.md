# AgentRT 智能体任务调度 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development（推荐）或 superpowers:executing-plans。步骤用 `- [ ]` 跟踪。

**Goal:** 在 agentrt 内实现可脱离 agentcc 运行的多实例任务调度（调度器 + 执行器 + DB 协调），支持 builtin / 资源包 `jobs/` / 对话 tools，并迁移现有 `memory.daily` / `memory.longTerm`。

**Architecture:** cluster 模式下 `JobScheduler`（leader 写 todo）+ `JobExecutor`（SKIP LOCKED 认领）+ `JobWatchdog`（超时 kill）共用 PostgreSQL 五表；standalone 降级为内存队列 + 文件 jobLog。控制面 `JobControlPlane` 默认 NoOp，不依赖 agentcc HTTP trigger。

**Tech Stack:** Java 17、Spring Boot 3.4、MyBatis 注解 Mapper、`DeploymentConfig.mode`、JUnit 5（集群 PG 路径由 E2E/真实库验证，无 Testcontainers）。

**设计 SSOT：** [`docs/设计方案/智能体任务调度.md`](../../设计方案/智能体任务调度.md)

**测试 SSOT：** [`docs/testcase/agent-job-scheduler-test.md`](../../testcase/agent-job-scheduler-test.md)（**57 条自动化**：46 UT + 1 IT + 10 E2E；原 14 条 PG IT 已移除）

**验收门禁（合并前必过）：**

```bash
cd agt2java
../docs/testcase/scripts/run-agent-job-tests.sh --all   # L1+L2+L3 自动化
# 另：JOB-E2E-003~005、007~010 按测试文档手工/双实例；JOB-E2E-010 走 agentrt-verify
```

**原则：** 每个 Task 先写失败测试（对应用例 ID）→ 实现 → 该 Task 对应用例 PASS 后再进入下一 Task。

---

## 0. 文件结构（实施前锁定）

### 0.1 新建

| 路径 | 职责 |
|------|------|
| `docs/db_tables/agentrt_job_def.yaml` | 表 SSOT |
| `docs/db_tables/agentrt_job_instance.yaml` | |
| `docs/db_tables/agentrt_job_leader.yaml` | |
| `docs/db_tables/agentrt_job_todo.yaml` | |
| `docs/db_tables/migrations/20260604_agent_job_scheduler.sql` | 建表 + job_log 扩列 |
| `base/model/JobDef.java` | def 实体 |
| `base/model/JobTodo.java` | |
| `base/model/JobInstance.java` | |
| `base/model/JobLeader.java` | |
| `base/mapper/JobDefMapper.java` | |
| `base/mapper/JobTodoMapper.java` | |
| `base/mapper/JobInstanceMapper.java` | |
| `base/mapper/JobLeaderMapper.java` | |
| `core/job/config/JobProperties.java` | `agentrt.job.*` |
| `core/job/config/JobConfiguration.java` | 条件 Bean、线程启动 |
| `core/job/def/JobKey.java` | `{source}:{scope}:{name}` |
| `core/job/def/JobDefRecord.java` | 领域对象 |
| `core/job/def/JobDefRepository.java` | |
| `core/job/def/BuiltinJobCatalog.java` | memory/bundle 内置 def |
| `core/job/def/JobDefYamlParser.java` | `*.job.yaml` |
| `core/job/def/JobDefScanner.java` | 资源扫描 upsert |
| `core/job/schedule/LeaderElection.java` | FOR UPDATE 租约 |
| `core/job/schedule/CronNextFireCalculator.java` | Spring CronExpression |
| `core/job/schedule/TodoGenerator.java` | misfire + block + insert todo |
| `core/job/schedule/JobScheduler.java` | scheduleTick |
| `core/job/instance/InstanceHeartbeat.java` | |
| `core/job/instance/InstanceRepository.java` | |
| `core/job/execute/JobHandler.java` | 处理器接口 |
| `core/job/execute/JobHandlerRegistry.java` | |
| `core/job/execute/ExecutionContext.java` | |
| `core/job/execute/RouteSelector.java` | any（一期） |
| `core/job/execute/RunningJobRegistry.java` | kill 用 |
| `core/job/execute/ExecutorThreadPool.java` | |
| `core/job/execute/JobExecutor.java` | claim + run |
| `core/job/execute/handler/MemoryDailyJobHandler.java` | 委托 JobService 逻辑 |
| `core/job/execute/handler/MemoryLongTermJobHandler.java` | |
| `core/job/watchdog/JobWatchdog.java` | running 超时 |
| `core/job/monitor/JobMonitor.java` | 计数/慢任务 |
| `core/job/alarm/JobAlarmEvent.java` | |
| `core/job/alarm/JobAlarmSink.java` | |
| `core/job/alarm/LoggingJobAlarmSink.java` | |
| `core/job/alarm/WebhookJobAlarmSink.java` | 可选 |
| `core/job/alarm/CompositeJobAlarmSink.java` | |
| `core/job/log/JobLogWriter.java` | 封装 JobLogMapper |
| `core/job/controlplane/JobDefinitionSync.java` | NoOp |
| `core/job/controlplane/JobExecutionReporter.java` | |
| `core/job/controlplane/JobExecutionReport.java` | |
| `core/job/controlplane/NoOpJobControlPlane.java` | |
| `core/job/standalone/StandaloneJobQueue.java` | standalone 内存队列 |
| `core/job/standalone/StandaloneJobRunner.java` | |
| `base/action/JobController.java` | `/agentrt/job/*` |
| `tools/job/JobScheduleTool.java` 等 | 对话 tools |
| `test/.../job/*Test.java` | 见各 Task |

### 0.2 修改

| 路径 | 变更 |
|------|------|
| `base/mapper/MapperHolder.java` | 注入四个新 Mapper |
| `base/model/JobLog.java` | +`todoId`, `jobKey` |
| `base/mapper/JobLogMapper.java` | INSERT/SELECT 含新列 |
| `base/service/JobService.java` | 抽出 `runDaily()`/`runLongTerm()`；`@Scheduled` Phase1 双写后 Phase1 末禁用 |
| `core/config/AgentRTProp.java` | +`JobProperties job` 或独立 `@ConfigurationProperties` |
| `src/main/resources/application.yml` | `agentrt.job` 默认块 |
| `core/resource/ResourceType.java` | +`JOB("jobs")` |
| `core/agtjob/JobRegistry.java` | `@Deprecated` 注释指向 `JobHandlerRegistry` |

### 0.3 本期不做

- agentcc HTTP `JobDefinitionSync` / `JobExecutionReporter` 真实实现（仅接口 + NoOp）
- `prompt.run` headless MainLoop（Phase 3 独立 Task）
- `shard_broadcast` / `event` trigger / GLUE_CODE
- chatmsg 改动

---

## Phase 0 — 表、模型、配置（预估 1–2 天）

### Task 1: DB SSOT + 迁移 SQL

**覆盖用例：** JOB-IT-003（表约束）、JOB-E2E-001/002（表存在）

**Files:**
- Create: `docs/db_tables/agentrt_job_def.yaml`
- Create: `docs/db_tables/agentrt_job_instance.yaml`
- Create: `docs/db_tables/agentrt_job_leader.yaml`
- Create: `docs/db_tables/agentrt_job_todo.yaml`
- Create: `docs/db_tables/migrations/20260604_agent_job_scheduler.sql`
- Modify: `docs/db_tables/agentrt_job_log.yaml`（+todo_id, job_key）

- [ ] **Step 1:** 按设计稿 §6 填写四表 YAML 列定义（含 misfire/block/owner/alarm 等）
- [ ] **Step 2:** 编写 SQL：`CREATE TABLE` 四表 + `UNIQUE(job_key, fire_at)` on todo + `job_log` ALTER
- [ ] **Step 3:** 本地 PG 执行迁移，确认与 cluster 环境 5434 脚本一致
- [ ] **Step 4:** `psql` 验证 `UNIQUE`：重复 insert 同 `(job_key,fire_at)` 失败（手工对应 JOB-IT-003）

```bash
psql -h 127.0.0.1 -p 5434 -U agserver -d agserver -f agt2java/docs/db_tables/migrations/20260604_agent_job_scheduler.sql
```

---

### Task 2: Model + Mapper

**覆盖用例：** JOB-IT-001~006

**Files:**
- Create: `base/model/JobDef.java`, `JobTodo.java`, `JobInstance.java`, `JobLeader.java`
- Create: `base/mapper/JobDefMapper.java`, `JobTodoMapper.java`, `JobInstanceMapper.java`, `JobLeaderMapper.java`
- Modify: `base/model/JobLog.java`, `base/mapper/JobLogMapper.java`
- Modify: `base/mapper/MapperHolder.java`
- Create: `src/test/java/.../job/it/AbstractJobPostgresIT.java`
- Test: `JobLeaderMapperIT`, `JobTodoMapperIT`, `JobDefMapperIT`, `JobInstanceMapperIT`, `JobLogMapperIT`

- [ ] **Step 1:** `AbstractJobPostgresIT` + Testcontainers PG；执行迁移 SQL
- [ ] **Step 2:** 实现 `JobLeaderMapperIT#forUpdateSerializesAcquire`（JOB-IT-001）— 先 RED
- [ ] **Step 3:** 实现 `JobTodoMapperIT#skipLockedClaimDistinctRows`（JOB-IT-002）、`#uniqueJobKeyFireAtRejectsDuplicate`（JOB-IT-003）
- [ ] **Step 4:** 实现 Mapper 最小方法集：

| Mapper | 方法 |
|--------|------|
| JobDefMapper | upsert, getByKey, listDue(nextFireBefore), updateNextFire |
| JobTodoMapper | insert, claimBatch(SKIP LOCKED), updateStatus, findRunningStale, countPending |
| JobLeaderMapper | tryAcquire, renew |
| JobInstanceMapper | upsertHeartbeat, listOnline, markOffline |
| JobLogMapper | insert（扩列） |

- [ ] **Step 5:** `JobDefMapperIT#upsertRoundTrip`（004）、`JobInstanceMapperIT#heartbeatUpsert`（005）、`JobLogMapperIT#insertWithTodoId`（006）
- [ ] **Step 6:** `mvn -Dtest=JobLeaderMapperIT,JobTodoMapperIT,JobDefMapperIT,JobInstanceMapperIT,JobLogMapperIT test`

---

### Task 3: JobProperties + 条件装配骨架

**Files:**
- Create: `core/job/config/JobProperties.java`
- Create: `core/job/config/JobConfiguration.java`
- Modify: `application.yml`

- [ ] **Step 1:** `JobProperties` 绑定设计稿 §12 配置项
- [ ] **Step 2:** `JobConfiguration`：

```java
@Bean @ConditionalOnExpression("'${agentrt.deployment.mode:cluster}'=='cluster' && ${agentrt.job.enabled:false}")
public JobScheduler jobScheduler(...) { ... }

@Bean
public JobAlarmSink jobAlarmSink(JobProperties p) {
  // Logging + optional Webhook
}
@Bean
public NoOpJobControlPlane noOpJobControlPlane() { ... }
```

- [ ] **Step 3:** 默认 `agentrt.job.enabled: false`，避免未完工时影响现网

---

### Task 4: 领域仓储 + NoOp 控制面

**覆盖用例：** JOB-UT-001、006、043、044

**Files:**
- Create: `JobKey.java`, `JobDefRecord.java`, `JobDefRepository.java`
- Create: `controlplane/*` 接口与 `NoOpJobControlPlane`
- Create: `alarm/JobAlarmSink.java`, `LoggingJobAlarmSink.java`
- Test: `JobKeyTest`, `JobDefRepositoryTest`, `LoggingJobAlarmSinkTest`, `NoOpJobControlPlaneTest`

- [ ] **Step 1:** `JobKeyTest#formatsCanonicalKey`（JOB-UT-001）RED → GREEN
- [ ] **Step 2:** `JobDefRepositoryTest#upsertInsertsThenUpdates`（JOB-UT-006）
- [ ] **Step 3:** `LoggingJobAlarmSinkTest`、`NoOpJobControlPlaneTest`（043、044）
- [ ] **Step 4:** `mvn -Dtest=JobKeyTest,JobDefRepositoryTest,LoggingJobAlarmSinkTest,NoOpJobControlPlaneTest test`

---

## Phase 1 — 调度执行闭环 + Memory 迁移（预估 4–6 天）

### Task 5: LeaderElection + TodoGenerator

**覆盖用例：** JOB-UT-010~017、020~022

**Files:**
- Create: `LeaderElection.java`, `CronNextFireCalculator.java`, `TodoGenerator.java`
- Test: `CronNextFireCalculatorTest`, `LeaderElectionTest`, `TodoGeneratorTest`

- [ ] **Step 1:** `CronNextFireCalculatorTest`（010、011）RED → GREEN
- [ ] **Step 2:** `LeaderElectionTest` 三例（020~022）；实现 FOR UPDATE 租约
- [ ] **Step 3:** `TodoGeneratorTest` 六例（012~017）：SERIAL/DISCARD/COVER/IGNORE/EXECUTE_ONCE/duplicate
- [ ] **Step 4:** `mvn -Dtest=CronNextFireCalculatorTest,LeaderElectionTest,TodoGeneratorTest test`

---

### Task 6: JobScheduler + InstanceHeartbeat

**覆盖用例：** JOB-UT-023、024；JOB-IT-005、010（部分）

**Files:**
- Create: `JobScheduler.java`, `InstanceHeartbeat.java`, `InstanceRepository.java`
- Test: `JobSchedulerTest`

- [ ] **Step 1:** `JobSchedulerTest#nonLeaderDoesNotCallGenerator`（023）、`#leaderCallsGeneratorOncePerTick`（024）RED
- [ ] **Step 2:** 实现 tick：heartbeat → leader? → generate → renew
- [ ] **Step 3:** `InstanceHeartbeat` 对接 `JobInstanceMapperIT` 已测方法
- [ ] **Step 4:** `mvn -Dtest=JobSchedulerTest test`

---

### Task 7: JobHandler 体系 + Memory Handlers

**覆盖用例：** JOB-UT-030~032、046；JOB-IT-014

**Files:**
- Create: `JobHandler.java`, `JobHandlerRegistry.java`, `ExecutionContext.java`
- Create: `MemoryDailyJobHandler.java`, `MemoryLongTermJobHandler.java`
- Create: `BuiltinJobCatalog.java`
- Modify: `JobService.java` — 提取 `public void runDaily()` / `runLongTerm()`
- Test: `JobHandlerRegistryTest`, `MemoryDailyJobHandlerTest`, `MemoryLongTermJobHandlerTest`, `BuiltinJobCatalogTest`

- [ ] **Step 1:** UT-030~032、046 全部 RED → 实现 Handler + Catalog
- [ ] **Step 2:** `JobEndToEndIT#memoryDailyDefRunsWithoutScheduledAnnotation`（IT-014）— 断言走 Handler 非 @Scheduled
- [ ] **Step 3:** **暂不删** `@Scheduled`（双写）；IT-014 可在双写期 `@Disabled` 并注明，关双写后启用
- [ ] **Step 4:** `mvn -Dtest=JobHandlerRegistryTest,MemoryDailyJobHandlerTest,MemoryLongTermJobHandlerTest,BuiltinJobCatalogTest test`

---

### Task 8: JobExecutor + 线程池 + 重试

**覆盖用例：** JOB-UT-033~037；JOB-IT-010~012

**Files:**
- Create: `ExecutorThreadPool.java`, `RunningJobRegistry.java`, `RouteSelector.java`, `JobExecutor.java`, `JobLogWriter.java`
- Create: `src/test/java/.../job/it/JobSchedulerExecutorIT.java`（FakeHandler / FakeFailOnce）
- Test: `JobExecutorTest`, `JobSchedulerExecutorIT`

- [ ] **Step 1:** `JobExecutorTest` 四例（033~036）RED → GREEN
- [ ] **Step 2:** `JobSchedulerExecutorIT`（010~012）：单 def + FakeHandler 端到端
- [ ] **Step 3:** `RouteSelector` 先 `any`；UT-037 可先 `@Disabled` 待 Task 16
- [ ] **Step 4:** `JobControlPlaneIT#noHttpOnNoOpReporter`（IT-015）
- [ ] **Step 5:** `mvn -Dtest=JobExecutorTest,JobSchedulerExecutorIT,JobControlPlaneIT test`

---

### Task 9: JobWatchdog + JobMonitor

**覆盖用例：** JOB-UT-040~042；JOB-IT-013

**Files:**
- Create: `JobWatchdog.java`, `JobMonitor.java`
- Test: `JobWatchdogTest`, `JobMonitorTest`, `JobWatchdogIT`

- [ ] **Step 1:** UT-040~042 RED → 实现 watchdog/monitor
- [ ] **Step 2:** `JobWatchdogIT#timesOutStaleRunning`（IT-013）
- [ ] **Step 3:** `mvn -Dtest=JobWatchdogTest,JobMonitorTest,JobWatchdogIT test`

---

### Task 10: 启用开关 + 双实例冒烟

**覆盖用例：** JOB-E2E-001~005；关闭双写后 IT-014 必须 PASS

**Files:**
- Modify: `application-local.yml` — `agentrt.job.enabled: true`
- Create: `docs/testcase/records/YYYYMMDD-agent-job-scheduler.md`

- [ ] **Step 1:** `./docs/testcase/scripts/run-agent-job-tests.sh --live`（001、002、006）
- [ ] **Step 2:** 双实例：**JOB-E2E-003** leader 唯一、todo 不重复；**004** leader 转移
- [ ] **Step 3:** **JOB-E2E-005** memory 写入不翻倍
- [ ] **Step 4:** 关闭 `@Scheduled`；`run-agent-job-tests.sh --all` 全绿
- [ ] **Step 5:** 记录粘贴到 `records/YYYYMMDD-agent-job-scheduler.md`

```bash
cd /Users/kami/workspace/ihs_agtjava && ./devctl.sh restart agt2java
cd agt2java && ../docs/testcase/scripts/run-agent-job-tests.sh --all
```

---

### Task 11: Standalone 降级

**覆盖用例：** JOB-UT-045；JOB-E2E-009

**Files:**
- Create: `StandaloneJobQueue.java`, `StandaloneJobRunner.java`
- Test: `StandaloneJobRunnerTest`

- [ ] **Step 1:** UT-045 RED → GREEN
- [ ] **Step 2:** 本地 `deployment.mode=standalone` 验证 **JOB-E2E-009**（文件 jobLog、无 PG 写入）
- [ ] **Step 3:** `mvn -Dtest=StandaloneJobRunnerTest test`

---

## Phase 2 — 资源包 jobs/ 扫描（预估 2–3 天）

### Task 12: JobDefYamlParser + Scanner

**覆盖用例：** JOB-UT-002~005、050、051；JOB-E2E-008

**Files:**
- Create: `JobDefYamlParser.java`, `JobDefScanner.java`
- Create: `src/test/resources/job/sample-cron.job.yaml`
- Test: `JobDefYamlParserTest`, `JobDefScannerTest`

- [ ] **Step 1:** UT-002~005 RED → 实现 Parser
- [ ] **Step 2:** UT-050、051 + 测试资源 YAML
- [ ] **Step 3:** Bundle 刷新后扫描 `jobs/`
- [ ] **Step 4:** **JOB-E2E-008** 放置 `e2e-smoke.job.yaml` 后 `--live` 或手工 SQL
- [ ] **Step 5:** `mvn -Dtest=JobDefYamlParserTest,JobDefScannerTest test`

---

### Task 13: prompt.run Headless（最小）

**覆盖用例：** JOB-UT-052、053

**Files:**
- Create: `PromptRunJobHandler.java`, `HeadlessPromptRunner.java`
- Test: `PromptRunJobHandlerTest`

- [ ] **Step 1:** UT-052、053 RED → GREEN（Mock MainLoop）
- [ ] **Step 2:** 集成测 `@Disabled("heavy")` 可选
- [ ] **Step 3:** `mvn -Dtest=PromptRunJobHandlerTest test`
- [ ] **Step 4:** 示例 `handler: prompt.run` job.yaml

**风险：** sessionId 前缀 `ses_job_`，禁止与用户会话混用。

---

## Phase 3 — 对话 Tools + 管理 API（预估 2–3 天）

### Task 14: job_* Tools

**覆盖用例：** JOB-UT-054~056

**Files:**
- Create: `tools/job/JobScheduleTool.java`, `JobListTool.java`, `JobPauseTool.java`, `JobResumeTool.java`, `JobCancelTool.java`
- Test: `JobScheduleToolTest`, `JobPauseToolTest`

- [ ] **Step 1:** UT-054~056 RED → GREEN
- [ ] **Step 2:** `mvn -Dtest=JobScheduleToolTest,JobPauseToolTest test`

---

### Task 15: JobController

**覆盖用例：** JOB-UT-060~062；JOB-E2E-006、007

**Files:**
- Create: `base/action/JobController.java`
- Test: `JobControllerTest`（`@WebMvcTest`）

- [ ] **Step 1:** UT-060~062 RED → MockMvc GREEN
- [ ] **Step 2:** `--live` 覆盖 E2E-006、007
- [ ] **Step 3:** `mvn -Dtest=JobControllerTest test`

---

### Task 16: 路由增强（hash_workspace / least_busy）

**覆盖用例：** JOB-UT-038、039

**Files:**
- Modify: `RouteSelector.java`, `InstanceRepository.java`
- Test: `RouteSelectorTest`（扩展）

- [ ] **Step 1:** UT-038、039 RED → GREEN
- [ ] **Step 2:** `mvn -Dtest=RouteSelectorTest test`；再跑 `--all` 确认无回归

---

## Phase 4 — agentcc 预留（后续，本 plan 仅搭接口）

### Task 17: Control Plane 扩展点

- [ ] `JobConfiguration` 增加 `@ConditionalOnProperty("agentrt.job.control-plane.enabled")` 占位 Bean
- [ ] 文档：`docs/设计方案/智能体任务调度.md` §8 链接到 `JobExecutionReport` DTO
- [ ] **不实现** HTTP 客户端

---

## 依赖顺序（甘特简图）

```
Task1 → Task2 → Task3 → Task4
              ↓
        Task5 → Task6
              ↓
        Task7 → Task8 → Task9 → Task10 → Task11
              ↓
        Task12 → Task13
              ↓
        Task14 → Task15 → Task16
```

**可并行：** Task5 与 Task7 在 Task4 完成后可并行（不同人）；Task12 与 Task10 之后并行。

---

## 提交建议（简体中文）

| 次序 | 说明 |
|------|------|
| 1 | `feat(job): 新增 agentrt_job 表与 Mapper` |
| 2 | `feat(job): JobProperties 与调度骨架` |
| 3 | `feat(job): Leader/TodoGenerator/Scheduler` |
| 4 | `feat(job): Executor 与 Memory Handler 迁移` |
| 5 | `feat(job): Watchdog/Monitor/Alarm` |
| 6 | `fix(job): 关闭 JobService @Scheduled 双写` |
| 7 | `feat(job): standalone 降级` |
| 8 | `feat(job): jobs 资源扫描与 prompt.run` |
| 9 | `feat(job): job_* tools 与 JobController` |

---

## 验收清单（必须通过全部测试）

### A. 自动化门禁（一票否决）

```bash
cd agt2java
../docs/testcase/scripts/run-agent-job-tests.sh --all
```

| 检查项 | 要求 |
|--------|------|
| L1 JOB-UT（46） | `--unit` exit 0 |
| L2 JOB-IT（15） | `--it` exit 0；**禁止** `JOB_IT_SKIP=1` 用于合并验收 |
| L3 JOB-E2E 脚本 | `--live` exit 0 |

### B. 手工 E2E（脚本无法覆盖）

| ID | 必须完成 |
|----|----------|
| JOB-E2E-003 | 双实例 leader 唯一 |
| JOB-E2E-004 | leader 故障转移 ≤30s |
| JOB-E2E-005 | memory 不双写 |
| JOB-E2E-007 | API kill 长任务 |
| JOB-E2E-008 | 资源 job.yaml 触发 |
| JOB-E2E-009 | standalone 文件日志 |
| JOB-E2E-010 | agentrt-verify：memory 工具 + 主路径 |

### C. 用例对账

在 `docs/testcase/records/YYYYMMDD-agent-job-scheduler.md` 填写 **71/71 PASS** 及 surefire/脚本证据。

**合并条件：** 对账表满表 PASS + `run-agent-job-tests.sh --all` 输出存档。

### D. 与设计稿 §15 映射

| 设计稿 | 用例 |
|--------|------|
| 脱离 agentcc | IT-015, E2E-001 |
| 双实例单 todo | IT-002, E2E-003 |
| leader 切换 | E2E-004 |
| memory 单次 | E2E-005, IT-014 |
| SERIAL | IT-011, UT-012 |
| 重试/告警 | UT-034~035, IT-012 |
| 超时 | UT-040, IT-013, E2E-007 |
| standalone | UT-045, E2E-009 |
| 主路径 | E2E-010 |

---

## 参考命令

详见 [`agent-job-scheduler-test.md`](../../testcase/agent-job-scheduler-test.md) §6。

```bash
cd agt2java
../docs/testcase/scripts/run-agent-job-tests.sh --all
mvn -q -DskipTests package
```

---

*Plan 版本：2026-06-04 v2 · 测试 SSOT：`docs/testcase/agent-job-scheduler-test.md`*
