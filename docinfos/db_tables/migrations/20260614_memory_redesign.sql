-- 记忆系统重构：重建 agentrt_memory 表
-- 旧数据不迁移（Spec 明确不考虑迁移）

-- 1. 删除旧表（含索引、约束）
DROP TABLE IF EXISTS agentrt_memory_archive CASCADE;
DROP TABLE IF EXISTS agentrt_memory CASCADE;

-- 2. 确保 pgvector + pg_trgm 扩展（pg_trgm 为 hybrid search 的 similarity() 函数所需）
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- 3. 创建新表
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

-- 4. 索引
CREATE INDEX idx_memory_user_ws   ON agentrt_memory (user_id, workspace_scope);
CREATE INDEX idx_memory_type      ON agentrt_memory (memory_type);
CREATE INDEX idx_memory_status    ON agentrt_memory (status);
CREATE INDEX idx_memory_updated   ON agentrt_memory (updated_at);

-- 向量索引（ivfflat，数据量大后可切换为 hnsw）
-- 注意：ivfflat 需要表中有数据后才能创建，这里先注释
-- CREATE INDEX idx_memory_embedding ON agentrt_memory USING ivfflat (embedding vector_cosine_ops) WITH (lists = 100);
