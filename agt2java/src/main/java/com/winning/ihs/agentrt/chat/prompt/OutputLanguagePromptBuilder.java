package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

/** 全局输出语言约束 — 中文环境下统一要求推理过程与可见回复使用简体中文。 */
final class OutputLanguagePromptBuilder {

    private OutputLanguagePromptBuilder() {
    }

    static String buildOutputLanguageBlock() {
        if (!AgentRTProp.INSTANCE.isZh()) {
            return "";
        }
        return String.join("\n",
                "\n\n<output-language>",
                "所有前端可见内容必须使用中文简体，包括 assistant 回复、进度说明、工具调用摘要和推理过程。",
                "reasoning、thinking、thought、阶段计划、状态摘要一旦可能被前端展示，也视为输出内容，必须使用中文简体。禁止英文自我推理和英文步骤清单。",
                "仅技术标识符可保留英文：工具名、API 名、字段名、路径、状态码、schema key、代码标识符等。",
                "</output-language>"
        );
    }
}
