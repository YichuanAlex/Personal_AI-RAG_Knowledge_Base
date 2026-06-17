-- Job 调度表时间列：BIGINT 毫秒 → CHAR(19) yyyy-MM-dd HH:mm:ss (Asia/Shanghai)
-- Java: Char19TimestampTypeHandler + AgentRtTime

ALTER TABLE agentrt_job_def
    ALTER COLUMN next_fire_at TYPE CHAR(19) USING (
        CASE WHEN next_fire_at IS NULL OR next_fire_at <= 0 THEN '1970-01-01 08:00:00'
             ELSE to_char(to_timestamp(next_fire_at / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END),
    ALTER COLUMN created_at TYPE CHAR(19) USING (
        CASE WHEN created_at IS NULL OR created_at <= 0 THEN '1970-01-01 08:00:00'
             ELSE to_char(to_timestamp(created_at / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END),
    ALTER COLUMN updated_at TYPE CHAR(19) USING (
        CASE WHEN updated_at IS NULL OR updated_at <= 0 THEN '1970-01-01 08:00:00'
             ELSE to_char(to_timestamp(updated_at / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END);

ALTER TABLE agentrt_job_todo
    ALTER COLUMN fire_at TYPE CHAR(19) USING (
        CASE WHEN fire_at IS NULL OR fire_at <= 0 THEN '1970-01-01 08:00:00'
             ELSE to_char(to_timestamp(fire_at / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END),
    ALTER COLUMN claimed_at TYPE CHAR(19) USING (
        CASE WHEN claimed_at IS NULL OR claimed_at <= 0 THEN NULL
             ELSE to_char(to_timestamp(claimed_at / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END),
    ALTER COLUMN started_at TYPE CHAR(19) USING (
        CASE WHEN started_at IS NULL OR started_at <= 0 THEN NULL
             ELSE to_char(to_timestamp(started_at / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END),
    ALTER COLUMN finished_at TYPE CHAR(19) USING (
        CASE WHEN finished_at IS NULL OR finished_at <= 0 THEN NULL
             ELSE to_char(to_timestamp(finished_at / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END),
    ALTER COLUMN created_at TYPE CHAR(19) USING (
        CASE WHEN created_at IS NULL OR created_at <= 0 THEN '1970-01-01 08:00:00'
             ELSE to_char(to_timestamp(created_at / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END);

ALTER TABLE agentrt_job_instance
    ALTER COLUMN lease_until TYPE CHAR(19) USING (
        CASE WHEN lease_until IS NULL OR lease_until <= 0 THEN '1970-01-01 08:00:00'
             ELSE to_char(to_timestamp(lease_until / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END),
    ALTER COLUMN updated_at TYPE CHAR(19) USING (
        CASE WHEN updated_at IS NULL OR updated_at <= 0 THEN '1970-01-01 08:00:00'
             ELSE to_char(to_timestamp(updated_at / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END);

ALTER TABLE agentrt_job_leader
    ALTER COLUMN lease_until TYPE CHAR(19) USING (
        CASE WHEN lease_until IS NULL OR lease_until <= 0 THEN '1970-01-01 08:00:00'
             ELSE to_char(to_timestamp(lease_until / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END),
    ALTER COLUMN updated_at TYPE CHAR(19) USING (
        CASE WHEN updated_at IS NULL OR updated_at <= 0 THEN '1970-01-01 08:00:00'
             ELSE to_char(to_timestamp(updated_at / 1000.0) AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS')
        END);
