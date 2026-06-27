package com.winning.ihs.agentrt.tools.file;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.core.gurad.DgSpacePathGuard;

import org.springframework.ai.tool.annotation.ToolParam;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Edit file tool — replaces old_string with new_string using String.replace.
 */
public class EditTool extends FileTool {

    private static final String PROMPT_EN =
            "Performs exact string replacements in files.\n\n" +
            "Usage:\n" +
            "- You must use your `Read` tool at least once in the conversation before editing. This tool will error if you attempt an edit without reading the file.\n" +
            "- When editing text from Read tool output, ensure you preserve the exact indentation (tabs/spaces) as it appears AFTER the line number prefix. The line number prefix format is: spaces + line number + tab. Everything after that tab is the actual file content to match. Never include any part of the line number prefix in the oldString or newString.\n" +
            "- ALWAYS prefer editing existing files in the codebase. NEVER write new files unless explicitly required.\n" +
            "- Only use emojis if the user explicitly requests it. Avoid adding emojis to files unless asked.\n" +
            "- The edit will FAIL if `oldString` is not found in the file with an error \"oldString not found in content\".\n" +
            "- The edit will FAIL if `oldString` is found multiple times in the file with an error \"oldString found multiple times and requires more code context to uniquely identify the intended match\". Either provide a larger string with more surrounding context to make it unique or use `replaceAll` to change every instance of `oldString`.\n" +
            "- Use `replaceAll` for replacing and renaming strings across the file. This parameter is useful if you want to rename a variable for instance.";

    private static final String PROMPT_ZH =
            "对文件执行精确字符串替换。\n\n" +
            "使用说明：\n" +
            "- 在编辑之前，你必须至少使用一次 `Read` 工具来读取文件。如果你尝试在未读取文件的情况下编辑，此工具将报错。\n" +
            "- 编辑 Read 工具输出的文本时，确保保留行号前缀之后的精确缩进（制表符/空格）。行号前缀格式为：空格 + 行号 + 制表符。制表符之后的内容才是需要匹配的实际文件内容。不要在 oldString 或 newString 中包含行号前缀的任何部分。\n" +
            "- 始终优先编辑代码库中的现有文件。除非明确要求，不要创建新文件。\n" +
            "- 仅在用户明确要求时使用表情符号。除非被要求，避免在文件中添加表情符号。\n" +
            "- 如果 `oldString` 在文件中未找到，编辑将失败并返回错误 \"oldString not found in content\"。\n" +
            "- 如果 `oldString` 在文件中出现多次，编辑将失败并返回错误 \"oldString found multiple times\"。请提供更多上下文以使其唯一，或使用 `replaceAll` 替换所有实例。\n" +
            "- 使用 `replaceAll` 在文件中进行替换和重命名字符串。例如，此参数适用于重命名变量的场景。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return define();
    }


    public EditTool() { INSTANCE = this; }
    public static volatile EditTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(EditTool.class);
    @Tool(name = "edit", description = "Edit a file by replacing old_string with new_string")
    public Map<String, Object> edit(
            @ToolParam(description = "Absolute file path to edit") String path,
            @ToolParam(description = "Old text to find and replace (exact match)") String oldString,
            @ToolParam(description = "New text to replace the old text with") String newString,
            @ToolParam(description = "Replace all occurrences, defaults to false", required = false) Boolean replaceAll) {
        log.info("=== Tool call: edit === path={}", path);
        try {
            Path target;
            try {
                target = FsPathHelper.resolveWritePath(path);
            } catch (DgSpacePathGuard.ForbiddenPathException e) {
                return Map.of("error", FsPathHelper.readPathError(e), "path", path);
            }
            String content = Files.readString(target);

            int occurrences;
            String updated;
            boolean all = replaceAll != null && replaceAll;

            if (all) {
                occurrences = countOccurrences(content, oldString);
                if (occurrences == 0) {
                    return Map.of("error", "old_string not found in file", "path", path);
                }
                updated = content.replace(oldString, newString);
            } else {
                int idx = content.indexOf(oldString);
                if (idx == -1) {
                    return Map.of("error", "old_string not found in file", "path", path);
                }
                updated = content.substring(0, idx) + newString + content.substring(idx + oldString.length());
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
            result.put("path", target.toString());
            result.put("replacements", occurrences);
            result.put("metadata", metadata);
            return result;
        } catch (IOException e) {
            log.error("edit error: {}", e.getMessage());
            return Map.of("error", "Failed to edit file: " + e.getMessage(), "path", path);
        }
    }


    private int countOccurrences(String content, String target) {
        int count = 0;
        int idx = 0;
        while ((idx = content.indexOf(target, idx)) != -1) {
            count++;
            idx += target.length();
        }
        return count;
    }

    /**
     * ToolDef.define() — returns ToolDef.Info with JSON Schema for parameters.
     */
    public static ToolInfo define() {
        return ToolDefintion.define(
                "edit",
                "Edit a file by replacing old_string with new_string",
                """
                {
                  "type": "object",
                  "properties": {
                    "path": { "type": "string", "description": "Absolute file path to edit" },
                    "old_string": { "type": "string", "description": "Old text to find and replace (exact match)" },
                    "new_string": { "type": "string", "description": "New text to replace the old text with" },
                    "replace_all": { "type": "boolean", "description": "Replace all occurrences, defaults to false", "default": false }
                  },
                  "required": ["path", "old_string", "new_string"]
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }
}
