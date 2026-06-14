package com.winning.ihs.agentrt.chat.orchestrate;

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

    static boolean needsUserClarification(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.trim().toLowerCase();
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

    private static final List<String> CLARIFICATION_HINTS_ZH = List.of(
            "需要你确认", "请你确认", "请确认", "请补充", "请提供",
            "无法继续", "缺少", "需要更多信息", "请明确"
    );
    private static final List<String> CLARIFICATION_HINTS_EN = List.of(
            "need your confirmation", "please confirm", "please provide",
            "cannot continue", "missing information"
    );
}
