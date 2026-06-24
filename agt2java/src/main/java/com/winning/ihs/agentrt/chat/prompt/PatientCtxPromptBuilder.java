package com.winning.ihs.agentrt.chat.prompt;

/** 患者/会话附加 context — {@code <patient-context>}。 */
final class PatientCtxPromptBuilder extends AbsSysPromptBuilder {

    static final PatientCtxPromptBuilder INSTANCE = new PatientCtxPromptBuilder();

    private PatientCtxPromptBuilder() {
        super("patient-context");
    }

    @Override
    public String build(SysPromptContext ctx) {
        String extra = ctx.extraSystemPrompt();
        if (extra == null || extra.isBlank()) {
            return "";
        }
        return "\n\n<patient-context>\n" + extra + "\n</patient-context>";
    }
}
