-- agentrt_memory.workspace_scope：用户 global / agent:{id} / avatar:{dir}
-- 历史行保持 ''（视为 global），不自动回填 agent/avatar。

ALTER TABLE agentrt_memory
    ADD COLUMN IF NOT EXISTS workspace_scope TEXT NOT NULL DEFAULT '';

ALTER TABLE agentrt_memory DROP CONSTRAINT IF EXISTS uq_memory_dir_user_path;
ALTER TABLE agentrt_memory DROP CONSTRAINT IF EXISTS agentrt_memory_dir_user_path_uk;
ALTER TABLE agentrt_memory DROP CONSTRAINT IF EXISTS agentrt_memory_directory_user_id_path_key;

ALTER TABLE agentrt_memory
    ADD CONSTRAINT uq_memory_dir_user_scope_path
        UNIQUE (directory, user_id, workspace_scope, path);

CREATE INDEX IF NOT EXISTS idx_memory_user_scope
    ON agentrt_memory (user_id, workspace_scope);
