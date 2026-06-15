package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.core.config.DatasourceConfig;

import java.util.Locale;
import java.util.regex.Pattern;

/** 从数据源配置推断 SQL 方言，并提供 db_query 提示 */
public final class DbDialect {

    public enum Type {
        ORACLE, POSTGRESQL, MYSQL, SQLSERVER, UNKNOWN
    }

    private static final Pattern MYSQL_SYNTAX = Pattern.compile(
            "(?i)\\binformation_schema\\b|\\bDATABASE\\s*\\(|\\bLIMIT\\s+\\d");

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
                    ? "Oracle：元数据查 USER_TABLES/ALL_TABLES、ALL_TAB_COLUMNS；行数限制用 ROWNUM 或 FETCH FIRST n ROWS ONLY；"
                    + "标量表达式需 FROM dual。禁止 information_schema、LIMIT、DATABASE() 等 MySQL 语法。"
                    : "Oracle: use USER_TABLES/ALL_TABLES and ALL_TAB_COLUMNS for metadata; "
                    + "limit rows with ROWNUM or FETCH FIRST n ROWS ONLY; scalar selects need FROM dual. "
                    + "Do not use MySQL syntax (information_schema, LIMIT, DATABASE()).";
            case POSTGRESQL -> zh
                    ? "PostgreSQL：元数据查 information_schema 或 pg_catalog；行数限制用 LIMIT。"
                    : "PostgreSQL: use information_schema or pg_catalog for metadata; limit rows with LIMIT.";
            case MYSQL -> zh
                    ? "MySQL：元数据查 information_schema；行数限制用 LIMIT。"
                    : "MySQL: use information_schema for metadata; limit rows with LIMIT.";
            case SQLSERVER -> zh
                    ? "SQL Server：元数据查 INFORMATION_SCHEMA 或 sys 视图；行数限制用 TOP n。"
                    : "SQL Server: use INFORMATION_SCHEMA or sys views for metadata; limit rows with TOP n.";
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
                + " 查表用 USER_TABLES/ALL_TABLES，限制行数用 ROWNUM 或 FETCH FIRST，标量查询加 FROM dual。"
                : " Hint: datasource is Oracle. Avoid MySQL syntax (information_schema, LIMIT, DATABASE()). "
                + "Use USER_TABLES/ALL_TABLES, ROWNUM/FETCH FIRST, and FROM dual for scalar queries.";
        return rawError + hint;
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
