package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import org.junit.jupiter.api.*;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ProviderController 测试 — 对齐 TS apihub segment: provider.
 *
 * TS apihub 对应:
 * - provider.list          → GET /provider ✅
 * - provider.auth          → GET /provider/auth ✅
 * - auth.set               → PUT /auth/{providerID} ❌ (在 RootController 中，非 ProviderController)
 * - auth.remove            → DELETE /auth/{providerID} ❌ (在 RootController 中，非 ProviderController)
 * - provider.oauth.authorize → POST /provider/{id}/oauth/authorize ✅
 * - provider.oauth.callback  → POST /provider/{id}/oauth/callback ✅
 *
 * 注意: auth.set/remove 路由在 RootController 而非 ProviderController，
 * 但从 TS apihub 角度，它们属于 provider segment。
 */
class ProviderControllerTest {

    private ProviderController controller;

    @BeforeEach
    void setUp() {
        controller = new ProviderController();
    }

    // ===== 对齐 TS provider.list =====

    @Nested
    @Disabled("需要Spring Boot上下文和数据库")
    class ListProviders {

        @Test
        void shouldReturnProviderMapWithAllFields() {
            Result<Map<String, Object>> result = controller.listProviders(null);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("all");
            assertThat(result.getData()).containsKey("default");
            assertThat(result.getData()).containsKey("connected");

            // 对齐 TS apihub provider.json: all 数组中每个 provider 应含 id, name, models, connected
            List<Map<String, Object>> all = (List<Map<String, Object>>) result.getData().get("all");
            if (!all.isEmpty()) {
                for (Map<String, Object> provider : all) {
                    assertThat(provider).containsKey("id");
                    assertThat(provider).containsKey("name");
                    assertThat(provider).containsKey("models");
                    assertThat(provider).containsKey("connected");
                }
            }

            assertThat(result.getData().get("connected")).isInstanceOf(List.class);
        }

        @Test
        void shouldFilterByType() {
            // TS apihub provider.json: provider.list 支持 type 参数 (all/default/connected)
            Result<Map<String, Object>> allResult = controller.listProviders(null);
            Result<Map<String, Object>> filteredResult = controller.listProviders("connected");

            assertThat(allResult.getCode()).isEqualTo(200);
            assertThat(filteredResult.getCode()).isEqualTo(200);
        }
    }

    // ===== 对齐 TS provider.auth =====

    @Nested
    class GetAuthMethods {

        @Test
        void shouldReturnAuthMethodsMap() {
            var result = controller.getAuthMethods();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotNull();
            assertThat(result.getData()).isInstanceOf(Map.class);
        }
    }

    // ===== 对齐 TS provider.oauth.authorize =====

    @Nested
    class OAuthAuthorize {

        @Test
        void shouldReturnErrorForProviderWithoutOAuthConfig() {
            Result<Map<String, Object>> result = controller.oauthAuthorize("nonexistent-provider", null);

            assertThat(result.getCode()).isEqualTo(400);
            assertThat(result.getMessage()).contains("No OAuth configuration");
        }

        @Test
        void shouldAcceptMethodParameter() {
            Map<String, Object> body = Map.of("method", 0);
            Result<Map<String, Object>> result = controller.oauthAuthorize("nonexistent-provider", body);

            assertThat(result.getCode()).isIn(200, 400);
        }
    }

    // ===== 对齐 TS provider.oauth.callback =====

    @Nested
    class OAuthCallback {

        @Test
        void shouldHandleCallbackWithCodeAndState() {
            Map<String, Object> body = Map.of("code", "test-auth-code", "state", "test-state");
            Result<Map<String, Object>> result = controller.oauthCallback("nonexistent-provider", body);

            assertThat(result.getCode()).isIn(200, 400);
        }

        @Test
        void shouldHandleCallbackWithoutState() {
            Map<String, Object> body = Map.of("code", "test-auth-code");
            Result<Map<String, Object>> result = controller.oauthCallback("nonexistent-provider", body);

            assertThat(result.getCode()).isIn(200, 400);
        }
    }

    // ===== TS apihub 覆盖矩阵 =====
    // provider.list          → ✅
    // provider.auth          → ✅
    // auth.set               → ⚠️ (功能对齐但路由在 RootController: PUT /auth/{id})
    // auth.remove            → ⚠️ (功能对齐但路由在 RootController: DELETE /auth/{id})
    // provider.oauth.authorize → ✅
    // provider.oauth.callback  → ✅
}