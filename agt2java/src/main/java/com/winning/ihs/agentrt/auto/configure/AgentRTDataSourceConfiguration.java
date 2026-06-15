package com.winning.ihs.agentrt.auto.configure;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureBefore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import javax.sql.DataSource;

@AutoConfiguration
@AutoConfigureBefore({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
@ConditionalOnProperty(prefix = "agentrt", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AgentRTProperties.class)
public class AgentRTDataSourceConfiguration {

    @Bean(name = "agentrtDataSource")
    @ConditionalOnProperty(prefix = "agentrt.datasource", name = "url")
    public DataSource agentrtDataSource(AgentRTProperties properties) {
        AgentRTProperties.Datasource cfg = properties.getDatasource();
        AgentRTProperties.Datasource.Pool pool = cfg.getPool();

        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(cfg.getUrl());
        ds.setUsername(cfg.getUsername());
        ds.setPassword(cfg.getPassword());
        ds.setDriverClassName(cfg.getDriverClassName());
        ds.setMinimumIdle(pool.getMinimumIdle());
        ds.setMaximumPoolSize(pool.getMaximumPoolSize());
        ds.setIdleTimeout(pool.getIdleTimeout());
        ds.setMaxLifetime(pool.getMaxLifetime());
        ds.setConnectionTimeout(pool.getConnectionTimeout());
        ds.setInitializationFailTimeout(pool.getInitializationFailTimeout());
        String testQuery = pool.getConnectionTestQuery();
        if (testQuery != null && !testQuery.isBlank()) {
            ds.setConnectionTestQuery(testQuery);
        }
        String poolName = pool.getName();
        ds.setPoolName(poolName != null && !poolName.isBlank() ? poolName : "AgentRTHikariPool");
        return ds;
    }

    @Bean(name = "dataSource")
    @Primary
    @ConditionalOnMissingBean(name = "dataSource")
    @ConditionalOnBean(name = "agentrtDataSource")
    public DataSource primaryDataSource(@Qualifier("agentrtDataSource") DataSource agentrtDataSource) {
        return agentrtDataSource;
    }
}
