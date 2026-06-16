-- 清理 memory daily Job 重构前的遗留数据（directory = daily/YYYY-MM-DD）
-- 背景：旧 Job 将日期放在 directory；新 Job 统一为 directory=daily + source=PASSIVE
-- 执行前请确认连接的是目标库（本地/远程 postgres 等）

-- 1. 删除旧目录下的重复条目（与 daily 下同 path 的会话摘要重复）
DELETE FROM agentrt_memory
WHERE directory LIKE 'daily/%';

-- 2. 将仍留在 daily 下的 Job 占位摘要纠正为 PASSIVE（历史误标为 ACTIVE）
UPDATE agentrt_memory
SET source = 'PASSIVE',
    confidence = 0.7,
    updated_at = to_char(now() AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
WHERE directory = 'daily'
  AND path LIKE 'sessions/%/summary'
  AND (source IS NULL OR source = 'ACTIVE');
