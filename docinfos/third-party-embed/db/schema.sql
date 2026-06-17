-- AgentRT PostgreSQL 全量建表（第三方嵌入 / 新库）
-- 含：会话持久化 + 任务调度（agentrt.job.enabled）
-- 不含：agentrt_memory*（需 pgvector；默认 agentrt.memory.enabled=false，可 ddl-auto=update 或另行建表）
-- 用法：bash install.sh 或 psql -f schema.sql

\set ON_ERROR_STOP on

-- ── 用户 / 项目 ──

CREATE TABLE IF NOT EXISTS agentrt_user (
    id              TEXT PRIMARY KEY,
    username        TEXT NOT NULL UNIQUE,
    password        TEXT NOT NULL,
    display_name    TEXT,
    role            TEXT NOT NULL DEFAULT 'user',
    status          INTEGER NOT NULL,
    created_at      CHAR(19) NOT NULL,
    updated_at      CHAR(19) NOT NULL,
    pmis_id         TEXT,
    source          TEXT DEFAULT 'local',
    employee_code   TEXT,
    email           TEXT,
    phone           TEXT,
    dept_id         TEXT,
    dept_name       TEXT
);
CREATE INDEX IF NOT EXISTS idx_agentrt_user_pmis_id ON agentrt_user (pmis_id);
CREATE INDEX IF NOT EXISTS idx_agentrt_user_employee_code ON agentrt_user (employee_code);
CREATE INDEX IF NOT EXISTS idx_agentrt_user_source ON agentrt_user (source);

CREATE TABLE IF NOT EXISTS agentrt_project (
    id               TEXT PRIMARY KEY,
    worktree         TEXT NOT NULL,
    vcs              TEXT,
    name             TEXT,
    icon_url         TEXT,
    icon_color       TEXT,
    created_at       CHAR(19) NOT NULL,
    updated_at       CHAR(19) NOT NULL,
    time_initialized CHAR(19),
    sandboxes        TEXT NOT NULL DEFAULT '[]',
    commands         TEXT
);

CREATE TABLE IF NOT EXISTS agentrt_admin_grant (
    user_id     TEXT PRIMARY KEY,
    granted_by  TEXT,
    created_at  CHAR(19) NOT NULL,
    updated_at  CHAR(19) NOT NULL
);

