package com.winning.ihs.agentrt.auto.configure;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** {@code agentrt.store=db}（或未配置，默认 db）时才装配 PostgreSQL 相关 Bean。 */
class AgentRTDbStoreCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        var env = context.getEnvironment();
        if (!env.getProperty("agentrt.enabled", Boolean.class, true)) {
            return false;
        }
        String store = env.getProperty("agentrt.store", "db");
        if (store == null || store.isBlank()) {
            return true;
        }
        return switch (store.trim().toLowerCase()) {
            case "db", "pg", "database" -> true;
            default -> false;
        };
    }
}
