package com.winning.ihs.agentrt.testsupport;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.PropertiesConfigurationBinder;
import org.springframework.core.env.Environment;
import org.springframework.mock.env.MockEnvironment;

import java.lang.reflect.Constructor;
import java.nio.file.Path;

/**
 * AgentRTProp 测试支持工具 — 提供测试用的配置绑定方法。
 */
public class AgentRTPropTestSupport {

    private AgentRTPropTestSupport() {}

    /** 创建一个全新的空 AgentRTProp 实例（跳过 YAML 绑定，用于测试 PropertiesConfigurationBinder） */
    public static AgentRTProp newEmpty() {
        try {
            Constructor<AgentRTProp> ctor = AgentRTProp.class.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (Exception e) {
            throw new RuntimeException("Failed to create empty AgentRTProp for test", e);
        }
    }

    /** 用给定的 Environment 绑定到 AgentRTProp.INSTANCE */
    public static void bindInstance(Environment env) {
        PropertiesConfigurationBinder.bind(env, AgentRTProp.INSTANCE);
    }

    /** 重置 INSTANCE 为默认测试属性 */
    public static void bindDefaultTestProperties() {
        PropertiesConfigurationBinder.bind(new MockEnvironment(), AgentRTProp.INSTANCE);
    }

    /** 设置 dgspace repo-root 为指定目录并绑定到 INSTANCE */
    public static void bindWithDgspaceRoot(Path root) {
        var env = new MockEnvironment()
                .withProperty("agentrt.dgspace.repo-root", root.toString());
        PropertiesConfigurationBinder.bind(env, AgentRTProp.INSTANCE);
    }
}