package com.winning.ihs.agentrt.tools.mem;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/** 写入长期记忆 — memory_write */
public class MemoryWriteTool extends MemoryTool {

    private static final String PROMPT_EN =
            "Write a memory entry to long-term storage. Use when the user asks to remember something "
                    + "or shares identity, preferences, practices, or project facts. "
                    + "Split mixed intents into multiple calls (e.g. IDENTITY + PREFERENCE). "
                    + "Types: IDENTITY, PREFERENCE, PRACTICE, PROJECT_PORTRAIT (requires chapter), "
                    + "PROJECT_JOURNAL, PROJECT_LESSON.";

    private static final String PROMPT_ZH =
            "写入记忆到长期记忆库。当用户要求「记住」「记录」或主动透露个人信息/项目信息时使用。"
                    + "【重要】一句话含多种类型信息时应拆成多次调用分别写入，如「我是医生助理，回复要幽默」→ IDENTITY + PREFERENCE。"
                    + "类型选择：IDENTITY=身份(我是谁), PREFERENCE=偏好(喜欢/不喜欢), PRACTICE=惯例习惯(一贯怎么做), "
                    + "PROJECT_PORTRAIT=项目画像(需指定chapter), PROJECT_JOURNAL=项目流水, PROJECT_LESSON=项目教训(踩坑+修正)。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }

    @Tool(name = "memory_write", description = "写入一条记忆到长期记忆库。当用户要求「记住」「记录」「以后都…」或主动透露个人信息、项目信息时使用此工具。")
    public Map<String, Object> memoryWrite(
            @ToolParam(description = "记忆类型：IDENTITY/PREFERENCE/PRACTICE/PROJECT_PORTRAIT/PROJECT_JOURNAL/PROJECT_LESSON")
            String type,
            @ToolParam(description = "记忆内容，≤300字（PROJECT_PORTRAIT 除外）") String content,
            @ToolParam(description = "仅 PROJECT_PORTRAIT 时必填", required = false) String chapter) {
        return MemoryToolExecutor.write(type, content, chapter);
    }
}