CREATE TABLE IF NOT EXISTS agentrt_login_log (
    id          SERIAL PRIMARY KEY,
    user_id     TEXT NOT NULL,
    ip          TEXT,
    user_agent  TEXT,
    created_at  CHAR(19) NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_login_log_user ON agentrt_login_log (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_login_log_created_at ON agentrt_login_log (created_at);

-- ── 会话 / 消息 ──

CREATE TABLE IF NOT EXISTS agentrt_session (
    id          TEXT PRIMARY KEY,
    user_id     TEXT NOT NULL,
    project_id  TEXT NOT NULL,
    directory   TEXT NOT NULL,
    title       TEXT NOT NULL DEFAULT '',
    status      INTEGER NOT NULL,
    created_at  CHAR(19) NOT NULL,
    updated_at  CHAR(19) NOT NULL,
    data        TEXT
);
CREATE INDEX IF NOT EXISTS idx_agentrt_session_user ON agentrt_session (user_id, status, updated_at DESC);
CREATE INDEX IF NOT EXISTS idx_agentrt_session_project ON agentrt_session (project_id, directory);

CREATE TABLE IF NOT EXISTS agentrt_message (
    id          TEXT PRIMARY KEY,
    session_id  TEXT NOT NULL,
    created_at  CHAR(19) NOT NULL,
    updated_at  CHAR(19) NOT NULL,
    data        TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_agentrt_message_session_time_id ON agentrt_message (session_id, created_at, id);

CREATE TABLE IF NOT EXISTS agentrt_part (
    id          TEXT PRIMARY KEY,
    message_id  TEXT NOT NULL,
    session_id  TEXT NOT NULL,
    created_at  CHAR(19) NOT NULL,
    updated_at  CHAR(19) NOT NULL,
    data        TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_agentrt_part_message_id ON agentrt_part (message_id, id);
CREATE INDEX IF NOT EXISTS idx_agentrt_part_session ON agentrt_part (session_id);

CREATE TABLE IF NOT EXISTS agentrt_todo (
    session_id  TEXT NOT NULL,
    content     TEXT NOT NULL,
    status      TEXT NOT NULL,
    priority    TEXT NOT NULL,
    position    INTEGER NOT NULL,
    id          TEXT,
    source      TEXT,
    created_at  CHAR(19) NOT NULL,
    updated_at  CHAR(19) NOT NULL,
    PRIMARY KEY (session_id, position)
);
CREATE INDEX IF NOT EXISTS idx_agentrt_todo_session ON agentrt_todo (session_id);
CREATE INDEX IF NOT EXISTS idx_agentrt_todo_id ON agentrt_todo (id);

CREATE TABLE IF NOT EXISTS agentrt_interact (
    request_id   TEXT PRIMARY KEY,
    session_id   TEXT NOT NULL,
    type         TEXT NOT NULL,
    surface_id   TEXT,
    payload      TEXT NOT NULL DEFAULT '{}',
    tool_context TEXT,
    status       TEXT NOT NULL,
    reply_data   TEXT,
    created_at   CHAR(19) NOT NULL,
    timeout_at   CHAR(19),
    replied_at   CHAR(19)
);
CREATE INDEX IF NOT EXISTS idx_agentrt_interact_session ON agentrt_interact (session_id, status);

CREATE TABLE IF NOT EXISTS agentrt_compact (
    session_id          TEXT PRIMARY KEY,
    compact_data        TEXT NOT NULL,
    last_covered_msg_id TEXT,
    layer               INTEGER NOT NULL,
    token_count         INTEGER NOT NULL,
    compact_at          CHAR(19) NOT NULL,
    created_at          CHAR(19) NOT NULL,
    updated_at          CHAR(19) NOT NULL
);

CREATE TABLE IF NOT EXISTS agentrt_permission (
    project_id  TEXT PRIMARY KEY,
    created_at  CHAR(19) NOT NULL,
    updated_at  CHAR(19) NOT NULL,
    data        TEXT NOT NULL
);

-- ── 分享 ──

CREATE TABLE IF NOT EXISTS agentrt_share (
    id                  TEXT PRIMARY KEY,
    share_code          TEXT UNIQUE,
    secret              TEXT NOT NULL,
    session_id          TEXT NOT NULL,
    user_id             TEXT NOT NULL,
    message_id          TEXT,
    allow_continue_ask  BOOLEAN NOT NULL,
    created_at          TIMESTAMP(6) NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_agentrt_share_session ON agentrt_share (session_id);
CREATE INDEX IF NOT EXISTS idx_agentrt_share_user ON agentrt_share (user_id);

CREATE TABLE IF NOT EXISTS agentrt_share_saved (
    id          TEXT PRIMARY KEY,
    user_id     TEXT NOT NULL,
    share_id    TEXT NOT NULL,
    created_at  TIMESTAMP(6) NOT NULL,
    title       TEXT,
    UNIQUE (user_id, share_id)
);
CREATE INDEX IF NOT EXISTS idx_agentrt_share_saved_user ON agentrt_share_saved (user_id);

CREATE TABLE IF NOT EXISTS agentrt_audit_log (
    id               TEXT PRIMARY KEY,
    operation        TEXT NOT NULL,
    directory        TEXT,
    user_id          TEXT,
    path             TEXT,
    source           TEXT,
    confidence       DOUBLE PRECISION,
    content_snippet  TEXT,
    timestamp        CHAR(19) NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_audit_user_id ON agentrt_audit_log (user_id);
CREATE INDEX IF NOT EXISTS idx_audit_timestamp ON agentrt_audit_log (timestamp);

-- ── 同步 / 任务日志 / 任务调度 ──

CREATE TABLE IF NOT EXISTS agentrt_sync_log (
    id             SERIAL PRIMARY KEY,
    sync_type      TEXT NOT NULL,
    total_count    INTEGER,
    add_count      INTEGER,
    update_count   INTEGER,
    lock_count     INTEGER,
    error_message  TEXT,
    started_at     CHAR(19) NOT NULL,
    finished_at    CHAR(19)
);
CREATE INDEX IF NOT EXISTS idx_sync_log_type_started ON agentrt_sync_log (sync_type, started_at DESC);

CREATE TABLE IF NOT EXISTS agentrt_job_log (
    id          TEXT PRIMARY KEY,
    service     TEXT NOT NULL,
    level       TEXT NOT NULL,
    message     TEXT NOT NULL,
    extra       TEXT,
    todo_id     TEXT,
    job_key     TEXT,
    created_at  CHAR(19) NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_job_log_created_at ON agentrt_job_log (created_at);
CREATE INDEX IF NOT EXISTS idx_job_log_service_level ON agentrt_job_log (service, level);
CREATE INDEX IF NOT EXISTS idx_job_log_todo ON agentrt_job_log (todo_id, created_at);

CREATE TABLE IF NOT EXISTS agentrt_job_def (
    job_key              VARCHAR(128) PRIMARY KEY,
    source               VARCHAR(16)  NOT NULL,
    scope                VARCHAR(128) NOT NULL,
    name                 VARCHAR(64)  NOT NULL,
    display_name         VARCHAR(128),
    description          TEXT,
    executor_group       VARCHAR(64),
    agent_code           VARCHAR(64),
    handler              VARCHAR(64)  NOT NULL,
    run_mode             VARCHAR(16)  NOT NULL DEFAULT 'BEAN',
    params_json          TEXT,
    trigger_type         VARCHAR(16)  NOT NULL,
    trigger_expr         VARCHAR(128),
    trigger_tz           VARCHAR(64),
    event_trigger        TEXT,
    route_strategy       VARCHAR(32)  NOT NULL DEFAULT 'any',
    misfire_strategy     VARCHAR(16)  NOT NULL DEFAULT 'IGNORE',
    block_strategy       VARCHAR(16)  NOT NULL DEFAULT 'SERIAL',
    timeout_sec          INT          NOT NULL DEFAULT 600,
    max_retries          INT          NOT NULL DEFAULT 0,
    retry_interval_sec   INT          NOT NULL DEFAULT 60,
    owner                VARCHAR(128),
    alarm_channels_json  TEXT,
    child_job_keys       TEXT,
    enabled              SMALLINT     NOT NULL DEFAULT 1,
    next_fire_at         CHAR(19)     NOT NULL DEFAULT '1970-01-01 08:00:00',
    version              INT          NOT NULL DEFAULT 1,
    platform_task_id     VARCHAR(64),
    resource_path        TEXT,
    checksum             VARCHAR(64),
    created_at           CHAR(19)     NOT NULL,
    updated_at           CHAR(19)     NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_job_def_next_fire ON agentrt_job_def (enabled, next_fire_at);
CREATE INDEX IF NOT EXISTS idx_job_def_source_scope ON agentrt_job_def (source, scope);
CREATE INDEX IF NOT EXISTS idx_job_def_platform ON agentrt_job_def (platform_task_id);

CREATE TABLE IF NOT EXISTS agentrt_job_instance (
    instance_id          VARCHAR(128) PRIMARY KEY,
    host                 VARCHAR(128),
    port                 INT,
    version              VARCHAR(32),
    agent_codes_json     TEXT,
    handler_list_json    TEXT,
    active_jobs          INT          NOT NULL DEFAULT 0,
    active_sessions      INT          NOT NULL DEFAULT 0,
    load_pct             INT          NOT NULL DEFAULT 0,
    status               VARCHAR(16)  NOT NULL DEFAULT 'ONLINE',
    lease_until          CHAR(19)     NOT NULL DEFAULT '1970-01-01 08:00:00',
    updated_at           CHAR(19)     NOT NULL
);

CREATE TABLE IF NOT EXISTS agentrt_job_leader (
    lock_key             VARCHAR(64)  PRIMARY KEY,
    holder_id            VARCHAR(128),
    lease_until          CHAR(19)     NOT NULL DEFAULT '1970-01-01 08:00:00',
    updated_at           CHAR(19)     NOT NULL
);
INSERT INTO agentrt_job_leader (lock_key, holder_id, lease_until, updated_at)
VALUES ('scheduler:global', NULL, '1970-01-01 08:00:00', '1970-01-01 08:00:00')
ON CONFLICT (lock_key) DO NOTHING;

CREATE TABLE IF NOT EXISTS agentrt_job_todo (
    id                   VARCHAR(32)  PRIMARY KEY,
    job_key              VARCHAR(128) NOT NULL,
    fire_at              CHAR(19)     NOT NULL,
    status               VARCHAR(16)  NOT NULL,
    trigger_mode         VARCHAR(16)  NOT NULL DEFAULT 'cron',
    executor_id          VARCHAR(128),
    claimed_at           CHAR(19),
    started_at           CHAR(19),
    finished_at          CHAR(19),
    duration_ms          BIGINT,
    attempt              INT          NOT NULL DEFAULT 1,
    shard_index          INT          NOT NULL DEFAULT 0,
    shard_total          INT          NOT NULL DEFAULT 1,
    params_snapshot      TEXT,
    result_summary       TEXT,
    error_message        TEXT,
    token_json           TEXT,
    parent_todo_id       VARCHAR(32),
    created_at           CHAR(19)     NOT NULL,
    CONSTRAINT uq_job_todo_key_fire UNIQUE (job_key, fire_at)
);
CREATE INDEX IF NOT EXISTS idx_job_todo_claim ON agentrt_job_todo (status, fire_at);
CREATE INDEX IF NOT EXISTS idx_job_todo_job_key ON agentrt_job_todo (job_key, fire_at DESC);
CREATE INDEX IF NOT EXISTS idx_job_todo_executor ON agentrt_job_todo (executor_id, status);
