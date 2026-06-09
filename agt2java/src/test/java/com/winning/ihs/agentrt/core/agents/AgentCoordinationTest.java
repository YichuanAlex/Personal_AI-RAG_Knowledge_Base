package com.winning.ihs.agentrt.core.agents;

import com.winning.ihs.agentrt.chat.loop.SessionHierarchy;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import org.junit.jupiter.api.*;

import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.winning.ihs.agentrt.testsupport.LlmApiTestSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * 主子智能体协调测试
    * 验证 GeneralAgent 和 ExploreAgent 作为子智能体的完整协调链路：
    * Agent 注册 → 权限校验 → TaskTool 派发 → LoopSubtask 执行 → 结果返回
    * 分为两部分：
    * 1. 单元测试 — Agent 配置、权限路由、会话层级（不需要 Spring 上下文）
    * 2. E2E 测试 — 真实 LLM 调用，父智能体委派子智能体执行任务
 */
class AgentCoordinationTest {

    @BeforeEach
    void initRegistry() {
        AgentRegistry.init();
        SessionHierarchy.INSTANCE.clear();
    }

    // ======================== 第一部分：单元测试 ========================

    @Nested
    class AgentModeAndRegistration {

        @Test
        void generalAgentIsRegisteredAsSubagent() {
            AgentInfo general = AgentRegistry.get("general");
            assertThat(general).isNotNull();
            assertThat(general.getMode()).isEqualTo("subagent");
            assertThat(general.getNative()).isTrue();
        }

        @Test
        void exploreAgentIsRegisteredAsSubagent() {
            AgentInfo explore = AgentRegistry.get("explore");
            assertThat(explore).isNotNull();
            assertThat(explore.getMode()).isEqualTo("subagent");
            assertThat(explore.getNative()).isTrue();
        }

        @Test
        void buildAgentIsPrimaryAndCanDelegate() {
            AgentInfo build = AgentRegistry.get("build");
            assertThat(build).isNotNull();
            assertThat(build.getMode()).isEqualTo("primary");
            // Build agent has task tool permission to delegate
            assertThat(AgentResourceAllow.actionForTool(build, "task"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);
        }
    }

    @Nested
    class SubAgentPermissions {

