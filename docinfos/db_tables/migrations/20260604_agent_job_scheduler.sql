-- AgentRT 智能体任务调度表（cluster）
-- SSOT: docs/设计方案/智能体任务调度.md §6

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

ALTER TABLE agentrt_job_log ADD COLUMN IF NOT EXISTS todo_id VARCHAR(32);
ALTER TABLE agentrt_job_log ADD COLUMN IF NOT EXISTS job_key VARCHAR(128);

CREATE INDEX IF NOT EXISTS idx_job_log_todo ON agentrt_job_log (todo_id, created_at);
