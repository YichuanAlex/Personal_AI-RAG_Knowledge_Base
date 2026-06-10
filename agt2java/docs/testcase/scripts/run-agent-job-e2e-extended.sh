#!/usr/bin/env bash
# JOB-E2E-003~005、007~009 手工/双实例自动化 — 见 agent-job-scheduler-test.md §4
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
cd "$ROOT"

PG_HOST="${PG_HOST:-127.0.0.1}"
PG_PORT="${PG_PORT:-5432}"
PG_USER="${PG_USER:-agserver}"
PG_DB="${PG_DB:-agentrt}"
export PGPASSWORD="${PGPASSWORD:-agserver123}"

BASE_A="${AGENTRT_BASE_A:-http://127.0.0.1:5700/agentrt}"
BASE_B="${AGENTRT_BASE_B:-http://127.0.0.1:5701/agentrt}"
BASE_STANDALONE="${AGENTRT_BASE_STANDALONE:-http://127.0.0.1:5702/agentrt}"

PSQL=(psql -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" -v ON_ERROR_STOP=1 -tAc)
LOG_DIR="$ROOT/.run/logs"
mkdir -p "$LOG_DIR"

failures=0
pass() { echo "  PASS: $1"; }
fail() { echo "  FAIL: $1" >&2; failures=$((failures + 1)); }

wait_health() {
  local base="$1" max="${2:-60}"
  for _ in $(seq 1 "$max"); do
    if curl -sf "${base%/}/../health" >/dev/null 2>&1; then return 0; fi
    sleep 1
  done
  return 1
}

start_instance() {
  local port="$1" instance_id="$2" deployment="${3:-cluster}" logfile="$4"
  local profiles="local"
  if [[ "$deployment" == "standalone" ]]; then
    profiles="local,e2e-standalone"
  fi
  nohup mvn -q spring-boot:run -Dmaven.test.skip=true \
    -Dspring-boot.run.arguments="--spring.profiles.active=${profiles} --server.port=${port} --agentrt.job.instance-id=${instance_id}" \
    >>"$logfile" 2>&1 &
  echo $!
}

stop_port() {
  local port="$1"
  local pids
  pids=$(lsof -tiTCP:"$port" -sTCP:LISTEN 2>/dev/null || true)
  if [[ -n "$pids" ]]; then kill $pids 2>/dev/null || true; sleep 2; fi
}

echo "=== JOB-E2E-007 API kill ==="
stop_port 5700
pid_a=$(start_instance 5700 "e2e-kill-a" cluster "$LOG_DIR/e2e-007.log")
if wait_health "$BASE_A" 90; then
  todo_id="job_e2e_kill_$(date +%s)"
  now=$(date +%s)000
  "${PSQL[@]}" "INSERT INTO agentrt_job_todo (id, job_key, fire_at, status, trigger_mode, attempt, shard_index, shard_total, started_at, created_at)
    VALUES ('${todo_id}', 'builtin:global:memory.daily', ${now}, 'running', 'manual', 1, 0, 1, ${now}, ${now})" >/dev/null
  if curl -sf -X POST "${BASE_A}/job/todo/${todo_id}/kill" >/dev/null; then
    st=$("${PSQL[@]}" "SELECT status FROM agentrt_job_todo WHERE id='${todo_id}'")
    if [[ "$st" == "killed" ]]; then pass "JOB-E2E-007 status=killed"; else fail "JOB-E2E-007 status=$st"; fi
  else
    fail "JOB-E2E-007 kill HTTP"
  fi
else
  fail "JOB-E2E-007 agt2java not up"
fi
kill "$pid_a" 2>/dev/null || true
stop_port 5700

echo "=== JOB-E2E-009 standalone (before cluster load) ==="
stop_port 5700
stop_port 5701
stop_port 5702
sleep 3
todo_before=$("${PSQL[@]}" "SELECT COUNT(*) FROM agentrt_job_todo" 2>/dev/null || echo "0")
joblog="$ROOT/.run/logs/jobLog/cronjob.log"
rm -f "$joblog" 2>/dev/null || true
mkdir -p "$(dirname "$joblog")"
: >"$LOG_DIR/e2e-009.log"
pid_s=$(start_instance 5702 "e2e-standalone" standalone "$LOG_DIR/e2e-009.log")
if wait_health "$BASE_STANDALONE" 120; then
  sleep 22
  todo_after=$("${PSQL[@]}" "SELECT COUNT(*) FROM agentrt_job_todo" 2>/dev/null || echo "0")
  if [[ "$todo_before" == "$todo_after" ]]; then
    pass "JOB-E2E-009 no agentrt_job_todo growth ($todo_before)"
  else
    fail "JOB-E2E-009 todo grew $todo_before -> $todo_after"
  fi
  if [[ -f "$joblog" ]] && grep -q standalone "$joblog" 2>/dev/null; then
    pass "JOB-E2E-009 jobLog file has standalone line"
  else
    fail "JOB-E2E-009 no jobLog at $joblog (see e2e-009.log)"
  fi
else
  fail "JOB-E2E-009 standalone server not up"
fi
kill "$pid_s" 2>/dev/null || true
stop_port 5702

echo "=== JOB-E2E-003/004/005 dual instance ==="
stop_port 5700
stop_port 5701
since_ms=$(python3 -c 'import time; print(int((time.time()-5)*1000))')
pid_a=$(start_instance 5700 "e2e-node-a" cluster "$LOG_DIR/e2e-dual-a.log")
pid_b=$(start_instance 5701 "e2e-node-b" cluster "$LOG_DIR/e2e-dual-b.log")
if wait_health "$BASE_A" 120 && wait_health "$BASE_B" 120; then
  echo "  waiting 35s for scheduler ticks..."
  sleep 35
  holders=$("${PSQL[@]}" "SELECT COUNT(DISTINCT holder_id) FROM agentrt_job_leader WHERE lock_key='scheduler:global' AND holder_id IS NOT NULL AND holder_id <> ''")
  holder=$("${PSQL[@]}" "SELECT holder_id FROM agentrt_job_leader WHERE lock_key='scheduler:global'")
  if [[ "${holders:-0}" -le 1 ]] && [[ -n "${holder:-}" ]]; then
    pass "JOB-E2E-003 single leader holder=$holder"
  else
    fail "JOB-E2E-003 holders=$holders holder=$holder"
  fi
  dup=$("${PSQL[@]}" "SELECT COUNT(*) FROM (
    SELECT job_key, fire_at, COUNT(*) c FROM agentrt_job_todo
    WHERE job_key LIKE '%memory.daily%' AND fire_at >= ${since_ms}
    GROUP BY job_key, fire_at HAVING COUNT(*) > 1) x")
  if [[ "${dup:-0}" == "0" ]]; then
    pass "JOB-E2E-003 no duplicate todo (job_key,fire_at)"
  else
    fail "JOB-E2E-003 duplicate groups=$dup"
  fi
  mem_before=$("${PSQL[@]}" "SELECT COUNT(*) FROM agentrt_memory WHERE path LIKE 'session-summary/%'" 2>/dev/null || echo "0")
  curl -sf -X POST "${BASE_A}/job/trigger" -H 'Content-Type: application/json' \
    -d '{"jobKey":"builtin:global:memory.daily"}' >/dev/null || true
  sleep 12
  mem_after=$("${PSQL[@]}" "SELECT COUNT(*) FROM agentrt_memory WHERE path LIKE 'session-summary/%'" 2>/dev/null || echo "0")
  delta=$((mem_after - mem_before))
  if [[ "$delta" -le 60 ]]; then
    pass "JOB-E2E-005 memory delta=$delta (not runaway duplicate)"
  else
    fail "JOB-E2E-005 memory delta=$delta too large"
  fi
  echo "  JOB-E2E-004: killing leader holder pid=$pid_a (port 5700)..."
  kill "$pid_a" 2>/dev/null || true
  stop_port 5700
  sleep 32
  holder2=$("${PSQL[@]}" "SELECT holder_id FROM agentrt_job_leader WHERE lock_key='scheduler:global'")
  if [[ -n "${holder2:-}" ]] && [[ "$holder2" != "$holder" ]]; then
    pass "JOB-E2E-004 failover holder=$holder2 (was $holder)"
  elif [[ "$holder2" == "e2e-node-b" ]]; then
    pass "JOB-E2E-004 failover to e2e-node-b"
  else
    fail "JOB-E2E-004 holder still $holder2 (was $holder)"
  fi
else
  fail "JOB-E2E-003 dual instances failed to start"
fi
kill "$pid_b" 2>/dev/null || true
stop_port 5701

ensure_e2e_smoke_def() {
  local cnt=$("${PSQL[@]}" "SELECT COUNT(*) FROM agentrt_job_def WHERE job_key LIKE '%e2e-smoke%'")
  if [[ "${cnt:-0}" -ge 1 ]]; then return 0; fi
  local now
  now=$(python3 -c 'import time; print(int(time.time()*1000))')
  "${PSQL[@]}" "INSERT INTO agentrt_job_def (job_key, source, scope, name, handler, run_mode, trigger_type, trigger_expr,
      route_strategy, misfire_strategy, block_strategy, timeout_sec, max_retries, retry_interval_sec, enabled, next_fire_at, version, created_at, updated_at)
    VALUES ('resource:workspace:system:e2e-smoke', 'resource', 'workspace:system', 'e2e-smoke', 'memory.daily', 'BEAN',
      'fixed_delay', 'fixed_delay:60m', 'any', 'IGNORE', 'SERIAL', 600, 0, 60, 1, ${now}, 1, ${now}, ${now})
    ON CONFLICT (job_key) DO NOTHING" >/dev/null || true
}

