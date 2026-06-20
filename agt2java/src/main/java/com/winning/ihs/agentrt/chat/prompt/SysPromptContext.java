package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;

/** 系统提示构建上下文 — 各 {@link ItfSysPromptBuilder} 按需取字段。 */
public record SysPromptContext(
        ChatTemplate template,
        String modelId,
        String extraSystemPrompt,
        AgentInfo agent
) {
    /** 无运行时上下文的占位 — 供 static 委托方法使用。 */
    public static SysPromptContext empty() {
        return new SysPromptContext(null, null, null, null);
    }
}
