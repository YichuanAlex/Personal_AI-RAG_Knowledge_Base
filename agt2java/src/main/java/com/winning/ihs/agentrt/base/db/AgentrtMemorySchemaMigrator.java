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

    private static boolean isLegacyMemoryTable(Connection conn, String schema) throws SQLException {
        String idType = columnDataType(conn, schema, "agentrt_memory", "id");
        if (idType == null) {
            return false;
        }
        if ("text".equals(idType) || "character varying".equals(idType)) {
            return true;
        }
        if (columnExists(conn, schema, "agentrt_memory", "directory")) {
            return true;
        }
        return !columnExists(conn, schema, "agentrt_memory", "memory_type");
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
            st.execute("""
                    CREATE TABLE %s (
                        id              BIGSERIAL PRIMARY KEY,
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