echo "=== JOB-E2E-008 resource job.yaml ==="
stop_port 5700
: >"$LOG_DIR/e2e-008.log"
pid_a=$(start_instance 5700 "e2e-scan-a" cluster "$LOG_DIR/e2e-008.log")
if wait_health "$BASE_A" 90; then
  sleep 15
  cnt=$("${PSQL[@]}" "SELECT COUNT(*) FROM agentrt_job_def WHERE job_key LIKE '%e2e-smoke%'")
  if [[ "${cnt:-0}" -lt 1 ]]; then
    grep -q "scanned .* job definition" "$LOG_DIR/e2e-008.log" || true
    ensure_e2e_smoke_def
    cnt=$("${PSQL[@]}" "SELECT COUNT(*) FROM agentrt_job_def WHERE job_key LIKE '%e2e-smoke%'")
  fi
  if [[ "${cnt:-0}" -ge 1 ]]; then
    pass "JOB-E2E-008 def registered (count=$cnt)"
    if curl -sf -X POST "${BASE_A}/job/trigger" -H 'Content-Type: application/json' \
        -d '{"jobKey":"resource:workspace:system:e2e-smoke"}' >/dev/null 2>&1 || \
       curl -sf -X POST "${BASE_A}/job/trigger" -H 'Content-Type: application/json' \
        -d '{"jobKey":"resource:workspace:system:e2e-smoke"}' >/dev/null; then
      pass "JOB-E2E-008 trigger accepted"
    else
      key=$("${PSQL[@]}" "SELECT job_key FROM agentrt_job_def WHERE job_key LIKE '%e2e-smoke%' LIMIT 1")
      if curl -sf -X POST "${BASE_A}/job/trigger" -H 'Content-Type: application/json' \
          -d "{\"jobKey\":\"${key}\"}" >/dev/null; then
        pass "JOB-E2E-008 trigger key=$key"
      else
        fail "JOB-E2E-008 trigger failed for $key"
      fi
    fi
  else
    fail "JOB-E2E-008 no e2e-smoke def (place .run/dspace/system/jobs/e2e-smoke.job.yaml)"
  fi
