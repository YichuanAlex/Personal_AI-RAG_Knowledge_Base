package com.winning.ihs.agentrt.chat.orchest;

/** 编排器子组件回调编排主类 */
interface TodoOrchHost {

    void advanceToNext();

    void finishOrchestrator(boolean success, String finishReason);

    void pauseOrchestrator(String reason);

    void unsubscribeIdleAndStopWatchdog();

    void broadcastProgress(String eventType);

    TodoOrchProgress buildProgress();
}
