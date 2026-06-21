package com.winning.ihs.agentrt.chat.group;

import java.util.List;

/** 单会话群组 direct 编排器可变运行时状态 */
final class GroupOrchContext {

    final String sessionId;
    volatile GroupOrchState state = GroupOrchState.IDLE;
    volatile String groupId;
    volatile List<String> runQueue;
    volatile int runIndex = -1;
    volatile String userTopic;
    volatile UtteranceKind utteranceKind;
    volatile String modelId;
    volatile String activeSeatId;
    volatile String reason;
    volatile String lastAdvancedAssistantMessageId;
    volatile int idleRetryCount;
    /** 每次 start/finish 递增，防止 stale advanceToNext 在 supersede 后误 dispatch */
    volatile long runGeneration;

    final Object advanceLock = new Object();

    GroupOrchContext(String sessionId) {
        this.sessionId = sessionId;
    }
}
