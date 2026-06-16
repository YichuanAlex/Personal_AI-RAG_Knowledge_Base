#!/usr/bin/env bash
# 将 agentrt_job_* 表结构同步到 PostgreSQL（与 20260604_agent_job_scheduler.sql 一致）
# 用法（lxl 默认，与 application-lxl.yml 一致）：
#   bash docs/testcase/scripts/sync-agent-job-schema.sh
# 或自定义：
#   PG_HOST=127.0.0.1 PG_PORT=5432 PG_USER=postgres PG_PASSWORD=xxx PG_DB=postgres \
#     bash docs/testcase/scripts/sync-agent-job-schema.sh

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
SQL="${ROOT}/docs/db_tables/migrations/20260604_agent_job_scheduler.sql"

PG_HOST="${PG_HOST:-172.20.20.33}"
PG_PORT="${PG_PORT:-5432}"
PG_USER="${PG_USER:-postgres}"
PG_PASSWORD="${PG_PASSWORD:-winning123}"
PG_DB="${PG_DB:-postgres}"

if [[ ! -f "$SQL" ]]; then
  echo "migration not found: $SQL" >&2
  exit 1
fi

if ! command -v psql >/dev/null 2>&1; then
  echo "psql not found; install PostgreSQL client" >&2
  exit 1
fi

export PGPASSWORD="$PG_PASSWORD"

echo "==> target: ${PG_USER}@${PG_HOST}:${PG_PORT}/${PG_DB}"

psql -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" -v ON_ERROR_STOP=1 <<'PREAMBLE'
-- agentrt_job_log 可能由 JPA 创建；迁移 ALTER 前确保表存在
CREATE TABLE IF NOT EXISTS agentrt_job_log (
    id          VARCHAR(32) PRIMARY KEY,
    service     VARCHAR(64)  NOT NULL,
    level       VARCHAR(16)  NOT NULL,
    message     TEXT         NOT NULL,
    extra       TEXT,
    created_at  CHAR(19)     NOT NULL
);
PREAMBLE

psql -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" -v ON_ERROR_STOP=1 -f "$SQL"

CHAR19_SQL="${ROOT}/docs/db_tables/migrations/20260605_job_timestamps_char19.sql"
NF_TYPE="$(psql -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" -tAc \
  "SELECT data_type FROM information_schema.columns WHERE table_schema='public' AND table_name='agentrt_job_def' AND column_name='next_fire_at' LIMIT 1" 2>/dev/null | tr -d '[:space:]')"
if [[ -f "$CHAR19_SQL" && "$NF_TYPE" == "bigint" ]]; then
  echo "==> upgrading job timestamp columns BIGINT -> CHAR(19)"
  psql -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" -v ON_ERROR_STOP=1 -f "$CHAR19_SQL"
elif [[ -n "$NF_TYPE" ]]; then
  echo "==> job_def.next_fire_at already ${NF_TYPE}, skip CHAR(19) migration"
fi

echo "==> tables:"
psql -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" -c "\dt agentrt_job*"

echo "==> agentrt_job_log columns (todo_id, job_key):"
psql -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" -c \
  "SELECT column_name, data_type FROM information_schema.columns WHERE table_name = 'agentrt_job_log' ORDER BY ordinal_position;"

echo "==> leader seed:"
psql -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" -c \
  "SELECT lock_key, holder_id, lease_until FROM agentrt_job_leader WHERE lock_key = 'scheduler:global';"

echo "OK: job schema synced"
