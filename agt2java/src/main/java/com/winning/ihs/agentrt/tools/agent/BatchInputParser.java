package com.winning.ihs.agentrt.tools.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Batch input parser — parses various input formats for BatchTool.
 * Extracted from BatchTool.
 */
public class BatchInputParser {

    private static final Logger log = LoggerFactory.getLogger(BatchInputParser.class);

    /**
     * Parse batch tool calls from various input formats.
     */
    List<BatchCall> parseBatchCalls(Object input) {
        List<BatchCall> calls = new ArrayList<>();
        try {
            ObjectMapper mapper = new ObjectMapper();
            if (input == null) return calls;
            if (input instanceof Map<?, ?> map) {
                Object nested = map.get("tool_calls");
                if (nested != null && nested != input) {
                    return parseBatchCalls(nested);
                }
                nested = map.get("calls");
                if (nested != null && nested != input) {
                    return parseBatchCalls(nested);
                }
            }
            if (input instanceof List<?> list) {
                for (Object item : list) {
                    BatchCall call = parseSingleCall(mapper.valueToTree(item), mapper);
                    if (call != null) calls.add(call);
                }
                return calls;
            }
            JsonNode root = (input instanceof String s)
                    ? mapper.readTree(s)
                    : mapper.valueToTree(input);
            JsonNode callsNode = extractCallsNode(root);

            if (callsNode != null && callsNode.isArray()) {
                for (JsonNode callNode : callsNode) {
                    BatchCall call = parseSingleCall(callNode, mapper);
                    if (call != null) calls.add(call);
                }
            }
        } catch (Exception e) {
            log.warn("Failed to parse batch tool_calls JSON: {}", e.getMessage());
        }
        return calls;
    }

    JsonNode extractCallsNode(JsonNode root) {
        if (root == null) return null;
        if (root.isArray()) return root;
        if (!root.isObject()) return null;
        if (root.has("tool_calls")) {
            JsonNode node = root.get("tool_calls");
            if (node.isArray()) return node;
            if (node.isObject()) return extractCallsNode(node);
        }
        if (root.has("calls")) {
            JsonNode node = root.get("calls");
            if (node.isArray()) return node;
            if (node.isObject()) return extractCallsNode(node);
        }
        return null;
    }

    BatchCall parseSingleCall(JsonNode callNode, ObjectMapper mapper) {
        if (callNode == null || !callNode.isObject()) return null;
        BatchCall call = new BatchCall();
        call.tool = callNode.has("tool") ? callNode.get("tool").asText()
                : (callNode.has("name") ? callNode.get("name").asText() : "");
        JsonNode parametersNode = callNode.has("parameters")
                ? callNode.get("parameters")
                : (callNode.has("args") ? callNode.get("args") : mapper.createObjectNode());
        call.parameters = parametersNode.isObject()
                ? mapper.convertValue(parametersNode, new TypeReference<Map<String, Object>>() {})
                : Map.of();
        return call.tool == null || call.tool.isEmpty() ? null : call;
    }

    /** 批量调用数据结构 — 包含工具名称和参数 */
    public static class BatchCall {
        public String tool; // 工具名称
        public Map<String, Object> parameters; // 工具参数
    }
}