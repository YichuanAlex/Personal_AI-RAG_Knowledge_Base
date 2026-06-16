package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.core.config.DatasourceConfig;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** 从数据源配置推断 SQL 方言，并提供 db_query 提示 */
public final class DbDialect {

    public enum Type {
        ORACLE, POSTGRESQL, MYSQL, SQLSERVER, UNKNOWN
    }

    private static final Pattern MYSQL_SYNTAX = Pattern.compile(
            "(?i)\\binformation_schema\\b|\\bDATABASE\\s*\\(|\\bLIMIT\\s+\\d");

    private static final Set<String> SYSTEM_METADATA_OBJECTS = Set.of(
            "ALL_TABLES", "USER_TABLES", "DBA_TABLES",
            "ALL_TAB_COLUMNS", "USER_TAB_COLUMNS", "DBA_TAB_COLUMNS",
            "ALL_VIEWS", "USER_VIEWS", "DBA_VIEWS",
            "ALL_OBJECTS", "USER_OBJECTS", "DBA_OBJECTS",
            "ALL_CONSTRAINTS", "USER_CONSTRAINTS", "DBA_CONSTRAINTS",
            "ALL_CONS_COLUMNS", "USER_CONS_COLUMNS", "DBA_CONS_COLUMNS",
            "INFORMATION_SCHEMA", "PG_CATALOG", "PG_TABLES", "PG_CLASS");

    private DbDialect() {}

    public static Type detect(DatasourceConfig config) {
        if (config == null) {
            return Type.UNKNOWN;
        }
        String driver = lower(config.getDriverClassName());
        String url = lower(config.getJdbcUrl());
        if (containsAny(driver, "oracle") || containsAny(url, "jdbc:oracle")) {
            return Type.ORACLE;
        }
        if (containsAny(driver, "postgresql", "postgres") || containsAny(url, "jdbc:postgresql")) {
            return Type.POSTGRESQL;
        }
        if (containsAny(driver, "mysql", "mariadb") || containsAny(url, "jdbc:mysql", "jdbc:mariadb")) {
            return Type.MYSQL;
        }
        if (containsAny(driver, "sqlserver", "microsoft") || containsAny(url, "jdbc:sqlserver")) {
            return Type.SQLSERVER;
        }
        return Type.UNKNOWN;
    }

    public static String label(Type type) {
        return switch (type) {
            case ORACLE -> "oracle";
            case POSTGRESQL -> "postgresql";
            case MYSQL -> "mysql";
            case SQLSERVER -> "sqlserver";
            case UNKNOWN -> "unknown";
        };
    }

    public static String sqlHint(Type type, boolean zh) {
        return switch (type) {
            case ORACLE -> zh
                    ? "Oracle：统计域数/表数用 db_schema(action=datasources/domains)，勿用 db_query 查 ALL_TABLES/USER_TABLES；"
                    + "业务表仅查 db_schema/db_help 已登记表。行数限制用 ROWNUM 或 FETCH FIRST n ROWS ONLY；"
                    + "标量表达式需 FROM dual。禁止 information_schema、LIMIT、DATABASE() 等 MySQL 语法。"
                    : "Oracle: count domains/tables via db_schema(action=datasources/domains); "
                    + "do not query ALL_TABLES/USER_TABLES with db_query. "
                    + "Query only business tables listed in db_schema/db_help. "
                    + "Limit rows with ROWNUM or FETCH FIRST n ROWS ONLY; scalar selects need FROM dual. "
                    + "Do not use MySQL syntax (information_schema, LIMIT, DATABASE()).";
            case POSTGRESQL -> zh
                    ? "PostgreSQL：统计域数/表数用 db_schema(action=datasources/domains)，勿用 db_query 查 information_schema/pg_catalog；"
                    + "业务表仅查 db_schema/db_help 已登记表。行数限制用 LIMIT。"
                    : "PostgreSQL: count domains/tables via db_schema(action=datasources/domains); "
                    + "do not query information_schema/pg_catalog with db_query. "
                    + "Query only business tables listed in db_schema/db_help. Limit rows with LIMIT.";
            case MYSQL -> zh
                    ? "MySQL：统计域数/表数用 db_schema(action=datasources/domains)，勿用 db_query 查 information_schema；"
                    + "业务表仅查 db_schema/db_help 已登记表。行数限制用 LIMIT。"
                    : "MySQL: count domains/tables via db_schema(action=datasources/domains); "
                    + "do not query information_schema with db_query. "
                    + "Query only business tables listed in db_schema/db_help. Limit rows with LIMIT.";
            case SQLSERVER -> zh
                    ? "SQL Server：统计域数/表数用 db_schema(action=datasources/domains)，勿用 db_query 查 INFORMATION_SCHEMA/sys 视图；"
                    + "业务表仅查 db_schema/db_help 已登记表。行数限制用 TOP n。"
                    : "SQL Server: count domains/tables via db_schema(action=datasources/domains); "
                    + "do not query INFORMATION_SCHEMA/sys views with db_query. "
                    + "Query only business tables listed in db_schema/db_help. Limit rows with TOP n.";
            case UNKNOWN -> zh
                    ? "请根据 JDBC 驱动编写对应方言 SQL，避免混用 MySQL/Oracle 语法。"
                    : "Write SQL for the configured JDBC driver; avoid mixing MySQL and Oracle syntax.";
        };
    }

    public static boolean looksLikeMysqlSyntax(String sql) {
        return sql != null && !sql.isBlank() && MYSQL_SYNTAX.matcher(sql).find();
    }

    public static String probeSql(Type type) {
        return type == Type.ORACLE ? "SELECT 1 FROM dual" : "SELECT 1";
    }

    public static String enrichError(Type dialect, String sql, String rawError, boolean zh) {
        if (dialect != Type.ORACLE || !looksLikeMysqlSyntax(sql) || rawError == null) {
            return rawError;
        }
        String hint = zh
                ? " 提示：当前数据源为 Oracle，请勿使用 information_schema、LIMIT、DATABASE() 等 MySQL 语法。"
                + " 统计域数/表数用 db_schema(action=datasources/domains)，勿用 ALL_TABLES/USER_TABLES；"
                + "限制行数用 ROWNUM 或 FETCH FIRST，标量查询加 FROM dual。"
                : " Hint: datasource is Oracle. Avoid MySQL syntax (information_schema, LIMIT, DATABASE()). "
                + "Count domains/tables via db_schema(action=datasources/domains), not ALL_TABLES/USER_TABLES. "
                + "Use ROWNUM/FETCH FIRST and FROM dual for scalar queries.";
        return rawError + hint;
    }

    /** db_query 白名单外的系统元数据对象（ALL_TABLES、information_schema 等） */
    public static boolean isSystemMetadataObject(String tableName) {
        if (tableName == null || tableName.isBlank()) {
            return false;
        }
        String upper = tableName.toUpperCase(Locale.ROOT);
        int dot = upper.lastIndexOf('.');
        if (dot >= 0 && dot < upper.length() - 1) {
            upper = upper.substring(dot + 1);
        }
        return SYSTEM_METADATA_OBJECTS.contains(upper) || upper.startsWith("PG_");
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String needle : needles) {
            if (haystack.contains(needle)) {
                return true;
            }
        }
        return false;
    }
}
