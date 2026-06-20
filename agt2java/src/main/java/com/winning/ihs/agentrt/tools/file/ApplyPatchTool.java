package com.winning.ihs.agentrt.tools.file;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.patch.PatchFacade;
import com.winning.ihs.agentrt.core.patch.PatchHunks;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/**
 * Apply patch tool — mirrors TS agent/tools/fs/ApplyPatchTool.ts 1:1.
 */
public class ApplyPatchTool extends FsTool {

    private static final String PROMPT_EN =
            "Use the `apply_patch` tool to edit files. Your patch language is a stripped-down, file-oriented diff format designed to be easy to parse and safe to apply.\n\n" +
            "You can think of it as a high-level envelope:\n\n" +
            "*** Begin Patch\n" +
            "[ one or more file sections ]\n" +
            "*** End Patch\n\n" +
            "Within that envelope, you get a sequence of file operations. Each operation starts with one of three headers:\n" +
            "- *** Add File: <path> — create a new file. Every following line is a + line (the initial contents).\n" +
            "- *** Delete File: <path> — remove an existing file. Nothing follows.\n" +
            "- *** Update File: <path> — patch an existing file in place (optionally with a rename).\n\n" +
            "It is important to remember:\n" +
            "- You must include a header with your intended action (Add/Delete/Update)\n" +
            "- You must prefix new lines with `+` even when creating a new file";

    private static final String PROMPT_ZH =
            "使用 `apply_patch` 工具编辑文件。补丁语言是一种精简的、面向文件的差异格式，易于解析且安全应用。\n\n" +
            "你可以将其视为一个高层封装：\n\n" +
            "*** Begin Patch\n" +
            "[ 一个或多个文件段落 ]\n" +
            "*** End Patch\n\n" +
            "在该封装内，你获得一系列文件操作。每个操作以三种标题之一开头：\n" +
            "- *** Add File: <path> — 创建新文件。后续每行都是 + 行（初始内容）。\n" +
            "- *** Delete File: <path> — 删除现有文件。后面没有内容。\n" +
            "- *** Update File: <path> — 对现有文件进行原地补丁（可选重命名）。\n\n" +
            "重要提醒：\n" +
            "- 必须包含标题以说明你的操作意图（Add/Delete/Update）\n" +
            "- 即使创建新文件，也必须用 `+` 前缀标记新行";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    public ApplyPatchTool() { INSTANCE = this; }
    public static volatile ApplyPatchTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(ApplyPatchTool.class);

    public static final String TOOL_ID = "apply_patch";

    /** JSON schema parameters — mirrors TS Zod definition. */
    private static final String PARAMETERS = """
        {
          "type": "object",
          "properties": {
            "patchText": {
              "type": "string",
              "description": "The full patch text that describes all changes to be made"
            }
          },
          "required": ["patchText"]
        }
        """;

    /** Return the tool definition — mirrors TS tool() method. */
    public ToolInfo tool() {
        return ToolDefintion.define(TOOL_ID, "Apply a patch to a file", PARAMETERS, PROMPT_EN, PROMPT_ZH);
    }
    @Tool(name = "apply_patch", description = "Apply a patch to a file")
    public Map<String, Object> applyPatch(
            @ToolParam(description = "The full patch text that describes all changes to be made") String patchText) {
        log.info("=== Tool call: apply_patch ===");

        if (patchText == null || patchText.isBlank()) {
            return Map.of("code", 400, "error", "patchText is required");
        }

        try {
            PatchHunks.AffectedPaths result =
                    PatchFacade.applyPatch(patchText);
            return Map.of(
                    "code", 200,
                    "success", true,
                    "output", "Patch applied successfully",
                    "added", result.getAdded(),
                    "modified", result.getModified(),
                    "deleted", result.getDeleted()
            );
        } catch (IllegalArgumentException e) {
            return Map.of("code", 400, "error", e.getMessage());
        } catch (Exception e) {
            log.error("apply_patch error: {}", e.getMessage(), e);
            return Map.of("code", 500, "error", "Failed to apply patch: " + e.getMessage());
        }
    }

}
