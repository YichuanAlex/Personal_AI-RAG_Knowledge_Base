package com.winning.ihs.agentrt.base.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 启动前规范 agentrt_memory 表结构，避免 Hibernate ddl-auto 对旧表（TEXT id、CHAR(19) 时间列）做失败的无 USING 转换。
 * 旧版表结构（id TEXT / directory 列等）按 redesign 规范丢弃数据并重建。
 */
public final class AgentrtMemorySchemaMigrator {

    private static final Logger log = LoggerFactory.getLogger(AgentrtMemorySchemaMigrator.class);

    private AgentrtMemorySchemaMigrator() {
    }

    public static void migrateIfNeeded(DataSource dataSource, String schema) {
        if (dataSource == null) {
            return;
        }
        String tableSchema = (schema == null || schema.isBlank()) ? "public" : schema;
        try (Connection conn = dataSource.getConnection()) {
            // 确保 pg_trgm 扩展可用（hybrid search 的 similarity() 函数依赖此扩展）
            ensureExtensions(conn);
            if (!tableExists(conn, tableSchema, "agentrt_memory")) {
                log.debug("agentrt_memory not found in schema {}, skip migration", tableSchema);
                return;
            }
            if (isLegacyMemoryTable(conn, tableSchema)) {
                log.warn("Legacy agentrt_memory detected in schema {} — rebuilding table (old rows discarded)",
                        tableSchema);
                recreateMemoryTable(conn, tableSchema);
                return;
            }
            migrateTimestampsIfNeeded(conn, tableSchema);
        } catch (Exception e) {
            log.warn("agentrt_memory schema migration failed in {}: {}", tableSchema, e.getMessage());
        }
    }

