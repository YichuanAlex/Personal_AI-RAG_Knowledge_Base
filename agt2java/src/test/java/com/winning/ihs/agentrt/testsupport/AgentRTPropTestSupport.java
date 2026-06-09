package com.winning.ihs.agentrt.testsupport;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.PropertiesConfigurationBinder;
import com.winning.ihs.agentrt.core.config.PropertiesFiles;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** 测试辅助：绑定 agentrt.* 到 {@link AgentRTProp}，替代已移除的 YamlBinder 静态加载 */
public final class AgentRTPropTestSupport {

    private AgentRTPropTestSupport() {
    }

    public static AgentRTProp newEmpty() {
        try {
            Constructor<AgentRTProp> ctor = AgentRTProp.class.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to create empty AgentRTProp", e);
        }
    }

    public static void bind(MockEnvironment env, AgentRTProp props) {
        PropertiesConfigurationBinder.bind(env, props);
    }

    public static void bindInstance(MockEnvironment env) {
        PropertiesConfigurationBinder.bind(env, AgentRTProp.INSTANCE);
    }

    public static void bindDefaultTestProperties() {
        try {
            MockEnvironment env = classpathProperties("META-INF/agentrt/agentrt-default.properties");
            applyWorkspaceOverrides(env);
            bindInstance(env);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to bind default test AgentRT properties", e);
        }
    }

    /** 与 {@link #bindDefaultTestProperties()} 相同，并确保 workspace dgspace 目录存在时写入 repo-root */
    public static void bindDefaultTestPropertiesWithWorkspaceDgspace() {
        try {
            MockEnvironment env = classpathProperties("META-INF/agentrt/agentrt-default.properties");
            applyWorkspaceOverrides(env);
            Path dgspace = workspaceRoot().resolve("dgspace");
            if (Files.isDirectory(dgspace)) {
                env.setProperty("agentrt.dgspace.repo-root", dgspace.toString());
            }
            bindInstance(env);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to bind default test AgentRT properties with dgspace", e);
        }
    }

    /** 单测临时目录作为数字空间根（ListTool 等 fs 工具） */
    public static void bindWithDgspaceRoot(Path dgspaceRoot) {
        try {
            MockEnvironment env = classpathProperties("META-INF/agentrt/agentrt-default.properties");
            applyWorkspaceOverrides(env);
            env.setProperty("agentrt.dgspace.repo-root", dgspaceRoot.toAbsolutePath().normalize().toString());
            bindInstance(env);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to bind AgentRT properties for dgspace root " + dgspaceRoot, e);
        }
    }

    public static MockEnvironment classpathProperties(String... resources) throws IOException {
        MockEnvironment env = new MockEnvironment();
        for (String resource : resources) {
            Properties p = PropertiesFiles.loadUtf8(new ClassPathResource(resource));
            p.forEach((k, v) -> env.setProperty(String.valueOf(k), String.valueOf(v)));
        }
        return env;
    }

    public static Path workspaceDgspaceOrThrow() {
        Path dgspace = workspaceRoot().resolve("dgspace");
        if (!Files.isDirectory(dgspace)) {
            throw new IllegalStateException("Workspace dgspace not found: " + dgspace);
        }
        return dgspace.toAbsolutePath().normalize();
    }

    private static Path workspaceRoot() {
        Path moduleDir = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path workspaceRoot = moduleDir.getParent();
        if (workspaceRoot == null) {
            throw new IllegalStateException("Cannot resolve workspace root from " + moduleDir);
        }
        return workspaceRoot;
    }

    private static void applyWorkspaceOverrides(MockEnvironment env) {
        Path workspaceRoot = workspaceRoot();
        env.setProperty("agentrt.root-dir", workspaceRoot.resolve(".run").toString());
    }
}
