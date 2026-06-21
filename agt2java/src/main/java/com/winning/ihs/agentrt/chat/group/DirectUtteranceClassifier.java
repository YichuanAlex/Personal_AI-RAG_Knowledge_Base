package com.winning.ihs.agentrt.chat.group;

import java.util.regex.Pattern;

/** @ direct 时从用户正文推断 utteranceKind（前端未显式传 utteranceKind 时）。 */
public final class DirectUtteranceClassifier {

    private static final Pattern QA_PATTERN = Pattern.compile(
            "有什么技能|有哪些技能|会什么技能|技能列表|"
                    + "有什么连接器|有哪些连接器|连接器列表|"
                    + "有什么工具|有哪些工具|会什么工具|"
                    + "有什么(?:(?!技能|连接器|工具).)*MCP|MCP[^\\n]{0,20}(服务|工具)|"
                    + "你是谁|你能做什么|你会什么|能做什么|"
                    + "介绍一下你自己|自我介绍",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern REVIEW_PATTERN = Pattern.compile(
            "你觉得|你认为|如何评价|怎么评价|点评|评一下|"
                    + "上面的分析|上述分析|这份分析|这个分析|"
                    + "是否认同|靠不靠谱|有什么问题",
            Pattern.CASE_INSENSITIVE);

    private DirectUtteranceClassifier() {}

    /** 显式 utteranceKind 优先；否则按正文推断。 */
    public static UtteranceKind infer(String userText, GroupRouting explicit) {
        if (explicit != null && explicit.getUtteranceKind() != null) {
            return explicit.getUtteranceKind();
        }
        String t = userText != null ? userText.trim() : "";
        if (t.isEmpty()) {
            return UtteranceKind.DIRECT_TASK;
        }
        if (QA_PATTERN.matcher(t).find()) {
            return UtteranceKind.DIRECT_QA;
        }
        if (REVIEW_PATTERN.matcher(t).find()) {
            return UtteranceKind.DIRECT_REVIEW;
        }
        return UtteranceKind.DIRECT_TASK;
    }
}
