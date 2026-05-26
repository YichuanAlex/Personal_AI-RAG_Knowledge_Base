-- Todo 表增加 id 列 — 前端驱动待办执行架构改造
-- JPA ddl-auto: update 会自动加列，但存量数据需手动回填 id

-- 1. 增加 id 列（JPA 会自动执行，此处作为记录）
ALTER TABLE agentrt_todo ADD COLUMN IF NOT EXISTS id TEXT;

-- 2. 回填存量数据 id（使用 sessionId-position 组合作为临时 id）
UPDATE agentrt_todo SET id = session_id || '-' || position WHERE id IS NULL OR id = '';

-- 3. 增加 source 列（如果尚未存在）
ALTER TABLE agentrt_todo ADD COLUMN IF NOT EXISTS source TEXT;