package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DbDialectTest {

    @Test
    void detectsOracleFromDriverAndUrl() {
        DatasourceConfig config = new DatasourceConfig();
        config.setDriverClassName("oracle.jdbc.OracleDriver");
        config.setJdbcUrl("jdbc:oracle:thin:@//127.0.0.1:8098/winex_rc_991827");
        assertThat(DbDialect.detect(config)).isEqualTo(DbDialect.Type.ORACLE);
    }

    @Test
    void detectsMysqlSyntax() {
        assertThat(DbDialect.looksLikeMysqlSyntax(
                "SELECT table_name FROM information_schema.tables LIMIT 20")).isTrue();
        assertThat(DbDialect.looksLikeMysqlSyntax("SELECT * FROM PATIENT WHERE ROWNUM <= 20")).isFalse();
    }

    @Test
    void enrichesOracleErrorForMysqlSyntax() {
        String enriched = DbDialect.enrichError(
                DbDialect.Type.ORACLE,
                "SELECT DATABASE()",
                "ORA-00923",
                true);
        assertThat(enriched).contains("ORA-00923").contains("Oracle");
        assertThat(enriched).contains("db_schema(action=datasources/domains)");
        assertThat(enriched).doesNotContain("查表用 USER_TABLES/ALL_TABLES");
    }

    @Test
    void detectsSystemMetadataObjects() {
        assertThat(DbDialect.isSystemMetadataObject("ALL_TABLES")).isTrue();
        assertThat(DbDialect.isSystemMetadataObject("user_tables")).isTrue();
        assertThat(DbDialect.isSystemMetadataObject("INFORMATION_SCHEMA")).isTrue();
        assertThat(DbDialect.isSystemMetadataObject("PATIENT_INFO")).isFalse();
    }

    @Test
    void oracleSqlHintDirectsToDbSchemaForCounts() {
        String hint = DbDialect.sqlHint(DbDialect.Type.ORACLE, true);
        assertThat(hint).contains("db_schema(action=datasources/domains)");
        assertThat(hint).contains("勿用 db_query 查 ALL_TABLES/USER_TABLES");
    }
}
