package com.winning.ihs.agentrt.base.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 连接本地 application-local PostgreSQL，验证 legacy agentrt_memory 可被自动重建。
 */
class AgentrtMemorySchemaMigratorLiveTest {

    private HikariDataSource dataSource;

    static boolean localPgAvailable() {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:postgresql://localhost:5434/agentrt");
        config.setUsername("agserver");
        config.setPassword("agserver123");
        config.setConnectionTimeout(3_000);
        try (HikariDataSource ds = new HikariDataSource(config);
             Connection conn = ds.getConnection()) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @BeforeEach
    void setUp() {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:postgresql://localhost:5434/agentrt");
        config.setUsername("agserver");
        config.setPassword("agserver123");
        dataSource = new HikariDataSource(config);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.base.db.AgentrtMemorySchemaMigratorLiveTest#localPgAvailable")
    void migratesLegacyMemoryTableToRedesignSchema() throws Exception {
        AgentrtMemorySchemaMigrator.migrateIfNeeded(dataSource, "public");

        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     SELECT column_name, data_type
                     FROM information_schema.columns
                     WHERE table_schema = 'public' AND table_name = 'agentrt_memory'
                     ORDER BY ordinal_position
                     """)) {
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).isEqualTo("id");
                assertThat(rs.getString(2)).isEqualTo("bigint");
            }
        }

        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     SELECT data_type FROM information_schema.columns
                     WHERE table_schema = 'public' AND table_name = 'agentrt_memory'
                       AND column_name = 'created_at'
                     """)) {
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).isEqualTo("timestamp with time zone");
            }
        }

        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     SELECT 1 FROM information_schema.columns
                     WHERE table_schema = 'public' AND table_name = 'agentrt_memory'
                       AND column_name = 'directory'
                     """)) {
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isFalse();
            }
        }
    }
}
