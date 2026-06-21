package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.SessionTodo;

import java.util.List;

/** 单会话编排器可变运行时状态 */
final class TodoOrchContext {

    final String sessionId;
    volatile TodoOrchState state = TodoOrchState.IDLE;
    volatile ExecutionIntent.Info intent;
    volatile List<SessionTodo.Info> runQueue;
    volatile int runIndex = -1;
    volatile String reason;
    volatile String lastAdvancedAssistantMessageId;
    volatile long lastProgressAt;
    volatile int idleRetryCount;

    final Object advanceLock = new Object();

    TodoOrchContext(String sessionId) {
        this.sessionId = sessionId;
    }
}
