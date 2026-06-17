package com.winning.ihs.agentrt.tools.db;

import org.junit.jupiter.api.*;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.base.ToolInfo;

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

    @BeforeEach
    void setUp() {
        dbQueryTool = new DbQueryTool();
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

        @Test
        void blocksUnknownCatalogTableWhenIndexLoaded() throws Exception {
            AgentRTProp props = AgentRTProp.INSTANCE;
            String originalRoot = props.getRootDir();
            props.setRootDir(java.nio.file.Files.createTempDirectory("dbquery-guard").toString());
            props.getDgSpace().setRepoRoot("dspace");
            props.setModel("standalone");
            WorkspaceDbService originalWsService = WorkspaceDbService.INSTANCE;
            try {
                java.nio.file.Path fixtureRoot = java.nio.file.Path.of("src/test/resources/dgspace-dbs");
                java.nio.file.Path repo = java.nio.file.Path.of(props.getRootDir(), "dspace");
                java.nio.file.Files.createDirectories(repo.resolve("system/dbs/primary"));
                java.nio.file.Files.copy(
                        fixtureRoot.resolve("system/dbs/db_connection.yaml"),
                        repo.resolve("system/dbs/db_connection.yaml"));
                java.nio.file.Files.copy(
                        fixtureRoot.resolve("system/dbs/primary/患者域.md"),
                        repo.resolve("system/dbs/primary/患者域.md"));
                com.winning.ihs.agentrt.base.server.RequestCtx.setCurrent("ses_guard", "usr_test", null);
                SchemaIndex.Cache.invalidateAll();

                // 初始化 WorkspaceDbService，设置 active + connected 以通过 WorkspaceDbGate 检查
                WorkspaceDbService wsService = new WorkspaceDbService();
                String wsKey = WorkspaceDbService.currentWorkspaceKey();
                wsService.setActiveDatasource(wsKey, "primary");
                WorkspaceDbConnectionContext ctx = new WorkspaceDbConnectionContext();
                ctx.setDatasourceId("primary");
                ctx.setJdbcUrl("jdbc:postgresql://127.0.0.1:5432/test");
                ctx.setUsername("test");
                ctx.setPassword("test");
                ctx.setStatus("connected");
                ctx.setConnectedAt(System.currentTimeMillis());
                wsService.getConnection(wsKey, "primary"); // 仅为触发 key 计算
                // 直接写入 connectionByWorkspace（通过反射，因为 connectionKey 是 private）
                // connectionKey 格式：workspaceKey + "|" + datasourceId
                try {
                    java.lang.reflect.Field connField = WorkspaceDbService.class.getDeclaredField("connectionByWorkspace");
                    connField.setAccessible(true);
                    @SuppressWarnings("unchecked")
                    java.util.concurrent.ConcurrentHashMap<String, WorkspaceDbConnectionContext> connMap =
                            (java.util.concurrent.ConcurrentHashMap<String, WorkspaceDbConnectionContext>) connField.get(wsService);
                    String connKey = wsKey + "|primary";
                    connMap.put(connKey, ctx);
                } catch (Exception e) {
                    throw new RuntimeException("Failed to set connection context via reflection", e);
                }

                String sql = "SELECT * FROM DI_VALUE WHERE DI_SET_ID IN (SELECT DI_SET_ID FROM DI_SET)";
                Map<String, Object> result = dbQueryTool.execute(sql, null, null);
                assertThat(result).containsKey("error");
                assertThat((String) result.get("error")).contains("DI_VALUE");
                // 表名校验提示可能以中文"表模型"或英文"schema catalog"返回
                assertThat((String) result.get("error"))
                        .matches("(?s).*(表模型|schema catalog).*");
            } finally {
                SchemaIndex.Cache.invalidateAll();
                com.winning.ihs.agentrt.base.server.RequestCtx.clear();
                props.setRootDir(originalRoot);
                WorkspaceDbService.INSTANCE = originalWsService;
            }
        }

        @Test
        void blocksSystemMetadataViewsWithDedicatedHint() throws Exception {
            AgentRTProp props = AgentRTProp.INSTANCE;
            String originalRoot = props.getRootDir();
            props.setRootDir(java.nio.file.Files.createTempDirectory("dbquery-meta").toString());
            props.getDgSpace().setRepoRoot("dspace");
            props.setModel("standalone");
            try {
                java.nio.file.Path fixtureRoot = java.nio.file.Path.of("src/test/resources/dgspace-dbs");
                java.nio.file.Path repo = java.nio.file.Path.of(props.getRootDir(), "dspace");
                java.nio.file.Files.createDirectories(repo.resolve("system/dbs/primary"));
                java.nio.file.Files.copy(
                        fixtureRoot.resolve("system/dbs/db_connection.yaml"),
                        repo.resolve("system/dbs/db_connection.yaml"));
                java.nio.file.Files.copy(
                        fixtureRoot.resolve("system/dbs/primary/患者域.md"),
                        repo.resolve("system/dbs/primary/患者域.md"));
                SchemaIndex.Cache.invalidateAll();
                DbScopeResult scope = DbScopeResolver.resolve(null);
                String error = DbQueryTool.validateCatalogTables(
                        scope, "primary", "SELECT COUNT(*) FROM ALL_TABLES");
                assertThat(error).isNotNull();
                assertThat(error).contains("ALL_TABLES");
                assertThat(error).contains("db_schema(action=datasources)");
                assertThat(error).matches("(?i).*system metadata.*|.*系统元数据.*");
            } finally {
                SchemaIndex.Cache.invalidateAll();
                props.setRootDir(originalRoot);
            }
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