package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * ApiHubController 测试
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

}