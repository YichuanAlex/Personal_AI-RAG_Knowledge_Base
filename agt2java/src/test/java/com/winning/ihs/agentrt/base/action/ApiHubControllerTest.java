package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ApiHubController 测试 — 对齐 TS apihub segment: apihub。
 *
 * TS apihub 对应:
 * - GET /openapi.json → OpenAPI 规范 ✅
 * - GET /api-console-defaults.json → 控制台默认值 ✅
 */
class ApiHubControllerTest {

    private ApiHubController controller;

    @BeforeEach
    void setUp() {
        controller = new ApiHubController();
    }

    @Nested
    class OpenApiJson {

        @Test
        void shouldReturnOpenApiMetadata() {
            Result<Map<String, Object>> result = controller.getOpenApiJson();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("openapi");
            assertThat(result.getData()).containsKey("info");
            assertThat(result.getData()).containsKey("servers");

            Map<String, Object> info = (Map<String, Object>) result.getData().get("info");
            assertThat(info).containsKey("title");
            assertThat(info).containsKey("version");
        }
    }

    @Nested
    class ConsoleDefaults {

        @Test
        void shouldReturnMergedDefaults() {
            Result<Map<String, Object>> result = controller.getConsoleDefaults();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("version");
            assertThat(result.getData()).containsKey("global");
            assertThat(result.getData()).containsKey("bySegment");
        }
    }

    // ===== TS apihub 覆盖矩阵 =====
    // GET /openapi.json → ✅ (元数据入口，完整规范由 springdoc 在 /agentrt/openapi.json 提供)
    // GET /api-console-defaults.json → ✅
}