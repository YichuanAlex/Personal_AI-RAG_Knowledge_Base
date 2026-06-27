package com.winning.ihs.agentrt.tools.file;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.gurad.DgSpacePathGuard;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Multi-edit tool — mirrors TS agent/tools/fs/MultiEditTool.ts 1:1.
 */
public class MultiEditTool extends FileTool {

    private static final String PROMPT_EN =
            "This is a tool for making multiple edits to a single file in one operation. It is built on top of the Edit tool and allows you to perform multiple find-and-replace operations efficiently. " +
            "Prefer this tool over the Edit tool when you need to make multiple edits to the same file.\n\n" +
            "Before using this tool:\n" +
            "1. Use the Read tool to understand the file's contents and context\n" +
            "2. Verify the directory path is correct\n\n" +
            "To make multiple file edits, provide:\n" +
            "1. file_path: The absolute path to the file to modify (must be absolute, not relative)\n" +
            "2. edits: An array of edit operations, where each edit contains:\n" +
            "   - oldString: The text to replace (must match the file contents exactly, including all whitespace and indentation)\n" +
            "   - newString: The edited text to replace the oldString\n" +
            "   - replaceAll: Replace all occurrences of oldString (optional, defaults to false)\n\n" +
            "IMPORTANT:\n" +
            "- All edits are applied in sequence, in the order they are provided\n" +
            "- Each edit operates on the result of the previous edit\n" +
            "- All edits must be valid for the operation to succeed - if any edit fails, none will be applied\n" +
            "- This tool is ideal when you need to make several changes to different parts of the same file\n\n" +
            "WARNING:\n" +
            "- The tool will fail if edits.oldString doesn't match the file contents exactly (including whitespace)\n" +
            "- Since edits are applied in sequence, ensure that earlier edits don't affect the text that later edits are trying to find";
    private static final String PROMPT_ZH =
            "这是一个对单个文件进行多次编辑的操作工具。它基于 Edit 工具构建，允许高效地执行多次查找和替换操作。当需要对同一文件进行多处编辑时，优先使用此工具而非 Edit 工具。\n\n" +
            "使用此工具前：\n" +
            "1. 使用 Read 工具了解文件内容和上下文\n" +
            "2. 确认目录路径正确\n\n" +
            "进行多次文件编辑时，需提供：\n" +
            "1. file_path: 要修改的文件的绝对路径（必须是绝对路径，不能是相对路径）\n" +
            "2. edits: 编辑操作数组，每个编辑包含：\n" +
            "   - oldString: 要替换的文本（必须与文件内容完全匹配，包括所有空格和缩进）\n" +
            "   - newString: 替换后的新文本\n" +
            "   - replaceAll: 替换所有出现的 oldString（可选，默认为 false）\n\n" +
            "重要提示：\n" +
            "- 所有编辑按提供的顺序依次执行\n" +
            "- 每个编辑在上一个编辑的结果上操作\n" +
            "- 所有编辑必须有效才能成功 — 如果任何一个编辑失败，所有编辑都不会执行\n" +
            "- 此工具适合对同一文件的不同部分进行多处修改\n\n" +
            "警告：\n" +
            "- 如果 edits.oldString 与文件内容不完全匹配（包括空格），工具将失败\n" +
            "- 由于编辑按顺序执行，确保前面的编辑不会影响后面编辑要查找的文本";
    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    public MultiEditTool() { INSTANCE = this; }
    public static volatile MultiEditTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(MultiEditTool.class);
    private final EditInputParser parser = new EditInputParser();
    public static final String TOOL_ID = "multiedit";

    @Tool(name = "multiedit", description = "Apply multiple edit operations to files sequentially.")
    public Map<String, Object> multiEdit(
            @ToolParam(description = "Edit list or object, supports [{filePath, oldString, newString, replaceAll?}] or {edits:[...]} format") Object edits) {
        log.info("=== Tool call: multiedit === edits count estimate from json length");
        log.info("multiedit input class={}", edits != null ? edits.getClass().getName() : "null");
        try {
            List<EditInputParser.EditEntry> parsedEdits = parser.parseEdits(edits);
            if (parsedEdits.isEmpty()) return Map.of("error", "No valid edits provided", "editsProcessed", 0);
            List<Map<String, Object>> results = new ArrayList<>();
            List<Map<String, Object>> filediffs = new ArrayList<>();
            int totalReplacements = 0;
            int errors = 0;
            for (EditInputParser.EditEntry edit : parsedEdits) {
                try {
                    Map<String, Object> editResult = applyEdit(edit);
                    results.add(editResult);
                    if (editResult.containsKey("replacements")) totalReplacements += (int) editResult.get("replacements");
                    if (editResult.containsKey("error")) errors++;
                    Map<String, Object> editMeta = (Map<String, Object>) editResult.get("metadata");
                    if (editMeta != null && editMeta.get("filediff") != null) {
                        filediffs.add((Map<String, Object>) editMeta.get("filediff"));
                    }
                } catch (Exception e) {
                    results.add(Map.of("error", e.getMessage(), "filePath", edit.filePath));
                    errors++;
                }
            }
            Map<String, Object> metadata = new LinkedHashMap<>();
            if (!filediffs.isEmpty()) metadata.put("filediffs", filediffs);
            Map<String, Object> top = new LinkedHashMap<>();
            top.put("editsProcessed", parsedEdits.size());
            top.put("totalReplacements", totalReplacements);
            top.put("errors", errors);
            top.put("results", results);
            if (!metadata.isEmpty()) top.put("metadata", metadata);
            return top;
        } catch (Exception e) {
            log.error("multiedit error: {}", e.getMessage());
            return Map.of("error", "Failed to parse edits: " + e.getMessage(), "editsProcessed", 0);
        }
    }

    private Map<String, Object> applyEdit(EditInputParser.EditEntry edit) throws IOException {
        Path target;
        try {
            target = FsPathHelper.resolveWritePath(edit.filePath);
        } catch (DgSpacePathGuard.ForbiddenPathException e) {
            return Map.of("error", FsPathHelper.readPathError(e), "filePath", edit.filePath);
        }
        String content = Files.readString(target);
        int occurrences;
        String updated;
        if (edit.replaceAll) {
            occurrences = countOccurrences(content, edit.oldString);
            if (occurrences == 0) return Map.of("error", "old_string not found in file", "filePath", edit.filePath, "replacements", 0);
            updated = content.replace(edit.oldString, edit.newString);
        } else {
            int idx = content.indexOf(edit.oldString);
            if (idx == -1) return Map.of("error", "old_string not found in file", "filePath", edit.filePath, "replacements", 0);
            int secondIdx = content.indexOf(edit.oldString, idx + edit.oldString.length());
            if (secondIdx != -1) return Map.of("error", "old_string has multiple matches in file, use replaceAll=true or provide more context", "filePath", edit.filePath, "replacements", 0);
            updated = content.substring(0, idx) + edit.newString + content.substring(idx + edit.oldString.length());
            occurrences = 1;
        }
        Files.writeString(target, updated);
        Map<String, Object> filediff = new LinkedHashMap<>();
        filediff.put("file", target.toString());
        filediff.put("before", content);
        filediff.put("after", updated);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("filediff", filediff);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("filePath", target.toString());
        result.put("replacements", occurrences);
        result.put("metadata", metadata);
        return result;
    }

    private int countOccurrences(String content, String target) {
        int count = 0;
        int idx = 0;
        while ((idx = content.indexOf(target, idx)) != -1) { count++; idx += target.length(); }
        return count;
    }
}