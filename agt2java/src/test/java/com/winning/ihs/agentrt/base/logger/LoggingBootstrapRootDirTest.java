package com.winning.ihs.agentrt.base.logger;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LoggingBootstrapRootDirTest {

    @Test
    void resolveRootDirFromClasspath_defaultsToDotRun() {
        String val = LoggingBootstrap.resolveRootDirFromClasspath(null);
        assertThat(val).isEqualTo(".run");
    }

    @Test
    void resolveRootDirFromClasspath_profileKeepsDefaultWhenNoOverride() {
        // 测试用覆盖的 application-local.properties 不含 root-dir，
        // 所以保留从 agentrt-default.properties 读到的默认值
        String val = LoggingBootstrap.resolveRootDirFromClasspath("local");
        assertThat(val).isEqualTo(".run");
    }

    @Test
    void resolveRootDirFromClasspath_multiProfileLastWins() {
        // 多 profile 时，后面的覆盖前面的（与 Spring 合并逻辑一致）
        // 两个 profile 都不含 root-dir，最终保留默认值
        String val = LoggingBootstrap.resolveRootDirFromClasspath("local,lxl");
        assertThat(val).isEqualTo(".run");
    }
}
