package com.winning.ihs.agentrt.tools.a2ui;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.winning.ihs.agentrt.core.interact.QuestionInfo;
import com.winning.ihs.agentrt.core.interact.QuestionOption;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;
import java.util.Map;

/**
 * Ask question tool — mirrors TS AskQuestionTool.ts 1:1.
 *
 * Payload structure aligned with TS: {questions: QuestionInfo[], header: String}.
 * Returns __suspend + __suspendType + title + output + metadata.
 */
public class AskQuestionTool extends UiTool {

    private static final String PROMPT_EN =
            "Ask the user a question and wait for their response. " +
            "Use for reasoning clarification and data collection — you initiate questions when you need to clarify direction, confirm intent, or collect structured data.\n\n" +
            "Do NOT use for preset business workflow steps — use await_surface instead.\n\n" +
            "Argument shape:\n" +
            "- questions: ordered list of QuestionInfo with question, header, type (choice/select/date/number/textarea), options[], multiple, custom\n" +
            "- header: short label (max 30 chars)\n" +
            "- When type is choice or select, NEVER leave options empty";

    private static final String PROMPT_ZH =
            "向用户提问并等待其回复。用于推理澄清和数据收集 — 当你需要明确方向、确认意图或收集结构化数据时主动提问。\n\n" +
            "不要用于预设的业务流程步骤 — 请使用 await_surface 代替。\n\n" +
            "参数格式：\n" +
            "- questions：QuestionInfo 的有序列表，包含 question、header、type（choice/select/date/number/textarea）、options[]、multiple、custom\n" +
            "- header：简短标签（最多30个字符）\n" +
            "- 当 type 为 choice 或 select 时，不要让 options 为空";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }



    public AskQuestionTool() { INSTANCE = this; }
    public static volatile AskQuestionTool INSTANCE;

    @Tool(name = "ask_question", description = "Ask the user a question and wait for their response")
    public Map<String, Object> askQuestion(
            @ToolParam(description = "Ordered list of questions (1-5). Each question has type, question text, options, and constraints") List<QuestionInfo> questions,
            @ToolParam(description = "Short top-level label (max 30 chars), shown above the form") String header) {

        Map<String, Object> blocked = blockInteractIfAutomation();
        if (blocked != null) {
            return blocked;
        }

        InteractRequest.ToolContext toolCtx = ContextHolder.get();
        String sessionID = ContextHolder.getSessionID();
        if (sessionID == null) sessionID = "unknown";

        // 防御性空检查 — 无问题时返回挂起状态
        if (questions == null || questions.isEmpty()) {
            return Map.of(
                    "__suspend", true,
                    "__suspendType", "interact",
                    "title", "Waiting for answers",
                    "output", "No questions provided",
                    "metadata", Map.of("questionCount", 0)
            );
        }

        // Runtime enforcement: choice/select questions must have at least 2 options
        for (QuestionInfo q : questions) {
            String qType = q.getType() != null ? q.getType() : "choice";
            if (("choice".equals(qType) || "select".equals(qType))
                    && (q.getOptions() == null || q.getOptions().size() < 2)) {
                String text = q.getQuestion() != null ? q.getQuestion() : "";
                boolean isYesNo = text.contains("是否") || text.contains("有没有") || text.contains("能否") || text.contains("可否");
                if (isYesNo) {
                    q.setOptions(List.of(
                            QuestionOption.of("是", "是"),
                            QuestionOption.of("否", "否")
                    ));
                } else {
                    q.setOptions(List.of(
                            QuestionOption.of("有", "有"),
                            QuestionOption.of("无", "无")
                    ));
                }
            }
        }

        // TS-aligned payload: {questions, header}
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("questions", questions);
        payload.put("header", header != null ? header : "");

        InteractRequest req = InteractService.INSTANCE.request(sessionID, "question", payload, toolCtx, null);

        String displayHeader = header != null ? header : (questions.get(0).getHeader() != null ? questions.get(0).getHeader() : "ask_question");
        return Map.of(
                "__suspend", true,
                "__suspendType", "interact",
                "title", "Waiting for answers: " + displayHeader,
                "output", "Waiting for user to answer " + questions.size() + " question(s)...",
                "metadata", Map.of("requestID", req.getRequestID(), "questionCount", questions.size())
        );
    }
}