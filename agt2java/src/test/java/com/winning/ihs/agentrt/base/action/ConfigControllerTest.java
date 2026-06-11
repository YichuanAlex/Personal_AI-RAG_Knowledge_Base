package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.base.model.Result;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ConfigController 测试 — 对齐 TS apihub segment: config.
 *
 * TS apihub 对应:
 * - config.get        → GET /config ✅
 * - config.update     → PATCH /config ✅ (Java 仅支持 defaultAgent + defaultModel)
 * - config.providers  → GET /config/providers ❌ (Java 缺失)
 */
class ConfigControllerTest {

    private ConfigController configController;
    private String originalDefaultAgent;
    private String originalDefaultModel;

    @BeforeEach
    void setUp() {
        configController = new ConfigController();
        // 保存原始值以便恢复
        originalDefaultAgent = AgentRTProp.INSTANCE.getDefaultAgent();
        originalDefaultModel = AgentRTProp.INSTANCE.getModel();
    }

    @AfterEach
    void tearDown() {
        // 恢复原始配置值
        AgentRTProp.INSTANCE.setDefaultAgent(originalDefaultAgent);
        AgentRTProp.INSTANCE.setModel(originalDefaultModel);
    }

    // ===== 对齐 TS config.get =====

    @Nested
    class GetConfig {

        @Test
        void shouldReturnAllRequiredConfigFields() {
            Result<Map<String, Object>> result = configController.getConfig();

            assertThat(result.getCode()).isEqualTo(200);

            Map<String, Object> data = result.getData();
            // 对齐 TS apihub config.json: 验证核心配置字段存在
            assertThat(data).containsKey("defaultAgent");
            assertThat(data).containsKey("defaultModel");
            assertThat(data).containsKey("smallModel");
            assertThat(data).containsKey("enabledProviders");
            assertThat(data).containsKey("memoryEnabled");
            assertThat(data).containsKey("compactionAuto");
            assertThat(data).containsKey("deploymentMode");
            assertThat(data).containsKey("ui");

            // 验证 ui.timeline 子结构
            Map<String, Object> ui = (Map<String, Object>) data.get("ui");
            assertThat(ui).containsKey("timeline");
            Map<String, Object> timeline = (Map<String, Object>) ui.get("timeline");
            assertThat(timeline).containsKey("expandShellTools");
            assertThat(timeline).containsKey("expandEditTools");
            assertThat(timeline).containsKey("showReasoningSummary");
            assertThat(timeline).containsKey("reasoningDisplay");
        }

        @Test
        void shouldReturnStringValuesForModelFields() {
            Result<Map<String, Object>> result = configController.getConfig();

            assertThat(result.getData().get("defaultModel")).isInstanceOf(String.class);
            assertThat(result.getData().get("smallModel")).isInstanceOf(String.class);
        }

        @Test
        void shouldReturnBooleanValuesForFeatureFlags() {
            Result<Map<String, Object>> result = configController.getConfig();

            assertThat(result.getData().get("memoryEnabled")).isInstanceOf(Boolean.class);
            assertThat(result.getData().get("compactionAuto")).isInstanceOf(Boolean.class);
        }
    }

    // ===== 对齐 TS config.update =====

    @Nested
    class UpdateConfig {

        @Test
        void shouldUpdateDefaultAgent() {
            Map<String, Object> update = Map.of("defaultAgent", "test-agent-updated");
            Result<Void> result = configController.updateConfig(update);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(AgentRTProp.INSTANCE.getDefaultAgent()).isEqualTo("test-agent-updated");
        }

        @Test
        void shouldUpdateDefaultModel() {
            Map<String, Object> update = Map.of("defaultModel", "wxp-dashscope/glm-5");
            Result<Void> result = configController.updateConfig(update);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(AgentRTProp.INSTANCE.getModel()).isEqualTo("wxp-dashscope/glm-5");
        }

        @Test
        void shouldUpdateBothAgentAndModel() {
            Map<String, Object> update = Map.of(
                    "defaultAgent", "dual-update-agent",
                    "defaultModel", "dual-update-model"
            );
            Result<Void> result = configController.updateConfig(update);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(AgentRTProp.INSTANCE.getDefaultAgent()).isEqualTo("dual-update-agent");
            assertThat(AgentRTProp.INSTANCE.getModel()).isEqualTo("dual-update-model");
        }

        @Test
        void shouldIgnoreUnsupportedConfigFields() {
            // TS apihub config.update 支持大量字段，Java 仅支持 defaultAgent/defaultModel
            Map<String, Object> update = Map.of(
                    "logLevel", "debug",
                    "theme", "dark"
            );
            Result<Void> result = configController.updateConfig(update);

            assertThat(result.getCode()).isEqualTo(200);
            // 不支持的字段不应改变现有配置
            assertThat(AgentRTProp.INSTANCE.getDefaultAgent()).isEqualTo(originalDefaultAgent);
        }

        @Test
        void shouldNotModifyOtherFieldsWhenUpdatingAgent() {
            Map<String, Object> update = Map.of("defaultAgent", "only-agent-update");
            configController.updateConfig(update);

            // model 不应被改变
            assertThat(AgentRTProp.INSTANCE.getModel()).isEqualTo(originalDefaultModel);
        }
    }

    // ===== TS apihub 覆盖矩阵 =====
    // config.get       → ✅ 完整覆盖
    // config.update    → ⚠️ 部分覆盖 (Java 仅支持 defaultAgent/defaultModel，
    //                     TS 支持 theme/keybinds/logLevel/server/datasources/storage/
    //                     skills/agent/provider/mcp/formatter/lsp/permission/tools/
    //                     enterprise/deployment/memory/compaction/experimental)
    // config.providers → ❌ Java 缺失 (GET /config/providers 路由不存在)
}