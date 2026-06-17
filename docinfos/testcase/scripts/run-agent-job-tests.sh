#!/usr/bin/env bash
# AgentRT 任务调度测试门禁 — 对应 docs/testcase/agent-job-scheduler-test.md
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
cd "$ROOT"

UNIT_TESTS="JobKeyTest,JobDefYamlParserTest,JobDefScannerTest,JobDefRepositoryTest,CronNextFireCalculatorTest,TodoGeneratorTest,LeaderElectionTest,JobSchedulerTest,JobExecutorTest,JobServiceScheduleSkipTest,JobRegistryTest,MemoryJobTest,PromptRunJobHandlerTest,JobScheduleToolTest,JobPauseToolTest,JobControllerTest,RouteSelectorTest,JobWatchdogTest,JobMonitorTest,LoggingJobAlarmSinkTest,NoOpJobControlPlaneTest,StandaloneJobRunnerTest,BuiltinJobCatalogTest,JobHandlerRegistryTest,MemoryDailyJobHandlerTest,MemoryLongTermJobHandlerTest"

IT_TESTS="JobControlPlaneIT"

AGENTRT_BASE_URL="${AGENTRT_BASE_URL:-http://127.0.0.1:5700/agentrt}"
PG_HOST="${PG_HOST:-127.0.0.1}"
PG_PORT="${PG_PORT:-5432}"
PG_USER="${PG_USER:-agserver}"
PG_DB="${PG_DB:-agentrt}"

run_unit() {
  echo "=== L1 UNIT (JOB-UT) ==="
  # 兼容尚未实现的类：忽略 No tests matching（开发中可改为严格失败）
  if mvn -q test -Dtest="$UNIT_TESTS" 2>&1; then
    echo "L1 UNIT: PASS"
  else
    echo "L1 UNIT: FAIL (see target/surefire-reports)" >&2
    return 1
  fi
}

run_it() {
  echo "=== L2 INTEGRATION (JOB-IT) — NoOp 控制面（无 Testcontainers）==="
  echo "NOTE: 原 JOB-IT-001~014（PG Mapper/调度）已移除；集群路径请用 --live + extended E2E 对真实库验证"
  if mvn -q test -Dtest="$IT_TESTS" 2>&1; then
    echo "L2 IT: PASS"
  else
    echo "L2 IT: FAIL" >&2
    return 1
  fi
}

run_live() {
  echo "=== L3 E2E (JOB-E2E) ==="
  local failures=0

  # JOB-E2E-001/002: health + defs
  if ! curl -sf "${AGENTRT_BASE_URL%/}/../health" >/dev/null 2>&1 && \
     ! curl -sf "http://127.0.0.1:5700/agentrt/health" >/dev/null 2>&1; then
    echo "WARN: health check failed — is agt2java up? (JOB-E2E-001)" >&2
    failures=$((failures + 1))
  else
    echo "JOB-E2E-001: health OK"
  fi

  sleep 5
  if curl -sf "${AGENTRT_BASE_URL}/job/defs" >/dev/null 2>&1; then
    echo "JOB-E2E-001: GET /job/defs OK"
  else
    echo "JOB-E2E-001: GET /job/defs FAIL (job module or enabled?)" >&2
    failures=$((failures + 1))
  fi

  # JOB-E2E-002: todo 表（需 psql）
  if command -v psql >/dev/null 2>&1; then
    local cnt
    cnt=$(psql -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" -tAc \
      "SELECT COUNT(*) FROM agentrt_job_def WHERE job_key LIKE '%memory.daily%'" 2>/dev/null || echo "0")
    cnt=$(echo "$cnt" | tr -d ' ')
    if [[ "${cnt:-0}" -ge 1 ]]; then
      echo "JOB-E2E-002: memory.daily def exists (count=$cnt)"
    else
      echo "JOB-E2E-002: no memory.daily def — migration or BuiltinJobCatalog?" >&2
      failures=$((failures + 1))
    fi
  else
    echo "JOB-E2E-002: SKIP psql not found"
  fi

  # JOB-E2E-006: trigger API
  if curl -sf -X POST "${AGENTRT_BASE_URL}/job/trigger" \
      -H 'Content-Type: application/json' \
      -d '{"jobKey":"builtin:global:memory.daily"}' >/dev/null 2>&1; then
    echo "JOB-E2E-006: POST /job/trigger OK"
  else
    echo "JOB-E2E-006: POST /job/trigger FAIL or not implemented" >&2
    failures=$((failures + 1))
  fi

  echo "NOTE: JOB-E2E-003/004/005/007/008/009/010 require dual-instance or manual steps — see agent-job-scheduler-test.md"

  if [[ "$failures" -gt 0 ]]; then
    echo "L3 E2E: $failures automated check(s) FAILED" >&2
    return 1
  fi
  echo "L3 E2E: automated checks PASS (manual cases remain)"
}

usage() {
  echo "Usage: $0 [--unit|--it|--live|--all]"
}

main() {
  local mode="${1:---all}"
  case "$mode" in
    --unit) run_unit ;;
    --it)   run_it ;;
    --live) run_live ;;
    --all)
      run_unit
      run_it
      bash "$(dirname "$0")/run-agent-job-e2e-extended.sh" || return 1
      run_live
      echo "=== ALL AUTOMATED GATES PASSED (L1+L2+L3+extended E2E) ==="
      ;;
    -h|--help) usage ;;
    *) usage; exit 1 ;;
  esac
}

main "$@"
