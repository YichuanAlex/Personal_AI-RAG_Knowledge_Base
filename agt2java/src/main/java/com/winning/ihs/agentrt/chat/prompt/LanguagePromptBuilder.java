package com.winning.ihs.agentrt.chat.prompt;

/** 全局输出语言约束 — 中文环境下统一要求推理过程与可见回复使用简体中文；独立顶层段，紧跟 identity 之后。 */
final class LanguagePromptBuilder extends AbsSysPromptBuilder {

    static final LanguagePromptBuilder INSTANCE = new LanguagePromptBuilder();

    private LanguagePromptBuilder() {
        super("output-language");
    }

    @Override
    public String build(SysPromptContext ctx) {
        if (!zh()) {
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

    static String buildOutputLanguageBlock() {
        return INSTANCE.buildOrEmpty(SysPromptContext.empty());
    }
}
