package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.SessionTodo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 待办编排队列构建 — 从 TodoOrchestrator 抽离，便于单测 scope / resume 逻辑。
 */
final class TodoRunQueue {

    private TodoRunQueue() { }

    static List<SessionTodo.Info> build(List<SessionTodo.Info> todos, ExecutionIntent.Info intent) {
        List<SessionTodo.Info> runnable = collectRunnable(todos);
        if (intent == null || intent.getScope() == null) {
            return runnable;
        }

        return switch (intent.getScope()) {
            case RESUME -> resumeOrder(runnable);
            case COUNT -> {
                int count = intent.getCount() != null ? intent.getCount() : runnable.size();
                yield runnable.subList(0, Math.min(count, runnable.size()));
            }
            case RANDOM -> {
                int rCount = intent.getCount() != null ? intent.getCount() : runnable.size();
                List<SessionTodo.Info> shuffled = new ArrayList<>(runnable);
                Collections.shuffle(shuffled);
                yield shuffled.subList(0, Math.min(rCount, shuffled.size()));
            }
            case IDS -> {
                List<String> ids = intent.getTodoIds();
                if (ids == null || ids.isEmpty()) {
                    yield runnable;
                }
                List<SessionTodo.Info> selected = new ArrayList<>();
                for (SessionTodo.Info t : runnable) {
                    if (ids.contains(t.getId())) {
                        selected.add(t);
                    }
                }
                yield selected;
            }
            default -> runnable;
        };
    }

    static List<SessionTodo.Info> rebuild(List<SessionTodo.Info> todos) {
        return resumeOrder(collectRunnable(todos));
    }

    /** 澄清判定只扫描回复末尾窗口的字符数：澄清请求通常出现在结尾，避免长篇分析中段误命中 */
    private static final int CLARIFICATION_TAIL_WINDOW = 200;

    /**
     * 判断助手回复是否在「向用户提问/请求澄清」，需要暂停编排等待用户。
     * 收紧策略（避免分析/审查类任务的结论被误判）：
     * 1) 关键词仅保留明确的请求语气（如「请你确认」「请提供」），剔除「缺少」「无法继续」等结论性高频词；
     * 2) 仅在回复末尾窗口内匹配——真正的澄清请求出现在结尾，长篇分析正文中段的同类措辞不计入。
     */
    static boolean needsUserClarification(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = clarificationTail(text).toLowerCase();
        for (String hint : CLARIFICATION_HINTS_ZH) {
            if (lower.contains(hint)) {
                return true;
            }
        }
        for (String hint : CLARIFICATION_HINTS_EN) {
            if (lower.contains(hint)) {
                return true;
            }
        }
        return false;
    }

    /** 取回复末尾窗口（澄清请求一般在结尾），全文较短时返回全文。 */
    private static String clarificationTail(String text) {
        String trimmed = text.strip();
        if (trimmed.length() <= CLARIFICATION_TAIL_WINDOW) {
            return trimmed;
        }
        return trimmed.substring(trimmed.length() - CLARIFICATION_TAIL_WINDOW);
    }

    private static List<SessionTodo.Info> collectRunnable(List<SessionTodo.Info> todos) {
        List<SessionTodo.Info> runnable = new ArrayList<>();
        if (todos == null) {
            return runnable;
        }
        for (SessionTodo.Info t : todos) {
            if (t == null) {
                continue;
            }
            String s = t.getStatus() != null ? t.getStatus().toLowerCase() : "pending";
            if ("in_progress".equals(s) || "pending".equals(s)) {
                runnable.add(t);
            }
        }
        return runnable;
    }

    private static List<SessionTodo.Info> resumeOrder(List<SessionTodo.Info> runnable) {
        List<SessionTodo.Info> inProg = new ArrayList<>();
        List<SessionTodo.Info> pend = new ArrayList<>();
        for (SessionTodo.Info t : runnable) {
            if ("in_progress".equalsIgnoreCase(t.getStatus())) {
                inProg.add(t);
            } else {
                pend.add(t);
            }
        }
        inProg.addAll(pend);
        return inProg;
    }

    // 仅保留明确的「向用户提问/请求」语气词；剔除「缺少」「无法继续」「missing information」
    // 「cannot continue」等结论性高频词——它们在分析/审查类任务的结论中必然出现，会造成误暂停。
    private static final List<String> CLARIFICATION_HINTS_ZH = List.of(
            "需要你确认", "请你确认", "请确认", "请补充", "请提供",
            "需要更多信息", "请明确"
    );
    private static final List<String> CLARIFICATION_HINTS_EN = List.of(
            "need your confirmation", "please confirm", "please provide"
    );
}
