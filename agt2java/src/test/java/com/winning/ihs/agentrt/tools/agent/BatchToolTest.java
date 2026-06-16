package com.winning.ihs.agentrt.tools.agent;

import org.junit.jupiter.api.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BatchToolTest {

    private BatchTool tool;

    @BeforeEach
    void setUp() {
        tool = new BatchTool();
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
}