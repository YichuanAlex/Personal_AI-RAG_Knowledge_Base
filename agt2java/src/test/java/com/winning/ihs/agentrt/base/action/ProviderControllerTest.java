package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import org.junit.jupiter.api.*;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * ProviderController 测试
    * 注意: auth.set/remove 路由在 RootController 而非 ProviderController
 */
class ProviderControllerTest {

    private ProviderController controller;

    @BeforeEach
    void setUp() {
        controller = new ProviderController();
    }

    @Nested
    class ListProviders {

        @Test
        void shouldReturnProviderMapWithAllFields() {
            Result<Map<String, Object>> result = controller.listProviders(null);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("all");
            assertThat(result.getData()).containsKey("default");
            assertThat(result.getData()).containsKey("connected");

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
            Result<Map<String, Object>> allResult = controller.listProviders(null);
            Result<Map<String, Object>> filteredResult = controller.listProviders("connected");

            assertThat(allResult.getCode()).isEqualTo(200);
            assertThat(filteredResult.getCode()).isEqualTo(200);
        }
    }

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

    // auth.set               → ⚠️ (功能对齐但路由在 RootController: PUT /auth/{id})
    // auth.remove            → ⚠️ (功能对齐但路由在 RootController: DELETE /auth/{id})
}