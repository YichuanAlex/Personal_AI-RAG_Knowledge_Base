package com.winning.ihs.agentrt.auto.configure;

import com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler;
import com.winning.ihs.agentrt.base.mybatis.TimestamptzInstantTypeHandler;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import javax.sql.DataSource;
import java.io.FileNotFoundException;

@AutoConfiguration(after = AgentRTDataSourceConfiguration.class)
@ConditionalOnProperty(prefix = "agentrt", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnBean(name = "agentrtDataSource")
@EnableConfigurationProperties(AgentRTProperties.class)
@MapperScan(
        basePackages = "com.winning.ihs.agentrt.base.mapper",
        sqlSessionFactoryRef = "agentrtSqlSessionFactory"
)
public class AgentRTMyBatisConfiguration {

    @Bean(name = "agentrtSqlSessionFactory")
    @ConditionalOnBean(name = "agentrtDataSource")
    public SqlSessionFactory agentrtSqlSessionFactory(
            @Qualifier("agentrtDataSource") DataSource dataSource,
            AgentRTProperties properties) throws Exception {
        AgentRTProperties.Mybatis mybatis = properties.getMybatis();

        Configuration configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(mybatis.isMapUnderscoreToCamelCase());
        configuration.getTypeHandlerRegistry().register(new Char19TimestampTypeHandler());
        configuration.getTypeHandlerRegistry().register(new TimestamptzInstantTypeHandler());

        SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
        factory.setDataSource(dataSource);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(resolveMapperLocations(mybatis.getMapperLocations()));
        String typeAliasesPackage = mybatis.getTypeAliasesPackage();
        if (typeAliasesPackage != null && !typeAliasesPackage.isBlank()) {
            factory.setTypeAliasesPackage(typeAliasesPackage);
        }
        return factory.getObject();
    }

    private static Resource[] resolveMapperLocations(String pattern) throws Exception {
        try {
            return new PathMatchingResourcePatternResolver().getResources(pattern);
        } catch (FileNotFoundException ex) {
            return new Resource[0];
        }
    }
}
