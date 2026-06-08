package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;

/**
    * 消息替换函数接口 — 抽象消息替换操作
    * <p>
    * MainLoopRunner 传入 lambda 调用 MessageService.replaceMessages()
    * CompactionBridge 执行管道后通过该接口统一替换消息列表
    * 无需关心底层存储差异
 */
@FunctionalInterface
public interface MessageReplacer {

    /**
        * 替换指定会话的全部消息列表
        * @param sessionId   会话 ID
        * @param newMessages 压缩后的新消息列表
     */
    void replace(String sessionId, List<ChatMessage> newMessages);
}
