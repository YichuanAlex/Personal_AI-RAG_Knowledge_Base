package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * SystemController 测试
 */
class SystemControllerTest {

    private SystemController controller;

    @BeforeEach
    void setUp() {
        controller = new SystemController();
    }

    @Nested
    class HealthCheck {

        @Test
        void shouldReturnHealthyStatus() {
            Result<Map<String, Object>> result = controller.status();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsEntry("healthy", true);
            assertThat(result.getData()).containsKey("version");
            assertThat(result.getData().get("version")).isInstanceOf(String.class);
        }
    }

    @Nested
    class SystemConfig {

        @Test
        void shouldReturnGlobalConfig() {
            Result<Map<String, Object>> result = controller.getConfig();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("defaultAgent");
            assertThat(result.getData()).containsKey("defaultModel");
            assertThat(result.getData()).containsKey("deploymentMode");
            assertThat(result.getData()).containsKey("server");
        }
    }

    @Nested
    class Dispose {

        @Test
        void shouldDisposeInstance() {
            Result<Boolean> result = controller.dispose();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isTrue();
        }
    }

    // global.event        → ⚠️ (SSE 需 MockMvc 或 GlobalBus 初始化)
    // global.config.update → ⚠️ (需 AgentRTProp 初始化后测试)
}