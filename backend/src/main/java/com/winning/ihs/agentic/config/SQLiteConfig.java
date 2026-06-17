package com.winning.ihs.agentic.config;

import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

/**
 * SQLite DataSource + MyBatis 配置 — 为 agentic 管理数据提供独立的 SqlSessionFactory。
 * 只扫描 com.winning.ihs.agentic.mapper 包下的 Mapper，
 * agentrt 的 Mapper 由其自己的 MyBatis 配置处理。
 */
@Configuration
@MapperScan(basePackages = "com.winning.ihs.agentic.mapper", sqlSessionFactoryRef = "agenticSqlSessionFactory")
public class SQLiteConfig {

    @Bean
    public DataSource agenticDataSource() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.sqlite.JDBC");
        ds.setUrl("jdbc:sqlite:.run/agentic.db");
        return ds;
    }

    @Bean
    public SqlSessionFactory agenticSqlSessionFactory(DataSource agenticDataSource) throws Exception {
        SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
        factory.setDataSource(agenticDataSource);
        return factory.getObject();
    }
}
