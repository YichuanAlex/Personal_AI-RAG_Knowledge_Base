package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.core.gurad.PlanTurnGuard;

import java.util.regex.Pattern;

/**
 * 待办创建发起方判定 — 区分用户明确要求创建待办 vs 助手自发决定拆步。
 *
 * 与 skill、agent 类型无关，只读用户消息文本。
 */
public final class TodoCreationIntent {

    private static final Pattern TODO_CREATION_ZH = Pattern.compile(
            "(创建|列出|生成|添加|写入|输出|更新|维护|拆成|帮我拆).{0,12}待办"
                    + "|待办.{0,8}(列表|清单)"
                    + "|只.{0,4}待办",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern TODO_CREATION_EN = Pattern.compile(
            "(create|list|generate|add|write|output|update|maintain)\\s+(?:\\w+\\s+){0,3}todos?"
                    + "|todo\\s+(?:list|items?)",
            Pattern.CASE_INSENSITIVE);

    private TodoCreationIntent() {
    }

    /** 用户在本轮消息中明确要求创建/列出/更新待办。 */
    public static boolean isUserExplicitTodoCreationRequest(String userText) {
        if (userText == null || userText.isBlank()) {
            return false;
        }
        // isExplicitTodoWriteRequest 内部要求配合 "todo_add"/"只调用 todo_add" 语境，
        // 才用引号内容解析条目；此处不再裸用 parseExplicitTodoContents /
        // parsePlanTodoContentsFromRequest 判定——否则消息中任意书名号引用
        // （如「主线预测」技能名、文件名、专有名词）都会被误判为「用户显式列出的待办项」，
        // 从而错误关闭助手自发拆步的 AGENT_TODO 自动推进路径。
        if (PlanTurnGuard.isExplicitTodoWriteRequest(userText)) {
            return true;
        }
        if (PlanTurnGuard.isTodoGenerationRequest(userText)) {
            return true;
        }
        String trimmed = userText.strip();
        if (TODO_CREATION_ZH.matcher(trimmed).find()) {
            return true;
        }
        String lower = trimmed.toLowerCase();
        return TODO_CREATION_EN.matcher(lower).find();
    }

    /** 助手自发：用户未要求创建待办。 */
    public static boolean isAgentInitiatedTodoCreation(String userText) {
        return !isUserExplicitTodoCreationRequest(userText);
    }

    /** 用户显式创建待办且要求自动执行（路径 B 语义摘要）。 */
    public static boolean isUserExplicitTodoCreationWithAutoExecute(String userText) {
        return isUserExplicitTodoCreationRequest(userText)
                && com.winning.ihs.agentrt.chat.orchest.NlIntentDetector.containsExecuteHint(
                userText.trim().toLowerCase());
    }
}
