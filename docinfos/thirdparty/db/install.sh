#!/usr/bin/env bash
# AgentRT PostgreSQL 建表 — 见 README.md

set -euo pipefail

DB_DIR="$(cd "$(dirname "$0")" && pwd)"

PGHOST="${PGHOST:-127.0.0.1}"
PGPORT="${PGPORT:-5432}"
PGUSER="${PGUSER:-postgres}"
PGDATABASE="${PGDATABASE:-postgres}"
AGENTRT_SCHEMA="${AGENTRT_SCHEMA:-public}"

export PGPASSWORD="${PGPASSWORD:-}"

if [[ "$AGENTRT_SCHEMA" != "public" ]]; then
  export PGOPTIONS="-c search_path=${AGENTRT_SCHEMA},public"
fi

psql_base() {
  psql -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" -v ON_ERROR_STOP=1 "$@"
}

echo "==> ${PGUSER}@${PGHOST}:${PGPORT}/${PGDATABASE} schema=${AGENTRT_SCHEMA}"

if [[ "$AGENTRT_SCHEMA" != "public" ]]; then
  psql_base -c "CREATE SCHEMA IF NOT EXISTS \"${AGENTRT_SCHEMA}\""
fi

psql_base -f "${DB_DIR}/schema.sql"
psql_base -c "\dt agentrt_*"

echo "OK"
