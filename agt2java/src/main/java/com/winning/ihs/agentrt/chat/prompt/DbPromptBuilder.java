package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.tools.db.DbDialect;
import com.winning.ihs.agentrt.tools.db.DbQueryTool;
import com.winning.ihs.agentrt.tools.db.DbScopeResolver;
import com.winning.ihs.agentrt.tools.db.DbScopeResult;
import com.winning.ihs.agentrt.tools.db.SchemaIndex;
import com.winning.ihs.agentrt.tools.db.WorkspaceDbGate;

/** 数据库工具 {@code <db_tools>} 块。 */
final class DbPromptBuilder extends AbsSysPromptBuilder {

    static final DbPromptBuilder INSTANCE = new DbPromptBuilder();

    private DbPromptBuilder() {
        super("db-tools");
    }

    @Override
    public String build(SysPromptContext ctx) {
        if (!DbQueryTool.hasConfig() || !WorkspaceDbGate.isDbAvailableForCurrentSession()) {
            return "";
        }
        DbScopeResult scope = DbScopeResolver.resolveForRequest();
        if (!scope.hasAny() || scope.effectiveName() == null || scope.effectiveName().isBlank()) {
            return "";
        }
        String ds = scope.effectiveName();
        DbDialect.Type dialect = scope.datasources().containsKey(ds)
                ? DbDialect.detect(scope.datasources().get(ds))
                : DbDialect.Type.UNKNOWN;
        SchemaIndex index = SchemaIndex.Cache.getOrBuild(scope);
        boolean hasSchema = index.hasAny();
        StringBuilder sb = new StringBuilder("\n\n<db_tools>\n");
        if (zh()) {
            sb.append("数据库工具：db_status（状态）→ db_schema（搜表/索引）→ db_help（字段）→ db_query（SELECT）。\n");
            sb.append("db_query 只能查询 db_schema/db_help 中已登记的表；未登记表名会被拒绝。\n");
            sb.append("当前数据源: ").append(ds).append("，方言: ").append(DbDialect.label(dialect)).append("。\n");
            if (hasSchema) {
                sb.append("sql_hint: ").append(DbDialect.sqlHint(dialect, true)).append("\n");
            } else {
                sb.append("（未加载表模型 MD，db_schema/db_help 不可用）\n");
            }
        } else {
            sb.append("DB tools: db_status → db_schema → db_help → db_query (SELECT only).\n");
            sb.append("db_query may only use tables listed in db_schema/db_help; unknown names are rejected.\n");
            sb.append("Current datasource: ").append(ds).append(", dialect: ").append(DbDialect.label(dialect)).append(".\n");
            if (hasSchema) {
                sb.append("sql_hint: ").append(DbDialect.sqlHint(dialect, false)).append("\n");
            } else {
                sb.append("(Schema MD not loaded; db_schema/db_help unavailable.)\n");
            }
        }
        sb.append("</db_tools>");
        return sb.toString();
    }

    static String buildDbToolsBlock() {
        return INSTANCE.buildOrEmpty(SysPromptContext.empty());
    }
}
