package com.winning.ihs.agentrt.auto.configure;

import com.winning.ihs.agentrt.base.db.AgentrtMemorySchemaMigrator;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;
import java.util.HashMap;
import java.util.Map;

@AutoConfiguration(after = AgentRTDataSourceConfiguration.class)
@ConditionalOnProperty(prefix = "agentrt", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnBean(name = "agentrtDataSource")
@EnableConfigurationProperties(AgentRTProperties.class)
public class AgentRTJpaAutoConfiguration {

    private static final String ENTITY_PACKAGES = "com.winning.ihs.agentrt.base.model";

    @Bean(name = "entityManagerFactory")
    @Primary
    public LocalContainerEntityManagerFactoryBean entityManagerFactory(
            @Qualifier("agentrtDataSource") DataSource dataSource,
            AgentRTProperties properties) {
        AgentrtMemorySchemaMigrator.migrateIfNeeded(
                dataSource, properties.getPersistence().getSchema());

        AgentRTProperties.Jpa jpa = properties.getJpa();

        HibernateJpaVendorAdapter vendorAdapter = new HibernateJpaVendorAdapter();
        vendorAdapter.setShowSql(jpa.isShowSql());

        LocalContainerEntityManagerFactoryBean emf = new LocalContainerEntityManagerFactoryBean();
        emf.setDataSource(dataSource);
        emf.setPackagesToScan(ENTITY_PACKAGES);
        emf.setPersistenceUnitName("agentrt");
        emf.setJpaVendorAdapter(vendorAdapter);
        emf.setJpaPropertyMap(buildJpaProperties(jpa, properties));
        return emf;
    }

    @Bean(name = "transactionManager")
    @Primary
    public PlatformTransactionManager transactionManager(
            LocalContainerEntityManagerFactoryBean entityManagerFactory) {
        JpaTransactionManager tm = new JpaTransactionManager();
        tm.setEntityManagerFactory(entityManagerFactory.getObject());
        return tm;
    }

    private static Map<String, Object> buildJpaProperties(AgentRTProperties.Jpa jpa, AgentRTProperties properties) {
        Map<String, Object> jpaProperties = new HashMap<>();
        jpaProperties.put("hibernate.hbm2ddl.auto", jpa.getHibernate().getDdlAuto());
        jpaProperties.put("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect");
        String schema = properties.getPersistence().getSchema();
        if (schema != null && !schema.isBlank()) {
            jpaProperties.put("hibernate.default_schema", schema);
        }
        return jpaProperties;
    }
}
