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
    }
}
