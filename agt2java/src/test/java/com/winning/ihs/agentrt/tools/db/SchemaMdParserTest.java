package com.winning.ihs.agentrt.tools.db;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SchemaMdParserTest {

    @Test
    void parsesTableHeaders() {
        String md = """
                # 域
                ## PATIENT_INFO（患者信息）
                | col |
                ---
                ## OUTPATIENT_REG（门诊挂号）
                """;
        var headers = SchemaMdParser.parseTableHeaders(md);
        assertThat(headers).hasSize(2);
        assertThat(headers.get(0).tableName()).isEqualTo("PATIENT_INFO");
        assertThat(headers.get(0).description()).isEqualTo("患者信息");
    }

    @Test
    void extractsSingleTableSection() {
        Path md = Path.of("src/test/resources/dgspace-dbs/system/dbs/primary/患者域.md");
        String section = SchemaMdParser.extractTableSection(md, "PATIENT_INFO");
        assertThat(section).contains("PATIENT_ID");
        assertThat(section).contains("患者信息");
        assertThat(section).doesNotContain("SHARED_DUP");
    }
}
