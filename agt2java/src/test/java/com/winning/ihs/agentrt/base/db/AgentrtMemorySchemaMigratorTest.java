package com.winning.ihs.agentrt.base.db;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentrtMemorySchemaMigratorTest {

    @Test
    void timestampAlterSqlUsesQualifiedSchema() {
        String sql = invokeBuildTimestampAlterSql("public", "character");
        assertThat(sql).contains("public.agentrt_memory");
        assertThat(sql).contains("WITH TIME ZONE USING");
    }

    @Test
    void migrateIfNeededAcceptsNullDataSource() {
        AgentrtMemorySchemaMigrator.migrateIfNeeded(null, "public");
    }

    private static String invokeBuildTimestampAlterSql(String schema, String fromType) {
        try {
            var method = AgentrtMemorySchemaMigrator.class.getDeclaredMethod(
                    "buildTimestampAlterSql", String.class, String.class);
            method.setAccessible(true);
            return (String) method.invoke(null, schema, fromType);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
