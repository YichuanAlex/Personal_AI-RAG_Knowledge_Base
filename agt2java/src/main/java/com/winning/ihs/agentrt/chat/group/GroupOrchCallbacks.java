package com.winning.ihs.agentrt.chat.group;

/** 群组 direct 编排器子组件回调编排主类 */
interface GroupOrchCallbacks {

    void advanceToNext();

    void finishOrchestrator(boolean success, String finishReason);

    void unsubscribeIdle();
}
