package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.testsupport.AgentRTPropTestSupport;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.junit.jupiter.api.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * Tests DbQueryTool SQL validation and schema
    * SQL enforcement tests run without database
    * Integration tests (actual query execution) require @SpringBootTest
 */
class DbQueryToolTest {

    private DbQueryTool dbQueryTool;
    private String originalRepoRoot;

    @BeforeEach
    void setUp() {
        dbQueryTool = new DbQueryTool();
        originalRepoRoot = AgentRTProp.INSTANCE.getDgSpace().getRepoRoot();
        Path dspace = AgentRTPropTestSupport.workspaceDgspaceOrThrow();
        AgentRTProp.INSTANCE.getDgSpace().setRepoRoot(dspace.toString());
    }

    @AfterEach
    void tearDown() {
        AgentRTProp.INSTANCE.getDgSpace().setRepoRoot(originalRepoRoot);
    }

    @Nested
    class ReadOnlyEnforcement {

        @Test
        void rejectsInsertStatement() {
            Map<String, Object> result = dbQueryTool.execute("INSERT INTO users VALUES (1, 'test')", null, null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Only SELECT");
        }

        @Test
        void rejectsUpdateStatement() {
            Map<String, Object> result = dbQueryTool.execute("UPDATE users SET name='x' WHERE id=1", null, null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Only SELECT");
        }

        @Test
        void rejectsDeleteStatement() {
            Map<String, Object> result = dbQueryTool.execute("DELETE FROM users WHERE id=1", null, null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Only SELECT");
        }

        @Test
        void rejectsDropStatement() {
            Map<String, Object> result = dbQueryTool.execute("DROP TABLE users", null, null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Only SELECT");
        }

        @Test
        void rejectsAlterStatement() {
            Map<String, Object> result = dbQueryTool.execute("ALTER TABLE users ADD COLUMN x INT", null, null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Only SELECT");
        }

        @Test
        void rejectsCreateStatement() {
            Map<String, Object> result = dbQueryTool.execute("CREATE TABLE test (id INT)", null, null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Only SELECT");
        }

        @Test
        void rejectsTruncateStatement() {
            Map<String, Object> result = dbQueryTool.execute("TRUNCATE TABLE users", null, null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Only SELECT");
        }
    }

    @Nested
    class CommentStripping {

        @Test
        void stripBlockComments() {
            String result = DbQueryTool.stripComments("/* delete me */ SELECT 1");
            assertThat(result).doesNotContain("delete me");
            assertThat(result).contains("SELECT 1");
        }

        @Test
        void stripLineComments() {
            String result = DbQueryTool.stripComments("-- this is a comment\nSELECT 1");
            assertThat(result).doesNotContain("this is a comment");
            assertThat(result).contains("SELECT 1");
        }

        @Test
        void stripMixedComments() {
            String result = DbQueryTool.stripComments(
                    "/* block */ SELECT col1, -- inline comment\ncol2 FROM table");
            assertThat(result).doesNotContain("block");
            assertThat(result).doesNotContain("inline comment");
            assertThat(result).contains("SELECT");
        }
    }

    @Nested
    class ValidationErrors {

        @Test
        void rejectsNullSql() {
            Map<String, Object> result = dbQueryTool.execute(null, null, null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("required");
        }

        @Test
        void rejectsEmptySql() {
            Map<String, Object> result = dbQueryTool.execute("", null, null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("required");
        }

        @Test
        void rejectsBlankSql() {
            Map<String, Object> result = dbQueryTool.execute("   ", null, null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("required");
        }

        @Test
        void unknownDatasourceReturnsError() {
            Map<String, Object> result = dbQueryTool.execute("SELECT 1", null, "nonexistent_ds");
            assertThat(result).containsKey("error");
            String error = (String) result.get("error");
            assertThat(error).isNotBlank();
            assertThat(error.contains("not found") || error.contains("disabled") || error.contains("No datasource")).isTrue();
        }

        @Test
        void caseInsensitiveKeywordCheck() {
            // Mixed case INSERT should be rejected
            Map<String, Object> result = dbQueryTool.execute("insert INTO users VALUES (1)", null, null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Only SELECT");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void defineReturnsCorrectToolId() {
            assertThat(DbQueryTool.TOOL_ID).isEqualTo("db_query");
        }

        @Test
        void defineReturnsToolInfo() {
            ToolInfo info = DbQueryTool.define();
            assertThat(info.getId()).isEqualTo("db_query");
            assertThat(info.getDescription()).contains("database");
        }

        @Test
        void parametersContainSqlField() {
            ToolInfo info = DbQueryTool.define();
            assertThat(info.getParameters()).contains("sql");
        }

        @Test
        void parametersContainDatasourceField() {
            ToolInfo info = DbQueryTool.define();
            assertThat(info.getParameters()).contains("datasource");
        }

        @Test
        void sqlIsRequiredParameter() {
            ToolInfo info = DbQueryTool.define();
            assertThat(info.getParameters()).contains("required");
            assertThat(info.getParameters()).contains("\"sql\"");
        }
    }
}