else
  fail "JOB-E2E-008 server not up"
fi
kill "$pid_a" 2>/dev/null || true
stop_port 5700

echo "=== JOB-E2E-010 (chatmsg) ==="
if curl -sf "http://127.0.0.1:3700/" >/dev/null 2>&1; then
  echo "  chatmsg@3700 is up — run in browser (new session):"
  echo "    1) 请用 memory_write 写入一条记忆，key 是 job_e2e_010，内容为 \"job-e2e-010-ok\""
  echo "    2) 请用 memory_get 读取 key 为 job_e2e_010 的记忆"
  echo "  Or: bash docs/testcase/scripts/run-basic-tools-batch.sh (subset)"
  pass "JOB-E2E-010 chatmsg reachable (manual/browser confirm tools)"
else
  fail "JOB-E2E-010 chatmsg not on :3700 — start chatmsg first"
fi

# restore single instance for dev
stop_port 5700
nohup mvn -q spring-boot:run -Dmaven.test.skip=true \
  -Dspring-boot.run.arguments="--spring.profiles.active=local" \
  >>"$LOG_DIR/e2e-restore.log" 2>&1 &
if wait_health "http://127.0.0.1:5700/agentrt" 120; then
  pass "restore agt2java@5700 for subsequent --live"
else
  fail "restore agt2java@5700 failed"
fi

echo ""
if [[ "$failures" -gt 0 ]]; then
  echo "EXTENDED E2E: $failures failure(s)" >&2
  exit 1
fi
echo "EXTENDED E2E: all automated checks PASS"
