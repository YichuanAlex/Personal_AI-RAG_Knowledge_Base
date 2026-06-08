package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import org.junit.jupiter.api.*;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * RootController 测试 — health / version / ping / command 列表
    * 其他端点（vcs/path/dispose/auth/log/formatter/lsp）已移至
    * RuntimeController、SystemController 等独立 Controller 测试
 */
class RootControllerTest {

    private RootController rootController;

    @BeforeEach
    void setUp() {
        rootController = new RootController();
    }

    @Nested
    class HealthRoutes {

        @Test
        void shouldReturnHealthInfoWithRequiredFields() {
            Result<Map<String, Object>> result = rootController.health();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("status");
            assertThat(result.getData().get("status")).isEqualTo("UP");
            assertThat(result.getData()).containsKey("uptime");
        }
    }

    @Nested
    class VersionRoutes {

        @Test
        void shouldReturnVersionInfo() {
            Result<Map<String, String>> result = rootController.version();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("version");
            assertThat(result.getData()).containsKey("name");
        }
    }

    @Nested
    class PingRoutes {

        @Test
        void shouldReturnPong() {
            Result<String> result = rootController.ping();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isEqualTo("pong");
        }
    }

    @Nested
    class CommandRoutes {

        @Test
        void shouldReturnDefaultCommandList() {
            Result<List<Map<String, Object>>> result = rootController.listCommands();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotEmpty();

            List<String> commandNames = result.getData().stream()
                    .map(c -> (String) c.get("name"))
                    .toList();
            assertThat(commandNames).contains("message", "prompt_async", "command", "shell");

            for (Map<String, Object> cmd : result.getData()) {
                assertThat(cmd).containsKey("name");
                assertThat(cmd).containsKey("description");
            }
        }
    }
}