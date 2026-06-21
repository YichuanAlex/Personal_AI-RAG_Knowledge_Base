package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.SessionTodo;

import java.util.List;

/** 进度快照构建 */
final class TodoOrchProgressBuilder {

    private TodoOrchProgressBuilder() { }

    static TodoOrchProgress build(TodoOrchContext ctx) {
        List<SessionTodo.Info> todos = SessionTodo.get(ctx.sessionId);
        int total = todos != null ? todos.size() : 0;
        int completed = 0;
        if (todos != null) {
            for (SessionTodo.Info t : todos) {
                if (t != null && ("completed".equalsIgnoreCase(t.getStatus())
                        || "complete".equalsIgnoreCase(t.getStatus())
                        || "done".equalsIgnoreCase(t.getStatus()))) {
                    completed++;
                }
            }
        }
        String currentId = null;
        String currentContent = null;
        if (ctx.runQueue != null && ctx.runIndex >= 0 && ctx.runIndex < ctx.runQueue.size()) {
            SessionTodo.Info current = ctx.runQueue.get(ctx.runIndex);
            currentId = current != null ? current.getId() : null;
            currentContent = current != null ? current.getContent() : null;
        }

        ExecutionIntent.Scope scope = ctx.intent != null ? ctx.intent.getScope() : null;
        boolean fullRun = scope == null
                || scope == ExecutionIntent.Scope.ALL
                || scope == ExecutionIntent.Scope.RESUME;
        int runTotal;
        int runStep;
        if (fullRun) {
            runTotal = total;
            runStep = (ctx.state == TodoOrchState.COMPLETED) ? total : Math.min(completed + 1, total);
        } else {
            runTotal = ctx.runQueue != null ? ctx.runQueue.size() : 0;
            runStep = ctx.runIndex + 1;
        }

        return new TodoOrchProgress(
                ctx.sessionId, ctx.state,
                ctx.intent != null && ctx.intent.getTrigger() != null ? ctx.intent.getTrigger().name() : null,
                ctx.intent != null && ctx.intent.getScope() != null ? ctx.intent.getScope().name() : null,
                runTotal,
                runStep,
                currentId, currentContent,
                total, completed, ctx.reason
        );
    }
}
