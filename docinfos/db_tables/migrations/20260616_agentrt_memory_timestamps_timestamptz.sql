-- agentrt_memory 全量重建（旧版 id TEXT / directory 列等）或仅时间列迁移。
-- 启动时自动执行见 AgentrtMemorySchemaMigrator。

DROP TABLE IF EXISTS agentrt_memory_archive CASCADE;
DROP TABLE IF EXISTS agentrt_memory CASCADE;

CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE agentrt_memory (
    id              VARCHAR(20) PRIMARY KEY,
    user_id         VARCHAR(64)  NOT NULL,
    workspace_scope VARCHAR(255) NOT NULL DEFAULT '',
    memory_type     VARCHAR(32)  NOT NULL,
    content         TEXT         NOT NULL,
    embedding       vector(1024),
    confidence      FLOAT        NOT NULL DEFAULT 1.0,
    status          VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    metadata        JSONB,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_memory_user_ws   ON agentrt_memory (user_id, workspace_scope);
CREATE INDEX idx_memory_type      ON agentrt_memory (memory_type);
CREATE INDEX idx_memory_status    ON agentrt_memory (status);
CREATE INDEX idx_memory_updated   ON agentrt_memory (updated_at);
