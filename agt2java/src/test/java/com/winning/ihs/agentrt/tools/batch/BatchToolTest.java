package com.winning.ihs.agentrt.tools.batch;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentRegistry;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.asset.space.WorkspaceRef;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.tools.base.TaskTool;
import com.winning.ihs.agentrt.tools.file.ReadTool;
import com.winning.ihs.agentrt.tools.base.AgentToolRegistry;
import com.winning.ihs.agentrt.tools.a2ui.AskQuestionTool;
import com.winning.ihs.agentrt.tools.a2ui.AwaitSurfaceTool;
import com.winning.ihs.agentrt.tools.a2ui.DisplaySurfaceTool;
import com.winning.ihs.agentrt.tools.todo.TodoAddTool;
import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.tools.mcp.McpCallBridgeTool;
import com.winning.ihs.agentrt.tools.mcp.McpHelpGate;
import com.winning.ihs.agentrt.tools.mcp.McpHelpTool;
import com.winning.ihs.agentrt.tools.todo.TodoDelTool;
import com.winning.ihs.agentrt.tools.todo.TodoGetTool;
import com.winning.ihs.agentrt.tools.todo.TodoOrchestrateTool;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BatchToolTest {

    private BatchTool tool;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        tool = new BatchTool();
        ReadTool.INSTANCE = new ReadTool();
        AgentToolRegistry.resetForTests();
        AgentToolRegistry.setBuiltinTools(List.of(
                new BatchTool(),
                new TaskTool(),
                new TodoGetTool(),
                new TodoAddTool(),
                new TodoDelTool(),
                new TodoOrchestrateTool(),
                new AskQuestionTool(),
                new AwaitSurfaceTool(),
                new DisplaySurfaceTool()));
    }

    @AfterEach
    void tearDown() {
        AgentToolRegistry.resetForTests();
        RequestCtx.clear();
        InstanceContext.clear();
    }

    @Nested
    class ContextPropagation {

        private ChatService originalChatService;

        @BeforeEach
        void registerReadCallback() {
            originalChatService = ChatService.INSTANCE;
            ChatService chatService = mock(ChatService.class);
            ToolCallback readCallback = new ReadTool().toCallback();
            when(chatService.getBuiltinToolCallbacks()).thenReturn(List.of(readCallback));
            ChatService.INSTANCE = chatService;
        }

        @AfterEach
        void restoreChatService() {
            ChatService.INSTANCE = originalChatService;
        }

        @Test
        void batchReadUsesCapturedRequestContextOnWorkerThreads() throws Exception {
            Path materials = tempDir.resolve("avatar-a");
            Path sourceFile = materials.resolve("note.md");
            Files.createDirectories(materials);
            Files.writeString(sourceFile, "hello from batch");

            RequestCtx.setCurrent("s1", "user-1", null);
            RequestCtx.setDgSpaceRef(new WorkspaceRef(
                    WorkspaceRef.SpaceType.AGENT,
                    "coordinator",
                    materials,
                    "coordinator",
                    null,
                    null));
            InstanceContext.set(materials.toString());

            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[{"tool":"read","parameters":{"path":"%s"}}]}
                    """.formatted(sourceFile));

            assertThat(result).containsEntry("totalCalls", 1);
            assertThat(result).containsEntry("successes", 1);
            assertThat(result).containsEntry("failures", 0);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(results.get(0)).containsEntry("status", "success");
            assertThat(String.valueOf(results.get(0).get("result"))).contains("hello from batch");
            assertThat(results.get(0)).containsKey("durationMs");
            assertThat((Long) results.get(0).get("durationMs")).isGreaterThanOrEqualTo(0L);
        }

        @Test
        void doesNotLeakWorkerThreadsAcrossManyBatches() throws Exception {
            int before = Thread.activeCount();
            for (int i = 0; i < 30; i++) {
                tool.batch("""
                        {"tool_calls":[{"tool":"read","parameters":{"path":"/definitely/missing/file%d.txt"}}]}
                        """.formatted(i));
            }
            Thread.sleep(500);
            int after = Thread.activeCount();
            assertThat(after - before).isLessThan(20);
        }

        @Test
        void innerToolErrorIsCountedAsFailure() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[{"tool":"read","parameters":{"path":"/definitely/missing/file.txt"}}]}
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            assertThat(result).containsEntry("successes", 0);
            assertThat(result).containsEntry("failures", 1);
        }
    }

    /**
     * 使用会话 ses_e46358878e104239bcb414a579 中真实 batch read 载荷回归。
     * 来源：.run/data/part/msg_530608708341750/prt_*.json
     */
    @Nested
    class SessionReplay {

        private static final String SESSION_ID = "ses_e46358878e104239bcb414a579";
        private static final String USER_ID = "1776648119377593";
        private static final String WORKSPACE = "/Users/admin/Documents/agentrt/agentrt/agt2java";

        /** prt_ed0df1033001r0NeFm0bNh — 7 项 read，会话中 successes=7 但内层全为路径不可访问 */
        private static final String BATCH_7_READS = """
                {"tool_calls":[{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryStore.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryWorkspaceScope.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/rest/loader/RestSearchIndex.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/rest/loader/RestGoldenRegistry.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/sess/content/SessionTodo.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/chat/service/ChatService.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/PgMemoryStore.java"}}]}
                """;

        /** prt_ed0dfbec7001UkoQ1VVjqS — 5 项 read */
        private static final String BATCH_5_READS = """
                {"tool_calls":[{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/chat/loop/ToolCallExecutor.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/core/gurad/ToolGuardrail.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/core/interact/ResumeWorker.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/sess/content/ExecutionIntent.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/chat/loop/MainLoopRunner.java"}}]}
                """;

        private ChatService originalChatService;

        @BeforeEach
        void bindSessionLikeProduction() {
            originalChatService = ChatService.INSTANCE;
            ChatService chatService = mock(ChatService.class);
            ToolCallback readCallback = new ReadTool().toCallback();
            when(chatService.getBuiltinToolCallbacks()).thenReturn(List.of(readCallback));
            ChatService.INSTANCE = chatService;

            RequestCtx.setCurrent(SESSION_ID, USER_ID, null);
            InstanceContext.set(WORKSPACE);
            RequestCtx.captureSessionDirectory();
            AgentInfo build = AgentRegistry.get("build");
            DgspaceService.bindForAgent(build);
        }

        @AfterEach
        void restoreChatService() {
            ChatService.INSTANCE = originalChatService;
        }

        @Test
        void sessionBatch7ReadsAllSucceedWithContent() {
            Map<String, Object> result = tool.batch(BATCH_7_READS);
            assertThat(result).containsEntry("totalCalls", 7);
            assertThat(result).containsEntry("successes", 7);
            assertThat(result).containsEntry("failures", 0);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(results).hasSize(7);
            for (Map<String, Object> item : results) {
                assertThat(item).containsEntry("status", "success");
                String payload = String.valueOf(item.get("result"));
                assertThat(payload).doesNotContain("路径不可访问");
                assertThat(payload).contains("\"content\"");
            }
        }

        @Test
        void sessionBatch5ReadsAllSucceedWithContent() {
            Map<String, Object> result = tool.batch(BATCH_5_READS);
            assertThat(result).containsEntry("totalCalls", 5);
            assertThat(result).containsEntry("successes", 5);
            assertThat(result).containsEntry("failures", 0);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(results).hasSize(5);
            for (Map<String, Object> item : results) {
                assertThat(item).containsEntry("status", "success");
                String payload = String.valueOf(item.get("result"));
                assertThat(payload).doesNotContain("路径不可访问");
                assertThat(payload).contains("\"content\"");
            }
        }

        @Test
        void singleReadOnMainThreadAlsoSucceedsForSamePath() {
            String path = WORKSPACE + "/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryStore.java";
            Map<String, Object> direct = ReadTool.INSTANCE.read(path, null);
            assertThat(direct).containsKey("content");
            assertThat(direct).doesNotContainKey("error");
        }
    }

    @Nested
    class JsonParsing {

        @Test
        void emptyToolCallsReturnsError() {
            Map<String, Object> result = tool.batch("{\"tool_calls\": []}");
            assertThat(result).containsKey("error");
            assertThat(result).containsEntry("resultsProcessed", 0);
        }

        @Test
        void invalidJsonReturnsError() {
            Map<String, Object> result = tool.batch("not valid json {{{");
            assertThat(result).containsKey("error");
        }

        @Test
        void nullJsonReturnsError() {
            Map<String, Object> result = tool.batch(null);
            assertThat(result).containsKey("error");
        }

        @Test
        void missingToolCallsKeyReturnsError() {
            Map<String, Object> result = tool.batch("{\"something\": \"else\"}");
            assertThat(result).containsKey("error");
        }

        @Test
        void tooManyCallsReturnsError() {
            StringBuilder sb = new StringBuilder("{\"tool_calls\": [");
            for (int i = 0; i < 30; i++) {
                if (i > 0) sb.append(",");
                sb.append("{\"tool\": \"bash\", \"parameters\": {\"command\": \"echo ").append(i).append("\"}}");
            }
            sb.append("]}");

            Map<String, Object> result = tool.batch(sb.toString());
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Too many");
        }

        @Test
        void arrayRootFormatIsSupported() {
            Map<String, Object> result = tool.batch("""
                    [{"tool":"bash","parameters":{"command":"echo hi"}}]
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            assertThat(result).containsKey("results");
        }

        @Test
        void callsKeyFormatIsSupported() {
            Map<String, Object> result = tool.batch("""
                    {"calls":[{"name":"bash","args":{"command":"echo hi"}}]}
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            assertThat(result).containsKey("results");
        }

        @Test
        void nestedToolCallsWrapperIsSupported() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":{"tool_calls":[{"tool":"bash","parameters":{"command":"echo hi"}}]}}
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            assertThat(result).containsKey("results");
        }

        @Test
        void mapInputIsSupported() {
            Map<String, Object> payload = Map.of(
                    "tool_calls", Map.of(
                            "tool_calls", List.of(
                                    Map.of("tool", "bash", "parameters", Map.of("command", "echo hi"))
                            )
                    )
            );
            Map<String, Object> result = tool.batch(payload);
            assertThat(result).containsEntry("totalCalls", 1);
            assertThat(result).containsKey("results");
        }

        @Test
        void jsonNodeInputIsSupported() throws Exception {
            ObjectMapper mapper = new ObjectMapper();
            Object payload = mapper.readTree("""
                    {"tool_calls":{"tool_calls":[{"tool":"bash","parameters":{"command":"echo hi"}}]}}
                    """);
            Map<String, Object> result = tool.batch(payload);
            assertThat(result).containsEntry("totalCalls", 1);
            assertThat(result).containsKey("results");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void toolIdIsCorrect() {
            assertThat(BatchTool.TOOL_ID).isEqualTo("batch");
        }
    }

    @Nested
    class DenylistPolicy {

        @Test
        void todo_getIsRejectedInBatch() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[{"tool":"todo_get","parameters":{}}]}
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(results).hasSize(1);
            assertThat(results.get(0)).containsEntry("tool", "todo_get");
            assertThat(results.get(0)).containsEntry("status", "error");
            assertThat(String.valueOf(results.get(0).get("error"))).contains("not allowed in batch");
        }

        @Test
        void askQuestionIsRejectedInBatch() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[{"tool":"ask_question","parameters":{}}]}
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(results).hasSize(1);
            assertThat(results.get(0)).containsEntry("tool", "ask_question");
            assertThat(results.get(0)).containsEntry("status", "error");
            assertThat(String.valueOf(results.get(0).get("error"))).contains("not allowed in batch");
        }

        @Test
        void taskIsRejectedInBatchWithGuidance() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[{"tool":"task","parameters":{"description":"d","prompt":"p","subagent_type":"general"}}]}
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(results).hasSize(1);
            assertThat(results.get(0)).containsEntry("tool", "task");
            assertThat(results.get(0)).containsEntry("status", "error");
            String error = String.valueOf(results.get(0).get("error"));
            assertThat(error).contains("batch 不支持 task");
            assertThat(error).contains("同一轮");
        }

        @Test
        void writeIsNotRejectedByDenylist() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[{"tool":"write","parameters":{"path":"/tmp/batch-write-test.txt","content":"ok"}}]}
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(results).hasSize(1);
            assertThat(results.get(0)).containsEntry("tool", "write");
            assertThat(String.valueOf(results.get(0).get("error"))).doesNotContain("not allowed in batch");
        }

        @Test
        void applyPatchIsNotRejectedByDenylist() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[{"tool":"apply_patch","parameters":{"patchText":"*** Begin Patch\\n*** End Patch"}}]}
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(results.get(0)).containsEntry("tool", "apply_patch");
            assertThat(String.valueOf(results.get(0).get("error"))).doesNotContain("not allowed in batch");
        }

        @Test
        void patchAliasResolvesToApplyPatch() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[{"tool":"patch","parameters":{"patchText":"*** Begin Patch\\n*** End Patch"}}]}
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(results.get(0)).containsEntry("tool", "patch");
            assertThat(String.valueOf(results.get(0).get("error"))).doesNotContain("not allowed in batch");
        }

        @Test
        void multieditIsNotRejectedByDenylist() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[{"tool":"multiedit","parameters":{"edits":[]}}]}
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(results.get(0)).containsEntry("tool", "multiedit");
            assertThat(String.valueOf(results.get(0).get("error"))).doesNotContain("not allowed in batch");
        }

        @Test
        void rejectsConcurrentMutationOnSamePath() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[
                      {"tool":"write","parameters":{"path":"/tmp/batch-same.txt","content":"a"}},
                      {"tool":"edit","parameters":{"path":"/tmp/batch-same.txt","oldString":"a","newString":"b"}}
                    ]}
                    """);
            assertThat(result).containsKey("error");
            assertThat(String.valueOf(result.get("error"))).contains("Concurrent mutation on the same file path");
        }

        @Test
        void nestedBatchIsRejected() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[{"tool":"batch","parameters":{"tool_calls":[]}}]}
                    """);
            assertThat(result).containsEntry("totalCalls", 1);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(results.get(0)).containsEntry("tool", "batch");
            assertThat(results.get(0)).containsEntry("status", "error");
            assertThat(String.valueOf(results.get(0).get("error"))).contains("not allowed in batch");
        }
    }

    @Nested
    class McpGateOrdering {

        private ChatService originalChatService;

        @BeforeEach
        void registerMcpCallbacks() {
            originalChatService = ChatService.INSTANCE;
            McpHelpGate.clearSession("ses_batch_mcp");
            RequestCtx.setCurrent("ses_batch_mcp", "user-1", null);

            McpClientService stub = new McpClientService() {
                @Override
                public java.util.Optional<com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo> findTool(String toolKey) {
                    if ("tushare_trade_cal".equals(toolKey)) {
                        return java.util.Optional.of(new com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo(
                                "tushare_trade_cal", "trade_cal", "tushare", "cal",
                                Map.of("type", "object", "properties", Map.of(), "required", List.of())));
                    }
                    return java.util.Optional.empty();
                }

                @Override
                public String help(String toolKey) {
                    return "{\"tool_key\":\"tushare_trade_cal\"}";
                }

                @Override
                public io.modelcontextprotocol.spec.McpSchema.CallToolResult callTool(
                        String clientName, String toolName, Map<String, Object> arguments) {
                    return new io.modelcontextprotocol.spec.McpSchema.CallToolResult(
                            List.of(new io.modelcontextprotocol.spec.McpSchema.TextContent("ok")),
                            false, null, null);
                }
            };
            McpClientService.INSTANCE = stub;
            McpAgentScope.setAllowedServersOverrideForTest(java.util.Set.of("tushare"));

            ChatService chatService = mock(ChatService.class);
            ToolCallback[] mcpCallbacks = ToolCallbacks.from(new McpHelpTool(), new McpCallBridgeTool());
            when(chatService.getBuiltinToolCallbacks()).thenReturn(List.of(mcpCallbacks));
            ChatService.INSTANCE = chatService;
        }

        @AfterEach
        void restore() {
            ChatService.INSTANCE = originalChatService;
            McpHelpGate.clearSession("ses_batch_mcp");
            RequestCtx.clear();
            McpAgentScope.clearAllowedServersOverrideForTest();
        }

        @Test
        void mcpCallInBatchSucceedsWhenMcpHelpListedAfterMcpCall() {
            Map<String, Object> result = tool.batch("""
                    {"tool_calls":[
                      {"tool":"mcp_call","parameters":{"tool_key":"tushare_trade_cal","arguments":"{}"}},
                      {"tool":"mcp_help","parameters":{"tool_key":"tushare_trade_cal"}}
                    ]}
                    """);
            assertThat(result).containsEntry("totalCalls", 2);
            assertThat(result).containsEntry("failures", 0);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            assertThat(String.valueOf(results.get(0).get("result"))).contains("ok");
        }
    }
}