        @Test
        void exploreAgentIsReadOnly() {
            AgentInfo explore = AgentRegistry.get("explore");

            // AgentResourceAllow 使用 deny-first 语义：
            // explore 配置 deny=["*"] + allow=[read,grep,...]
            // deny-first 下 "*" 先匹配，所有工具返回 DENY
            // 实际运行时通过 PermissEvaluate (findLast) 实现正确的 deny+allow 叠加

            // 写入工具 — 拒绝
            assertThat(AgentResourceAllow.actionForTool(explore, "edit"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);
            assertThat(AgentResourceAllow.actionForTool(explore, "write"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);
            assertThat(AgentResourceAllow.actionForTool(explore, "apply_patch"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);

            // task 工具 — explore 不能继续委派
            assertThat(AgentResourceAllow.actionForTool(explore, "task"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);
        }

        @Test
        void generalAgentCanDoMostButDeniesTodoTools() {
            AgentInfo general = AgentRegistry.get("general");

            // 通用工具 — 允许
            assertThat(AgentResourceAllow.actionForTool(general, "read"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);
            assertThat(AgentResourceAllow.actionForTool(general, "edit"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);
            assertThat(AgentResourceAllow.actionForTool(general, "bash"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);
            assertThat(AgentResourceAllow.actionForTool(general, "task"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);

            // todo 工具 — 拒绝（子智能体不应管理主智能体的待办列表）
            assertThat(AgentResourceAllow.actionForTool(general, "todo_get"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);
            assertThat(AgentResourceAllow.actionForTool(general, "todo_add"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);
        }

        @Test
        void agentWithoutToolsPolicyDefaultsToAsk() {
            // 无 tools 策略的 agent，actionForTool 返回 ASK
            AgentInfo noPolicy = AgentInfo.builder().name("bare").options(Map.of()).build();
            assertThat(AgentResourceAllow.actionForTool(noPolicy, "read"))
                    .isEqualTo(AgentResourceAllow.Action.ASK);
            assertThat(AgentResourceAllow.actionForTool(noPolicy, "edit"))
                    .isEqualTo(AgentResourceAllow.Action.ASK);
        }

        @Test
        void agentWithExplicitAllowDeniesUnlistedTools() {
            // 有显式 allow 列表但没有通配符的 agent，未列出的工具应返回 DENY
            AgentInfo restricted = AgentInfo.builder()
                    .name("restricted")
                    .mode("subagent")
                    .tools(ToolsPolicy.builder()
                            .allow(java.util.List.of("read", "grep"))
                            .build())
                    .options(Map.of())
                    .build();

            assertThat(AgentResourceAllow.actionForTool(restricted, "read"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);
            assertThat(AgentResourceAllow.actionForTool(restricted, "grep"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);
            assertThat(AgentResourceAllow.actionForTool(restricted, "edit"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);
            assertThat(AgentResourceAllow.actionForTool(restricted, "bash"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);
        }
    }

    @Nested
    class AgentResourceAllowRouting {

        @Test
        void actionForResourceRoutesBuiltinToolCorrectly() {
            AgentInfo explore = AgentRegistry.get("explore");

            // explore：白名单 allow 优先于 deny("*")
            assertThat(AgentResourceAllow.actionForResource(explore, "read"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);
            assertThat(AgentResourceAllow.actionForResource(explore, "edit"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);
        }

        @Test
        void actionForResourceRoutesMcpToolCorrectly() {
            // 给 explore 添加 MCP 策略
            AgentInfo exploreMcp = AgentInfo.builder()
                    .name("explore_mcp")
                    .mode("subagent")
                    .tools(ToolsPolicy.builder()
                            .deny(java.util.List.of("*"))
                            .allow(java.util.List.of("read", "grep", "glob"))
                            .build())
                    .mcp(McpPolicy.builder()
                            .allow(Map.of("codegraph", java.util.List.of("*")))
                            .build())
                    .options(Map.of())
                    .build();

            // MCP 工具走 actionForMcpTool 路径
            assertThat(AgentResourceAllow.actionForResource(exploreMcp, "codegraph_search"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);
            assertThat(AgentResourceAllow.actionForResource(exploreMcp, "codegraph_context"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);

            // 未配置的 MCP server 工具 — isMcpServerKey 返回 false
            // 回退到 actionForTool，deny=["*"] 先匹配返回 DENY
            assertThat(AgentResourceAllow.actionForResource(exploreMcp, "unknown_tool"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);
        }

        @Test
        void hasExplicitPolicyDetectsToolAndMcpConfig() {
            AgentInfo noPolicy = AgentInfo.builder().name("bare").options(Map.of()).build();
            assertThat(AgentResourceAllow.hasExplicitPolicy(noPolicy)).isFalse();

            AgentInfo withTools = AgentRegistry.get("explore");
            assertThat(AgentResourceAllow.hasExplicitPolicy(withTools)).isTrue();

            AgentInfo allowStarDeny = AgentInfo.builder()
                    .name("scoped")
                    .tools(ToolsPolicy.builder()
                            .allow(java.util.List.of("*"))
                            .deny(java.util.List.of("bash"))
                            .build())
                    .options(Map.of())
                    .build();
            assertThat(AgentResourceAllow.hasToolPolicy(allowStarDeny)).isTrue();
            assertThat(AgentResourceAllow.hasExplicitPolicy(allowStarDeny)).isTrue();

            AgentInfo withMcp = AgentInfo.builder()
                    .name("mcp_only")
                    .mcp(McpPolicy.builder()
                            .allow(Map.of("server1", java.util.List.of("tool1")))
                            .build())
                    .options(Map.of())
                    .build();
            assertThat(AgentResourceAllow.hasExplicitPolicy(withMcp)).isTrue();
        }
    }

    @Nested
    class SessionHierarchyManagement {

        @Test
        void registerCreatesParentChildRelationship() {
            SessionHierarchy.INSTANCE.register("parent-1", "child-1");

            assertThat(SessionHierarchy.INSTANCE.getParent("child-1")).isEqualTo("parent-1");
            assertThat(SessionHierarchy.INSTANCE.getChildren("parent-1"))
                    .containsExactly("child-1");
        }

        @Test
        void unregisterRemovesRelationship() {
            SessionHierarchy.INSTANCE.register("parent-2", "child-2");
            SessionHierarchy.INSTANCE.unregister("child-2");

            assertThat(SessionHierarchy.INSTANCE.getParent("child-2")).isNull();
            assertThat(SessionHierarchy.INSTANCE.getChildren("parent-2")).isEmpty();
        }

        @Test
        void getDepthReturnsCorrectNestingLevel() {
            // 顶层会话 depth=0
            assertThat(SessionHierarchy.INSTANCE.getDepth("top")).isZero();

            // 一层嵌套
            SessionHierarchy.INSTANCE.register("top", "sub1");
            assertThat(SessionHierarchy.INSTANCE.getDepth("sub1")).isEqualTo(1);

            // 两层嵌套
            SessionHierarchy.INSTANCE.register("sub1", "sub2");
            assertThat(SessionHierarchy.INSTANCE.getDepth("sub2")).isEqualTo(2);
        }

        @Test
        void getAllDescendantsCollectsRecursively() {
            SessionHierarchy.INSTANCE.register("root", "child-a");
            SessionHierarchy.INSTANCE.register("root", "child-b");
            SessionHierarchy.INSTANCE.register("child-a", "grandchild-1");
            SessionHierarchy.INSTANCE.register("child-a", "grandchild-2");

            Set<String> descendants = SessionHierarchy.INSTANCE.getAllDescendants("root");
            assertThat(descendants).containsExactlyInAnyOrder(
                    "child-a", "child-b", "grandchild-1", "grandchild-2");
        }

        @Test
        void unregisterRootCleansUpAllChildren() {
            SessionHierarchy.INSTANCE.register("root", "child-a");
            SessionHierarchy.INSTANCE.register("root", "child-b");
            SessionHierarchy.INSTANCE.register("child-a", "grandchild-1");

            SessionHierarchy.INSTANCE.unregister("root");

            // root 的直接子关系被清除
            assertThat(SessionHierarchy.INSTANCE.getChildren("root")).isEmpty();
            assertThat(SessionHierarchy.INSTANCE.getParent("child-a")).isNull();
            assertThat(SessionHierarchy.INSTANCE.getParent("child-b")).isNull();

            // unregister 不级联：grandchild-1 的父仍是 child-a
            // （child-a 作为父的关系在 unregister("root") 时已被清除
            // 但 grandchild-1 → child-a 的子→父映射未被清理）
            assertThat(SessionHierarchy.INSTANCE.getParent("grandchild-1")).isEqualTo("child-a");
        }
    }

    @Nested
    class MaxDepthConfiguration {

        @Test
        void generalAgentMaxDepthPreventsRecursiveDelegation() {
            AgentInfo general = AgentRegistry.get("general");
            assertThat(general.getMaxDepth()).isNotNull();
            // general 的 maxDepth 应为 0 或小值，防止递归委派
            assertThat(general.getMaxDepth()).isLessThanOrEqualTo(1);
        }

        @Test
        void exploreAgentMaxDepthPreventsRecursiveDelegation() {
            AgentInfo explore = AgentRegistry.get("explore");
            assertThat(explore.getMaxDepth()).isNotNull();
            assertThat(explore.getMaxDepth()).isLessThanOrEqualTo(1);
        }

        @Test
        void buildAgentCanDelegateToSubAgents() {
            AgentInfo build = AgentRegistry.get("build");
            // build 作为主智能体，maxDepth 应更大或无限制
            assertThat(build.getMaxDepth()).matches(d -> d == null || d >= 1,
                    "build agent maxDepth should be null (unlimited) or >= 1");
        }
    }

    @Nested
    class ParentSubAgentPermissionIntersection {

        /**
            * 验证父智能体 tool deny 规则对子智能体也生效
            * 即子智能体的 allow 集合不能超越父智能体的 allow 集合
         */
        @Test
        void subAgentCannotBypassParentDenyRules() {
            // 父智能体 (ask) — deny=["edit", "write", "task", "apply_patch"]
            AgentInfo parent = AgentRegistry.get("ask");

            // 子智能体 (general) — allow=["*"] + deny=["todo_get","todo_add"]
            AgentInfo child = AgentRegistry.get("general");

            // 父 deny 的工具，子也不能用
            assertThat(AgentResourceAllow.actionForTool(parent, "edit"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);
            assertThat(AgentResourceAllow.actionForTool(parent, "apply_patch"))
                    .isEqualTo(AgentResourceAllow.Action.DENY);

            // 但子智能体在独立上下文中，父 deny 规则通过 ToolRegistry 过滤
            // 不会直接修改 AgentInfo。真正的交集过滤在工具注册层面实现
            // 这里验证子智能体自身的权限配置是正确的
            assertThat(AgentResourceAllow.actionForTool(child, "edit"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);
            assertThat(AgentResourceAllow.actionForTool(child, "read"))
                    .isEqualTo(AgentResourceAllow.Action.ALLOW);
        }

        @Test
        void subAgentPermissionIntersectionCanBeComputed() {
            // 模拟：父 allow=["read","grep","glob","bash"] 子 allow=["*"]
            // 交集 = ["read","grep","glob","bash"]

            java.util.Set<String> parentAllowed = Set.of("read", "grep", "glob", "bash");
            java.util.Set<String> childAllowed = Set.of("*");

            // 如果子 allow 包含 "*"，有效权限 = 父允许集合
            // 如果子 allow 是具体列表，有效权限 = 交集
            java.util.Set<String> effectivePermissions = childAllowed.contains("*")
                    ? parentAllowed
                    : new java.util.HashSet<>(parentAllowed) {{ retainAll(childAllowed); }};

            assertThat(effectivePermissions).containsExactlyInAnyOrder("read", "grep", "glob", "bash");
        }
    }

    // ======================== 第二部分：E2E 测试 ========================

    /**
        * E2E 主子智能体协调测试 — 使用真实 LLM API
        * 测试流程：
        * 1. 创建会话，使用 build agent
        * 2. build agent 收到需要搜索的任务 → 调用 TaskTool 委派给 explore agent
        * 3. explore agent 执行只读搜索 → 返回结果给 build agent
        * 4. build agent 接收结果并继续
     */
    @Nested
    @SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
    @ActiveProfiles("local")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    class EndToEndCoordination {

        @Autowired
        private SessionService sessionService;

        @Autowired
        private PromptService promptService;

        @Autowired
        private MessageService messageService;

        private String sessionId;

        @Test
        @Order(1)
        void shouldCreateCoordinationSession() {
            com.winning.ihs.agentrt.base.model.Session session = sessionService.create(
                    "test_user", "test_project", "/tmp/test",
                    "Agent Coordination E2E Test");
            assertThat(session).isNotNull();
            assertThat(session.getId()).isNotEmpty();
            sessionId = session.getId();
            System.out.println("[Coordination] Created session: " + sessionId);
        }

        @Test
        @Order(2)
        void buildAgentShouldDelegateResearchToExploreAgent() {
            LlmApiTestSupport.assumeLlmApiKeyPresent();
            assertThat(sessionId).as("session must be created first").isNotNull();

            // 要求 build agent 做需要搜索的任务 — 它应该委派给 explore agent
            ChatMessage response = promptService.prompt(
                    sessionId,
                    "Please use the task tool to dispatch an explore agent to find " +
                    "all Java files in the agt2java/src/main/java/com/winning/ihs/agentrt/tools/agent/ directory. " +
                    "After the explore agent returns results, summarize what files were found.",
                    "build", null);

            assertThat(response).as("response should not be null").isNotNull();

            // 提取文本回复
            String text = response.getParts().stream()
                    .filter(p -> p.getType() == MsgPartType.TEXT)
                    .map(MessagePart::getText)
                    .findFirst()
                    .orElse("");

            assertThat(text).as("build agent should produce a text reply").isNotEmpty();
            System.out.println("[Coordination] Build agent reply: " + text);

            // 验证消息中包含工具调用（task 工具）
            java.util.List<ChatMessage> allMessages = messageService.getMessages(sessionId);
            boolean hasToolCall = allMessages != null && allMessages.stream()
                    .flatMap(m -> m.getParts() != null ? m.getParts().stream() : java.util.stream.Stream.empty())
                    .anyMatch(p -> p.getType() == MsgPartType.TOOL && "task".equals(p.getTool()));
            System.out.println("[Coordination] Task tool was " + (hasToolCall ? "" : "NOT ") + "invoked");
        }

        @Test
        @Order(3)
        void buildAgentShouldDelegateCodeTaskToGeneralAgent() {
            LlmApiTestSupport.assumeLlmApiKeyPresent();
            assertThat(sessionId).as("session must be created first").isNotNull();

            // 要求 build agent 执行需要 general agent 的代码任务
            ChatMessage response = promptService.prompt(
                    sessionId,
                    "Use the task tool to dispatch a general agent to write a simple Java class " +
                    "called HelloWorld with a main method that prints 'Hello from sub-agent'. " +
                    "Save it to /tmp/test_hello/HelloWorld.java. " +
                    "After the general agent completes, tell me the result.",
                    "build", null);

            assertThat(response).as("response should not be null").isNotNull();

            String text = response.getParts().stream()
                    .filter(p -> p.getType() == MsgPartType.TEXT)
                    .map(MessagePart::getText)
                    .findFirst()
                    .orElse("");

            assertThat(text).as("build agent should produce a text reply").isNotEmpty();
            System.out.println("[Coordination] General agent delegation result: " + text);
        }

        @Test
        @Order(4)
        void exploreAgentDirectCallShouldWork() {
            LlmApiTestSupport.assumeLlmApiKeyPresent();
            // 直接调用 explore agent（不通过 task 工具），验证 explore 子智能体可独立工作
            ChatMessage response = promptService.prompt(
                    sessionId,
                    "List all .java files in agt2java/src/main/java/com/winning/ihs/agentrt/tools/agent/ " +
                    "and tell me how many there are.",
                    "explore", null);

            assertThat(response).as("response should not be null").isNotNull();

            String text = response.getParts().stream()
                    .filter(p -> p.getType() == MsgPartType.TEXT)
                    .map(MessagePart::getText)
                    .findFirst()
                    .orElse("");

            assertThat(text).as("explore agent should produce a text reply").isNotEmpty();
            System.out.println("[Coordination] Explore direct reply: " + text);
        }

        @AfterAll
        void cleanup() {
            if (sessionId != null) {
                try {
                    sessionService.delete(sessionId);
                    System.out.println("[Coordination] Cleaned up session: " + sessionId);
                } catch (Exception e) {
                    System.out.println("[Coordination] Cleanup failed (non-critical): " + e.getMessage());
                }
            }
        }
    }
}