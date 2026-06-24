package com.winning.ihs.agentrt.auto.configure;

import org.springframework.context.annotation.Import;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import({
        AgentRTDataSourceConfiguration.class,
        AgentRTJpaAutoConfiguration.class,
        AgentRTMyBatisConfiguration.class,
        AgentRTAutoConfiguration.class,
})
public @interface EnableAgentRT {
}
