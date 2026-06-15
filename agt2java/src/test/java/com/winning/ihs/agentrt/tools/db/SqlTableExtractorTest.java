package com.winning.ihs.agentrt.tools.db;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SqlTableExtractorTest {

    @Test
    void extractsFromJoinAndSchemaQualified() {
        String sql = "SELECT a FROM HR.PATIENT_INFO p JOIN OUTPATIENT_REG o ON p.id = o.id";
        assertThat(SqlTableExtractor.extractTableNames(sql))
                .containsExactly("PATIENT_INFO", "OUTPATIENT_REG");
    }

    @Test
    void extractsSubqueryFrom() {
        String sql = "SELECT DI_VALUE_ID FROM DI_VALUE WHERE DI_SET_ID IN (SELECT DI_SET_ID FROM DI_SET WHERE x=1)";
        assertThat(SqlTableExtractor.extractTableNames(sql))
                .containsExactly("DI_VALUE", "DI_SET");
    }
}
