package com.winning.ihs.agentrt.auto.configure;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** {@code agentrt.store=disk|file|fs} 时才装配本地文件存储相关 Bean。 */
class AgentRTDiskStoreCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        var env = context.getEnvironment();
        if (!env.getProperty("agentrt.enabled", Boolean.class, true)) {
            return false;
        }
        String store = env.getProperty("agentrt.store", "db");
        if (store == null || store.isBlank()) {
            return false;
        }
        return switch (store.trim().toLowerCase()) {
            case "disk", "file", "fs" -> true;
            default -> false;
        };
    }
}
