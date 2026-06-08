package com.winning.ihs.agentrt.core.agents;

import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * 子智能体配置测试 — 验证 P0-1 嵌套深度控制
    * 验证:
    * 1. GeneralAgent / ExploreAgent 的 maxDepth = 0（不可再委派）
    * 2. BuildAgent / PlanAgent 的 maxDepth = null（无限制）
    * 3. 通过 builder 自定义 maxDepth 的行为
 */
class SubagentConfigTest {

    @BeforeEach
    void initRegistry() {
        AgentRegistry.init();
    }

    @Nested
    class MaxDepthDefaults {

        @Test
        void generalAgentHasMaxDepthZero() {
            AgentInfo general = AgentRegistry.get("general");
            assertThat(general).isNotNull();
            assertThat(general.getMaxDepth())
                    .as("GeneralAgent 不可再委派子智能体")
                    .isEqualTo(0);
        }

        @Test
        void exploreAgentHasMaxDepthZero() {
            AgentInfo explore = AgentRegistry.get("explore");
            assertThat(explore).isNotNull();
            assertThat(explore.getMaxDepth())
                    .as("ExploreAgent 不可再委派子智能体")
                    .isEqualTo(0);
        }

        @Test
        void buildAgentHasNullMaxDepth() {
            AgentInfo build = AgentRegistry.get("build");
            assertThat(build).isNotNull();
            assertThat(build.getMaxDepth())
                    .as("BuildAgent 无嵌套深度限制")
                    .isNull();
        }

        @Test
        void planAgentHasNullMaxDepth() {
            AgentInfo plan = AgentRegistry.get("plan");
            assertThat(plan).isNotNull();
            assertThat(plan.getMaxDepth())
                    .as("PlanAgent 无嵌套深度限制")
                    .isNull();
        }

        @Test
        void askAgentHasNullMaxDepth() {
            AgentInfo ask = AgentRegistry.get("ask");
            assertThat(ask).isNotNull();
            assertThat(ask.getMaxDepth())
                    .as("AskAgent 无嵌套深度限制")
                    .isNull();
        }
    }

    @Nested
    class MaxDepthBuilder {

        @Test
        void builderCanSetMaxDepth() {
            AgentInfo agent = AgentInfo.builder()
                    .name("custom")
                    .maxDepth(3)
                    .options(Map.of())
                    .build();
            assertThat(agent.getMaxDepth()).isEqualTo(3);
        }

        @Test
        void builderDefaultsMaxDepthToNull() {
            AgentInfo agent = AgentInfo.builder()
                    .name("default_depth")
                    .options(Map.of())
                    .build();
            assertThat(agent.getMaxDepth()).isNull();
        }

        @Test
        void builderCanSetMaxDepthToZero() {
            AgentInfo agent = AgentInfo.builder()
                    .name("no_delegation")
                    .maxDepth(0)
                    .options(Map.of())
                    .build();
            assertThat(agent.getMaxDepth()).isEqualTo(0);
        }
    }

    @Nested
    class DepthCheckLogic {

        @Test
        void depthZeroBlocksDelegation() {
            // 模拟 LoopSubtask 中的深度检查逻辑
            AgentInfo agent = AgentRegistry.get("general"); // maxDepth=0
            int currentDepth = 1; // 已经是一层子智能体

            assertThat(agent).isNotNull();
            assertThat(agent.getMaxDepth()).isNotNull();

            boolean shouldBlock = agent.getMaxDepth() != null && currentDepth > agent.getMaxDepth();
            assertThat(shouldBlock)
                    .as("depth=1 超过 maxDepth=0，应阻止委派")
                    .isTrue();
        }

        @Test
        void unlimitedDepthAllowsDelegation() {
            AgentInfo agent = AgentRegistry.get("build"); // maxDepth=null
            int currentDepth = 5;

            assertThat(agent).isNotNull();
            boolean shouldBlock = agent.getMaxDepth() != null && currentDepth > agent.getMaxDepth();
            assertThat(shouldBlock)
                    .as("maxDepth=null 表示无限制，不应阻止委派")
                    .isFalse();
        }
    }
}
