package com.winning.ihs.agentic.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

/**
 * SQLite DataSource 配置 — MyBatis-Plus 自动配置 SqlSessionFactory，
 * 只需提供 DataSource Bean。
 *
 * 标记 @Primary 以满足 @ConditionalOnSingleCandidate 条件，
 * 使 Spring Boot 自动创建 DataSourceTransactionManager。
 * backend 的 SQLite 是主数据源，PG agentrtDataSource 是辅助数据源。
 */
@Configuration
public class SQLiteConfig {

    @Bean
    @Primary
    public DataSource dataSource() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.sqlite.JDBC");
        ds.setUrl("jdbc:sqlite:.run/agentic.db");
        return ds;
    }
}
