package com.winning.ihs.agentic.config;

import com.zaxxer.hikari.HikariDataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import javax.sql.DataSource;

/**
 * agentrt PG 数据源配置 — 为 Session/Memory 模块提供桥接查询。
 * 与主 SQLite 数据源隔离，使用独立的 SqlSessionFactory。
 * 连接参数从 agentrt.datasource.* 配置读取，与 agt2java runtime 共用同一 PG。
 *
 * 当前版本：此配置条件化启用（agentrt.datasource.bridge.enabled=true）。
 * 默认不启用，所有 mapper 使用 SQLite 数据源。启用后 Session/Memory mapper
 * 将从 PG 查询数据（agt2java runtime 的对话数据）。
 */
@Configuration
@ConditionalOnProperty(name = "agentrt.datasource.bridge.enabled", havingValue = "true")
@MapperScan(
        basePackages = {
                "com.winning.ihs.agentic.modules.session.mapper",
                "com.winning.ihs.agentic.modules.memory.mapper"
        },
        sqlSessionTemplateRef = "agentrtSqlSessionTemplate"
)
public class AgentrtDataSourceConfig {

    @Value("${agentrt.datasource.url}")
    private String url;

    @Value("${agentrt.datasource.username}")
    private String username;

    @Value("${agentrt.datasource.password}")
    private String password;

    @Value("${agentrt.datasource.pool.minimum-idle:2}")
    private int minimumIdle;

    @Value("${agentrt.datasource.pool.max-lifetime:1800000}")
    private long maxLifetime;

    @Bean("agentrtDataSource")
    public DataSource agentrtDataSource() {
        HikariDataSource ds = new HikariDataSource();
        ds.setDriverClassName("org.postgresql.Driver");
        ds.setJdbcUrl(url);
        ds.setUsername(username);
        ds.setPassword(password);
        ds.setPoolName("agentrt-bridge-pool");
        ds.setMinimumIdle(minimumIdle);
        ds.setMaxLifetime(maxLifetime);
        ds.setMaximumPoolSize(5);
        return ds;
    }

    @Bean("agentrtSqlSessionFactory")
    public SqlSessionFactory agentrtSqlSessionFactory(
            @Qualifier("agentrtDataSource") DataSource dataSource) throws Exception {
        SqlSessionFactoryBean bean = new SqlSessionFactoryBean();
        bean.setDataSource(dataSource);
        bean.setMapperLocations(
                new PathMatchingResourcePatternResolver()
                        .getResources("classpath:mapper-agentrt/**/*.xml"));
        org.apache.ibatis.session.Configuration configuration = new org.apache.ibatis.session.Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        bean.setConfiguration(configuration);
        return bean.getObject();
    }

    @Bean("agentrtSqlSessionTemplate")
    public SqlSessionTemplate agentrtSqlSessionTemplate(
            @Qualifier("agentrtSqlSessionFactory") SqlSessionFactory sqlSessionFactory) {
        return new SqlSessionTemplate(sqlSessionFactory);
    }
}
