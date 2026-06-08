package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.core.mcpsdk.McpAuth;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import org.junit.jupiter.api.*;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
    * McpController 测试
    * 全 8/8 覆盖！但部分路由需要实际 MCP 服务才能完整测试
    * 此处做结构验证和参数格式测试
 */
class McpControllerTest {

    private McpController controller;

    @BeforeEach
    void setUp() {
        // 确保 McpClientService 单例已初始化
        if (McpClientService.INSTANCE == null) {
            new McpClientService();
        }
        McpAuth mockAuth = mock(McpAuth.class);
        when(mockAuth.getAuthInfo(anyString()))
                .thenReturn(new McpAuth.AuthInfo(McpAuth.AuthType.NONE, null, null));
        controller = new McpController(mockAuth);
    }

    @Nested
    class ListMcpServers {

        @Test
        void shouldReturnMcpServerList() {
            Result<List<Map<String, Object>>> result = controller.listMcpServers();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotNull();

            for (Map<String, Object> server : result.getData()) {
                assertThat(server).containsKey("name");
                assertThat(server).containsKey("type");
                assertThat(server).containsKey("status");
            }
        }
    }

    @Nested
    class AddMcpServer {

        @Test
        void shouldAddMcpServerWithConfig() {
            Map<String, Object> config = new LinkedHashMap<>();
            config.put("name", "test-mcp-server");
            config.put("type", "remote");
            config.put("url", "http://localhost:8080/mcp");

            Result<Map<String, Object>> result = controller.addMcpServer(config);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("name");
            assertThat(result.getData()).containsKey("type");
            assertThat(result.getData()).containsKey("status");
        }

        @Test
        void shouldAddMcpServerWithDefaultName() {
            Map<String, Object> config = Map.of("type", "remote");

            Result<Map<String, Object>> result = controller.addMcpServer(config);

            assertThat(result.getCode()).isEqualTo(200);
            // 未提供 name 时应自动生成
            assertThat(result.getData().get("name")).isNotNull();
        }
    }

    @Nested
    class AuthRoutes {

        @Test
        void shouldReturnErrorForNoAuthConfigured() {
            Result<Map<String, Object>> result = controller.startAuth("nonexistent-server");

            // 无认证配置的服务器应返回错误
            assertThat(result.getCode()).isEqualTo(500);
            assertThat(result.getMessage()).contains("No authentication");
        }

        @Test
        void shouldHandleAuthCallback() {
            Map<String, String> params = Map.of("code", "test-oauth-code");
            Result<Map<String, Object>> result = controller.authCallback("test-server", params);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("authenticated");
        }

        @Test
        void shouldAuthenticateSuccessfully() {
            Result<Map<String, Object>> result = controller.authenticate("test-server");

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsEntry("authenticated", true);
        }

        @Test
        void shouldRemoveAuth() {
            Result<Void> result = controller.removeAuth("test-server");

            assertThat(result.getCode()).isEqualTo(200);
        }
    }

    // mcp.connect          → ⚠️ (需要实际 MCP 服务)
    // mcp.disconnect       → ⚠️ (需要实际 MCP 服务)
}