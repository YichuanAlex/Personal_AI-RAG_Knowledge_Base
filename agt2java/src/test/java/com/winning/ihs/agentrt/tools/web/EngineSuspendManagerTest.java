package com.winning.ihs.agentrt.tools.web;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EngineSuspendManagerTest {

    @Test
    void notSuspendedByDefault() {
        EngineSuspendManager mgr = new EngineSuspendManager();
        assertThat(mgr.isSuspended("bing")).isFalse();
        assertThat(mgr.isSuspended("baidu")).isFalse();
    }

    @Test
    void suspendAndCheck() {
        EngineSuspendManager mgr = new EngineSuspendManager();
        mgr.suspend("bing");
        assertThat(mgr.isSuspended("bing")).isTrue();
        assertThat(mgr.isSuspended("baidu")).isFalse();
    }

    @Test
    void suspendWithDuration() {
        EngineSuspendManager mgr = new EngineSuspendManager();
        mgr.suspend("so360", 10); // 暂停 10 秒
        assertThat(mgr.isSuspended("so360")).isTrue();
    }

    @Test
    void resumeClearsSuspend() {
        EngineSuspendManager mgr = new EngineSuspendManager();
        mgr.suspend("sogou");
        assertThat(mgr.isSuspended("sogou")).isTrue();
        mgr.resume("sogou");
        assertThat(mgr.isSuspended("sogou")).isFalse();
    }

    @Test
    void shortSuspendExpiresAutoResume() throws InterruptedException {
        EngineSuspendManager mgr = new EngineSuspendManager();
        mgr.suspend("bing", 1); // 暂停 1 秒
        assertThat(mgr.isSuspended("bing")).isTrue();
        Thread.sleep(1100); // 等待过期
        assertThat(mgr.isSuspended("bing")).isFalse();
    }
}
