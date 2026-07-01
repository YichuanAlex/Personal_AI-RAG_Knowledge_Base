package com.winning.ihs.agentrt.rag.store;

import org.springframework.boot.autoconfigure.AutoConfigurationImportSelector;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * RAG 模块 MyBatis Mapper 扫描 —— 复用主模块的 agentrtSqlSessionFactory。
 * 独立于主模块的 AgentRTMyBatisConfiguration，不修改主模块代码。
 */
@AutoConfiguration(after = AutoConfigurationImportSelector.class)
@ConditionalOnProperty(prefix = "agentrt.rag", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnBean(name = "agentrtSqlSessionFactory")
@MapperScan(
        basePackages = "com.winning.ihs.agentrt.rag.store",
        sqlSessionFactoryRef = "agentrtSqlSessionFactory"
)
public class RagMyBatisConfiguration {
    // 仅用作 @MapperScan 载体，无需额外 Bean
}
