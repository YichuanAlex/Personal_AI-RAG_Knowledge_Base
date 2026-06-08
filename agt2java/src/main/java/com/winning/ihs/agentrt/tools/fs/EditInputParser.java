package com.winning.ihs.agentrt.tools.fs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
    * Edit input parser — parses various input formats for MultiEditTool
    * Extracted from MultiEditTool
 */
class EditInputParser {

    private static final Logger log = LoggerFactory.getLogger(EditInputParser.class);

    /**
        * Parse edits from various input formats (JsonNode, List, Map, String)
     */
    List<EditEntry> parseEdits(Object input) {
        List<EditEntry> edits = new ArrayList<>();
        try {
            ObjectMapper mapper = new ObjectMapper();
            if (input == null) {
                return edits;
            }
            if (input instanceof JsonNode node) {
                JsonNode editsNode = extractEditsNode(node);
                if (editsNode != null && editsNode.isArray()) {
                    for (JsonNode item : editsNode) {
                        EditEntry entry = parseSingleEdit(item);
                        if (entry != null) edits.add(entry);
                    }
                    return edits;
                }
                if (editsNode != null && editsNode.isObject()) {
                    EditEntry entry = parseSingleEdit(editsNode);
                    if (entry != null) edits.add(entry);
                }
                return edits;
            }
            if (input instanceof List<?> list) {
                for (Object item : list) {
                    EditEntry entry = parseSingleEdit(mapper.valueToTree(item));
                    if (entry != null) edits.add(entry);
                }
                return edits;
            }
            if (input instanceof Map<?, ?> map) {
                Object nested = map.get("edits");
                if (nested != null) {
                    return parseEdits(nested);
                }
                EditEntry entry = parseSingleEdit(mapper.valueToTree(map));
                if (entry != null) edits.add(entry);
                return edits;
            }
            JsonNode root = (input instanceof String s)
                    ? mapper.readTree(s)
                    : mapper.valueToTree(input);

            JsonNode editsNode = extractEditsNode(root);

            if (editsNode != null && editsNode.isArray()) {
                for (JsonNode editNode : editsNode) {
                    EditEntry entry = parseSingleEdit(editNode);
                    if (entry != null) edits.add(entry);
                }
            } else if (editsNode != null && editsNode.isObject()) {
                // 兼容被工具参数再次包裹后的单对象场景（如 {"edits":{"filePath":...}}）
                EditEntry entry = parseSingleEdit(editsNode);
                if (entry != null) edits.add(entry);
            }
        } catch (Exception e) {
            log.warn("Failed to parse multiedit JSON: {}", e.getMessage());
        }
        return edits;
    }

    JsonNode extractEditsNode(JsonNode root) {
        if (root == null) return null;
        if (root.isArray()) return root;
        if (!root.isObject()) return null;

        if (isEditArray(root.get("edits"))) return root.get("edits");
        if (isEditArray(root.get("tool_calls"))) return root.get("tool_calls");

        JsonNode nested = root.get("edits");
        if (nested != null && nested.isObject()) {
            if (isEditArray(nested.get("edits"))) return nested.get("edits");
            if (isEditArray(nested.get("tool_calls"))) return nested.get("tool_calls");
            if (looksLikeSingleEdit(nested)) return nested;
        }

        if (looksLikeSingleEdit(root)) return root;
        return null;
    }

    boolean isEditArray(JsonNode node) {
        return node != null && node.isArray();
    }

    boolean looksLikeSingleEdit(JsonNode node) {
        if (node == null || !node.isObject()) return false;
        return node.has("filePath") || node.has("path");
    }

    EditEntry parseSingleEdit(JsonNode editNode) {
        EditEntry entry = new EditEntry();
        entry.filePath = editNode.has("filePath") ? editNode.get("filePath").asText()
                : (editNode.has("path") ? editNode.get("path").asText() : "");
        entry.oldString = editNode.has("oldString") ? editNode.get("oldString").asText()
                : (editNode.has("old_string") ? editNode.get("old_string").asText() : "");
        entry.newString = editNode.has("newString") ? editNode.get("newString").asText()
                : (editNode.has("new_string") ? editNode.get("new_string").asText() : "");
        entry.replaceAll = editNode.has("replaceAll") ? editNode.get("replaceAll").asBoolean()
                : (editNode.has("replace_all") && editNode.get("replace_all").asBoolean());
        if (entry.filePath.isEmpty() || entry.oldString.isEmpty() || entry.newString.isEmpty()) {
            return null;
        }
        return entry;
    }

    /** 编辑条目数据结构 — 包含文件路径、旧文本、新文本和是否替换所有 */
    static class EditEntry {
        String filePath; // 文件路径
        String oldString; // 要替换的旧文本
        String newString; // 替换后的新文本
        boolean replaceAll; // 是否替换所有匹配
    }
}