    private static boolean tableExists(Connection conn, String schema, String table) throws SQLException {
        String sql = """
                SELECT 1 FROM information_schema.tables
                WHERE table_schema = ? AND table_name = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static boolean columnExists(Connection conn, String schema, String table, String column)
            throws SQLException {
        return columnDataType(conn, schema, table, column) != null;
    }

    /** 确保 pgvector 和 pg_trgm 扩展已安装（hybrid search 的 similarity() 函数依赖 pg_trgm） */
    private static void ensureExtensions(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("CREATE EXTENSION IF NOT EXISTS vector");
            st.execute("CREATE EXTENSION IF NOT EXISTS pg_trgm");
        }
        log.debug("Extensions vector + pg_trgm ensured");
    }

    private static boolean isLegacyMemoryTable(Connection conn, String schema) throws SQLException {
        String idType = columnDataType(conn, schema, "agentrt_memory", "id");
        if (idType == null) {
            return false;
        }
        // 旧版表判定：有旧列（directory 等）、id 是 bigint 或 text（非 varchar 自定义 ID）
        if (columnExists(conn, schema, "agentrt_memory", "directory")) {
            return true;
        }
        if ("bigint".equals(idType) || "text".equals(idType)) {
            return true;
        }
        // character varying 是合法的新版 ID 类型（VARCHAR(20)），
        // 但需排除旧版 TEXT id 也被 PG 报为 character varying 的情况：
        // 旧版 id 列没有 length 限制，新版 id 列有 length=20
        if ("character varying".equals(idType)) {
            Integer idLength = columnMaxLength(conn, schema, "agentrt_memory", "id");
            // length=null 表示无长度限制（旧版 TEXT id），length=20 是新版
            return idLength == null || idLength != 20;
        }
        // 其他未知类型 + 缺少 memory_type 列 = 旧版
        if (!columnExists(conn, schema, "agentrt_memory", "memory_type")) {
            return true;
        }
        return false;
    }

    private static Integer columnMaxLength(Connection conn, String schema, String table, String column)
            throws SQLException {
        String sql = """
                SELECT character_maximum_length FROM information_schema.columns
                WHERE table_schema = ? AND table_name = ? AND column_name = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            ps.setString(3, column);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? (Integer) rs.getObject(1) : null;
            }
        }
    }

    private static void migrateTimestampsIfNeeded(Connection conn, String schema) throws SQLException {
        String type = columnDataType(conn, schema, "agentrt_memory", "created_at");
        if (type == null || "timestamp with time zone".equals(type)) {
            return;
        }
        log.info("Migrating {}.agentrt_memory timestamps from {} to timestamptz", schema, type);
        try (Statement st = conn.createStatement()) {
            st.execute(buildTimestampAlterSql(schema, type));
        }
        log.info("{}.agentrt_memory timestamp migration complete", schema);
    }

    private static void recreateMemoryTable(Connection conn, String schema) throws SQLException {
        String mem = qualified(schema, "agentrt_memory");
        String archive = qualified(schema, "agentrt_memory_archive");
        try (Statement st = conn.createStatement()) {
            st.execute("DROP TABLE IF EXISTS " + archive + " CASCADE");
            st.execute("DROP TABLE IF EXISTS " + mem + " CASCADE");
            st.execute("CREATE EXTENSION IF NOT EXISTS vector");
            st.execute("CREATE EXTENSION IF NOT EXISTS pg_trgm");
            st.execute("""
                    CREATE TABLE %s (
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
                    )
                    """.formatted(mem));
            st.execute("CREATE INDEX idx_memory_user_ws ON " + mem + " (user_id, workspace_scope)");
            st.execute("CREATE INDEX idx_memory_type ON " + mem + " (memory_type)");
            st.execute("CREATE INDEX idx_memory_status ON " + mem + " (status)");
            st.execute("CREATE INDEX idx_memory_updated ON " + mem + " (updated_at)");
        }
        log.info("Rebuilt {}.agentrt_memory with redesign schema", schema);
    }

    private static String qualified(String schema, String table) {
        return schema + "." + table;
    }

    private static String columnDataType(Connection conn, String schema, String table, String column)
            throws SQLException {
        String sql = """
                SELECT data_type FROM information_schema.columns
                WHERE table_schema = ? AND table_name = ? AND column_name = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            ps.setString(3, column);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private static String buildTimestampAlterSql(String schema, String fromType) {
        String table = qualified(schema, "agentrt_memory");
        if ("character".equals(fromType) || "character varying".equals(fromType) || "text".equals(fromType)) {
            return """
                    ALTER TABLE %s
                        ALTER COLUMN created_at TYPE TIMESTAMP(6) WITH TIME ZONE USING (
                            CASE WHEN trim(created_at::text) = '' THEN TIMESTAMPTZ '1970-01-01 08:00:00+08'
                                 ELSE (to_timestamp(created_at::text, 'YYYY-MM-DD HH24:MI:SS') AT TIME ZONE 'Asia/Shanghai')
                            END),
                        ALTER COLUMN updated_at TYPE TIMESTAMP(6) WITH TIME ZONE USING (
                            CASE WHEN trim(updated_at::text) = '' THEN TIMESTAMPTZ '1970-01-01 08:00:00+08'
                                 ELSE (to_timestamp(updated_at::text, 'YYYY-MM-DD HH24:MI:SS') AT TIME ZONE 'Asia/Shanghai')
                            END)
                    """.formatted(table);
        }
        if ("timestamp without time zone".equals(fromType)) {
            return """
                    ALTER TABLE %s
                        ALTER COLUMN created_at TYPE TIMESTAMP(6) WITH TIME ZONE
                            USING created_at AT TIME ZONE 'Asia/Shanghai',
                        ALTER COLUMN updated_at TYPE TIMESTAMP(6) WITH TIME ZONE
                            USING updated_at AT TIME ZONE 'Asia/Shanghai'
                    """.formatted(table);
        }
        return """
                ALTER TABLE %s
                    ALTER COLUMN created_at TYPE TIMESTAMP(6) WITH TIME ZONE
                        USING created_at::timestamp(6) with time zone,
                    ALTER COLUMN updated_at TYPE TIMESTAMP(6) WITH TIME ZONE
                        USING updated_at::timestamp(6) with time zone
                """.formatted(table);
    }
}
